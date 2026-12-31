import hashlib
import hmac
import os

import pytest
from cryptography.hazmat.primitives import padding
from cryptography.hazmat.primitives.ciphers import Cipher, algorithms, modes
from cryptography.hazmat.primitives.hashes import SHA256
from cryptography.hazmat.primitives.kdf.hkdf import HKDF

from stickerport_web.sources import signal, telegram


@pytest.mark.parametrize(
    ("text", "name"),
    [
        ("https://t.me/addstickers/HotCherry", "HotCherry"),
        ("t.me/addstickers/Cat_Pack_by_bot", "Cat_Pack_by_bot"),
        ("look at this https://telegram.me/addstickers/Dogs ok", "Dogs"),
        ("tg://addstickers?set=Frogs", "Frogs"),
        ("Frogs", "Frogs"),
        ("12345", None),
        ("https://example.com/addstickers/x", None),
        ("not a link at all", None),
    ],
)
def test_telegram_links(text: str, name: str | None) -> None:
    assert telegram.parse_link(text) == name


def test_telegram_set_parsing_skips_unsafe_ids() -> None:
    s = telegram.parse_set(
        {
            "name": "Cats",
            "title": "Cats!",
            "stickers": [
                {"file_id": "A", "file_unique_id": "ok_1", "is_animated": True, "emoji": "😺",
                 "thumbnail": {"file_id": "T"}},
                {"file_id": "B", "file_unique_id": "../etc/passwd"},
                {"file_id": "C", "file_unique_id": "ok_2", "is_video": True,
                 "thumb": {"file_id": "U"}},
            ],
        }
    )  # fmt: skip
    assert [x.unique_id for x in s.stickers] == ["ok_1", "ok_2"]
    assert s.stickers[0].animated and s.stickers[0].thumb_file_id == "T"
    assert s.stickers[1].video and s.stickers[1].thumb_file_id == "U"  # pre-6.6 "thumb"


PACK_ID = "a" * 32
PACK_KEY = "0123456789abcdef" * 4


def test_signal_links() -> None:
    link = signal.parse_link(
        f"https://signal.art/addstickers/#pack_id={PACK_ID}&pack_key={PACK_KEY}"
    )
    assert link == signal.SignalLink(PACK_ID, PACK_KEY)
    assert signal.parse_link(f"sgnl://addstickers/?pack_id={PACK_ID}&pack_key={PACK_KEY}")
    assert signal.parse_link(f"https://example.com/#pack_id={PACK_ID}&pack_key={PACK_KEY}") is None
    assert signal.parse_link("https://signal.art/addstickers/#pack_id=short") is None


def encrypt(pack_key_hex: str, plain: bytes) -> bytes:
    """Signal's sticker encryption, to test our decryption against."""
    keys = HKDF(algorithm=SHA256(), length=64, salt=bytes(32), info=b"Sticker Pack").derive(
        bytes.fromhex(pack_key_hex)
    )
    iv = os.urandom(16)
    padder = padding.PKCS7(128).padder()
    padded = padder.update(plain) + padder.finalize()
    enc = Cipher(algorithms.AES(keys[:32]), modes.CBC(iv)).encryptor()
    body = iv + enc.update(padded) + enc.finalize()
    return body + hmac.new(keys[32:], body, hashlib.sha256).digest()


def varint(n: int) -> bytes:
    out = bytearray()
    while True:
        b = n & 0x7F
        n >>= 7
        out.append(b | (0x80 if n else 0))
        if not n:
            return bytes(out)


def field(number: int, value: bytes | int) -> bytes:
    if isinstance(value, int):
        return varint(number << 3) + varint(value)
    return varint(number << 3 | 2) + varint(len(value)) + value


def manifest_bytes() -> bytes:
    def sticker(i: int, emoji: str) -> bytes:
        return field(1, i) + field(2, emoji.encode())

    return (
        field(1, b"Signal Cats")
        + field(2, b"Someone")
        + field(3, sticker(0, "😺"))
        + field(4, sticker(0, "😺"))
        + field(4, sticker(1, "😹"))
        + field(4, sticker(300, "🐈"))
    )


def test_signal_decrypts_and_reads_the_manifest() -> None:
    data = encrypt(PACK_KEY, manifest_bytes())
    manifest = signal.parse_manifest(signal.decrypt(PACK_KEY, data))
    assert manifest.title == "Signal Cats" and manifest.author == "Someone"
    assert [s.id for s in manifest.stickers] == [0, 1, 300]
    assert manifest.stickers[2].emoji == "🐈"
    assert manifest.cover == signal.SignalSticker(0, "😺")


def test_signal_rejects_the_wrong_key() -> None:
    data = encrypt(PACK_KEY, b"hello")
    with pytest.raises(signal.SignalError):
        signal.decrypt("f" * 64, data)


def test_signal_rejects_a_broken_manifest() -> None:
    with pytest.raises(signal.SignalError):
        signal.parse_manifest(b"\x0a\xff\xff")
