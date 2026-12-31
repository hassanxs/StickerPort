"""Signal sticker packs: download from Signal's public sticker server and decrypt.

Port of the app's data/signal/. Each file is IV (16) + AES-256-CBC data + HMAC-SHA256 (32), with
both keys from the pack key by HKDF-SHA256 (info "Sticker Pack")."""

import hashlib
import hmac
import re
from dataclasses import dataclass

import httpx
from cryptography.hazmat.primitives import padding
from cryptography.hazmat.primitives.ciphers import Cipher, algorithms, modes
from cryptography.hazmat.primitives.hashes import SHA256
from cryptography.hazmat.primitives.kdf.hkdf import HKDF

CDN = "https://cdn-ca.signal.org/stickers"
MAX_FILE_BYTES = 5 * 1024 * 1024
MAX_STICKERS = 200
_ID = re.compile(r"pack_id=([0-9a-fA-F]{32})")
_KEY = re.compile(r"pack_key=([0-9a-fA-F]{64})")
_HOST = re.compile(r"(signal\.art/addstickers|sgnl://addstickers)", re.I)


class SignalError(Exception):
    """Why a pack could not be opened, in words for the visitor."""


@dataclass(frozen=True)
class SignalLink:
    pack_id: str
    pack_key: str


@dataclass(frozen=True)
class SignalSticker:
    id: int
    emoji: str


@dataclass(frozen=True)
class Manifest:
    title: str
    author: str
    cover: SignalSticker | None
    stickers: list[SignalSticker]


def parse_link(text: str) -> SignalLink | None:
    """The pack in a signal.art/addstickers or sgnl://addstickers link."""
    if not _HOST.search(text):
        return None
    pack_id, key = _ID.search(text), _KEY.search(text)
    if not pack_id or not key:
        return None
    return SignalLink(pack_id.group(1).lower(), key.group(1).lower())


def decrypt(pack_key_hex: str, data: bytes) -> bytes:
    if len(data) <= 16 + 32:
        raise SignalError("A file of this pack is broken.")
    keys = HKDF(algorithm=SHA256(), length=64, salt=bytes(32), info=b"Sticker Pack").derive(
        bytes.fromhex(pack_key_hex)
    )
    aes_key, mac_key = keys[:32], keys[32:]
    body, mac = data[:-32], data[-32:]
    if not hmac.compare_digest(mac, hmac.new(mac_key, body, hashlib.sha256).digest()):
        raise SignalError("The link's key doesn't open this pack.")
    decryptor = Cipher(algorithms.AES(aes_key), modes.CBC(body[:16])).decryptor()
    padded = decryptor.update(body[16:]) + decryptor.finalize()
    unpadder = padding.PKCS7(128).unpadder()
    try:
        return unpadder.update(padded) + unpadder.finalize()
    except ValueError as e:
        raise SignalError("A file of this pack is broken.") from e


class _Reader:
    """Just enough protobuf for the manifest: varints and length-delimited fields."""

    def __init__(self, data: bytes) -> None:
        self.data = data
        self.pos = 0

    def varint(self) -> int:
        result = shift = 0
        while True:
            if self.pos >= len(self.data) or shift > 63:
                raise SignalError("This pack's list of stickers can't be read.")
            b = self.data[self.pos]
            self.pos += 1
            result |= (b & 0x7F) << shift
            if not b & 0x80:
                return result
            shift += 7

    def take(self, n: int) -> bytes:
        if n < 0 or self.pos + n > len(self.data):
            raise SignalError("This pack's list of stickers can't be read.")
        out = self.data[self.pos : self.pos + n]
        self.pos += n
        return out

    def fields(self):  # noqa: ANN201 - yields (field, int | bytes)
        while self.pos < len(self.data):
            tag = self.varint()
            field, wire = tag >> 3, tag & 7
            if wire == 0:
                yield field, self.varint()
            elif wire == 2:
                yield field, self.take(self.varint())
            elif wire == 1:
                self.take(8)
            elif wire == 5:
                self.take(4)
            else:
                raise SignalError("This pack's list of stickers can't be read.")


def _sticker(data: bytes) -> SignalSticker:
    sid, emoji = 0, ""
    for field, value in _Reader(data).fields():
        if field == 1 and isinstance(value, int):
            sid = value
        elif field == 2 and isinstance(value, bytes):
            emoji = value.decode("utf-8", "replace")
    return SignalSticker(sid, emoji)


def parse_manifest(data: bytes) -> Manifest:
    """Pack { title = 1; author = 2; cover = 3; stickers = 4 }, Sticker { id = 1; emoji = 2 }."""
    title = author = ""
    cover = None
    stickers: list[SignalSticker] = []
    for field, value in _Reader(data).fields():
        if not isinstance(value, bytes):
            continue
        if field == 1:
            title = value.decode("utf-8", "replace")
        elif field == 2:
            author = value.decode("utf-8", "replace")
        elif field == 3:
            cover = _sticker(value)
        elif field == 4 and len(stickers) < MAX_STICKERS:
            stickers.append(_sticker(value))
    return Manifest(title, author, cover, stickers)


class SignalClient:
    def __init__(self, client: httpx.AsyncClient) -> None:
        self._client = client

    async def fetch(self, link: SignalLink, path: str) -> bytes:
        try:
            res = await self._client.get(f"{CDN}/{link.pack_id}/{path}")
        except httpx.HTTPError as e:
            raise SignalError("Signal can't be reached right now. Try again soon.") from e
        if res.status_code in (403, 404):
            raise SignalError("There's no Signal sticker pack at that link.")
        if res.status_code != 200:
            raise SignalError("Signal can't be reached right now. Try again soon.")
        if len(res.content) > MAX_FILE_BYTES:
            raise SignalError("A file of this pack is too large.")
        return decrypt(link.pack_key, res.content)

    async def manifest(self, link: SignalLink) -> Manifest:
        manifest = parse_manifest(await self.fetch(link, "manifest.proto"))
        if not manifest.stickers:
            raise SignalError("This Signal pack has no stickers.")
        return manifest

    async def sticker(self, link: SignalLink, sticker_id: int) -> bytes:
        return await self.fetch(link, f"full/{sticker_id}")
