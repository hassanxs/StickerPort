"""Sending a pack to Telegram as the visitor's own sticker pack, made by our bot.

The app links a Telegram account through the bot (worker/src/telegramExport.ts); the web uses
Telegram's Login Widget instead, checked with the bot token as Telegram documents. The server keeps
no account: a signed session token (user id + expiry) is all the browser holds. Still stickers go
as static WebP, moving ones as WebM video stickers (VP9, up to 3 s, 256 KB); the app sends stills.
The webhook belongs to the Cloudflare worker; nothing here calls setWebhook or getUpdates.
"""

import hashlib
import hmac
import io
import re
import secrets
import shutil
import subprocess  # noqa: S404 - ffmpeg with fixed arguments, no shell
import time
from dataclasses import dataclass

import httpx
from PIL import Image, ImageSequence

API = "https://api.telegram.org"
LOGIN_MAX_AGE_S = 24 * 3600
SESSION_S = 30 * 24 * 3600
MAX_STICKERS = 120
FIRST_BATCH = 50  # createNewStickerSet takes up to 50; the rest are added one by one
MAX_TITLE = 64
STATIC_MAX = 512 * 1024
VIDEO_MAX = 256 * 1024
VIDEO_MAX_S = 3.0
FFMPEG_TIMEOUT_S = 90
LOGIN_FIELDS = ("id", "first_name", "last_name", "username", "photo_url", "auth_date")


class SendError(Exception):
    """Why sending stopped, in words for the visitor."""


def _key(token: str, purpose: str) -> bytes:
    return hmac.new(token.encode(), purpose.encode(), hashlib.sha256).digest()


def verify_login(data: dict[str, str], token: str, now: float | None = None) -> int:
    """The Telegram user id of a Login Widget answer, after checking Telegram signed it."""
    given = str(data.get("hash", ""))
    fields = {k: str(v) for k, v in data.items() if k in LOGIN_FIELDS and v not in (None, "")}
    check = "\n".join(f"{k}={fields[k]}" for k in sorted(fields))
    secret = hashlib.sha256(token.encode()).digest()
    expected = hmac.new(secret, check.encode(), hashlib.sha256).hexdigest()
    if not given or not hmac.compare_digest(expected, given):
        raise SendError("Telegram couldn't confirm who you are. Log in again.")
    if (now or time.time()) - int(fields.get("auth_date", "0")) > LOGIN_MAX_AGE_S:
        raise SendError("That Telegram login is too old. Log in again.")
    return int(fields["id"])


LINK_CODE = re.compile(r"SP-(\d{1,15})-([0-9a-f]{20})")


async def check_link_code(code: str, worker_url: str, key: str, http: httpx.AsyncClient) -> int:
    """The Telegram user id in a code the bot sent (the app's way to link an account). Only the
    Cloudflare worker holds the secret that signs these codes, so it checks them for us."""
    code = code.strip()
    if not LINK_CODE.fullmatch(code):
        raise SendError("That isn't a code from the bot. Copy the whole SP-… code.")
    try:
        res = await http.post(
            f"{worker_url}/v1/tg/webcheck", json={"code": code}, headers={"X-Web-Key": key}
        )
        body = res.json()
    except (httpx.HTTPError, ValueError) as e:
        raise SendError("The code can't be checked right now. Try again soon.") from e
    if res.status_code == 400:
        raise SendError("That code isn't right. Copy it again from the bot.")
    if not body.get("ok") or not isinstance(body.get("user_id"), int):
        raise SendError("The code can't be checked right now. Try again soon.")
    return int(body["user_id"])


def make_session(user_id: int, token: str, now: float | None = None) -> str:
    expires = int((now or time.time()) + SESSION_S)
    mac = hmac.new(_key(token, "web-session"), f"{user_id}.{expires}".encode(), hashlib.sha256)
    return f"{user_id}.{expires}.{mac.hexdigest()[:32]}"


def check_session(session: str, token: str, now: float | None = None) -> int:
    m = re.fullmatch(r"(\d{1,15})\.(\d{10})\.([0-9a-f]{32})", session or "")
    if not m:
        raise SendError("Log in with Telegram first.")
    user_id, expires, mac = int(m[1]), int(m[2]), m[3]
    good = hmac.new(_key(token, "web-session"), f"{user_id}.{expires}".encode(), hashlib.sha256)
    if not hmac.compare_digest(good.hexdigest()[:32], mac) or (now or time.time()) > expires:
        raise SendError("Your Telegram login has ended. Log in again.")
    return user_id


def set_name(title: str, bot: str) -> str:
    """A new pack name: letters from the title, a random part, then _by_<bot> (Telegram rule)."""
    base = re.sub(r"[^A-Za-z0-9]+", "_", title).strip("_") or "stickers"
    if not base[0].isalpha():
        base = f"s_{base}"
    tail = f"_{secrets.token_hex(3)}_by_{bot}"
    return base[: max(1, 64 - len(tail))].rstrip("_") + tail


@dataclass(frozen=True)
class Prepared:
    data: bytes
    format: str  # "static" | "video"
    filename: str


def prepare(data: bytes) -> Prepared:
    """A finished sticker in Telegram's terms: static WebP, or a WebM video when it moves."""
    try:
        img = Image.open(io.BytesIO(data))
        frames = getattr(img, "n_frames", 1)
    except (OSError, Image.DecompressionBombError) as e:
        raise SendError("A sticker can't be read.") from e
    if frames > 1:
        return Prepared(_webm(img), "video", "sticker.webm")
    still = img.convert("RGBA")
    still.thumbnail((512, 512), Image.Resampling.LANCZOS)
    if still.size != (512, 512):  # Telegram wants one side at 512 px
        scale = 512 / max(still.size)
        size = (max(1, round(still.width * scale)), max(1, round(still.height * scale)))
        still = still.resize(size, Image.Resampling.LANCZOS)
    for quality in (95, 85, 75, 60):
        buf = io.BytesIO()
        still.save(buf, "WEBP", quality=quality, method=6)
        if buf.tell() <= STATIC_MAX:
            return Prepared(buf.getvalue(), "static", "sticker.webp")
    raise SendError("A sticker is too large for Telegram.")


def _webm(img: Image.Image) -> bytes:
    """Frames of an animated sticker as a VP9 WebM with a see-through background, under 256 KB."""
    frames: list[tuple[bytes, int]] = []
    total = 0
    for frame in ImageSequence.Iterator(img):
        ms = int(frame.info.get("duration", 50) or 50)
        rgba = frame.convert("RGBA").resize((512, 512), Image.Resampling.LANCZOS)
        frames.append((rgba.tobytes(), ms))
        total += ms
        if total >= VIDEO_MAX_S * 1000:
            break
    # constant frame rate at 30 fps (Telegram's limit), each frame repeated for its time
    fps = 30
    raw = bytearray()
    shown = 0
    for i, (pixels, _ms) in enumerate(frames):
        end = sum(ms for _, ms in frames[: i + 1])
        while shown * 1000 / fps < end and shown < VIDEO_MAX_S * fps:
            raw += pixels
            shown += 1
    ffmpeg = shutil.which("ffmpeg") or "ffmpeg"
    for crf in (32, 40, 48, 56, 63):
        cmd = [
            ffmpeg, "-nostdin", "-v", "error", "-f", "rawvideo", "-pix_fmt", "rgba",
            "-s", "512x512", "-r", str(fps), "-i", "pipe:0", "-an",
            "-c:v", "libvpx-vp9", "-pix_fmt", "yuva420p", "-b:v", "0", "-crf", str(crf),
            "-deadline", "good", "-cpu-used", "4", "-t", str(VIDEO_MAX_S),
            "-f", "webm", "pipe:1",
        ]  # fmt: skip
        try:
            out = subprocess.run(  # noqa: S603
                cmd, input=bytes(raw), capture_output=True, timeout=FFMPEG_TIMEOUT_S, check=False
            )
        except subprocess.TimeoutExpired as e:
            raise SendError("A moving sticker took too long to prepare.") from e
        if out.returncode == 0 and 0 < len(out.stdout) <= VIDEO_MAX:
            return out.stdout
    raise SendError("A moving sticker is too large for Telegram.")


class Bot:
    """The Bot API calls sending needs. Never setWebhook or getUpdates: the worker owns those."""

    def __init__(self, token: str, http: httpx.AsyncClient) -> None:
        self._token = token
        self._http = http
        self._username: str | None = None

    async def _post(self, method: str, **kwargs: object) -> object:
        try:
            res = await self._http.post(f"{API}/bot{self._token}/{method}", **kwargs)  # type: ignore[arg-type]
            body = res.json()
        except (httpx.HTTPError, ValueError) as e:
            raise SendError("Telegram can't be reached right now. Try again soon.") from e
        if not body.get("ok"):
            if res.status_code == 429:
                raise SendError("Telegram is busy. Try again in a minute.")
            raise SendError(f"Telegram said: {body.get('description', 'no')}.")
        return body["result"]

    async def username(self) -> str:
        if self._username is None:
            me = await self._post("getMe")
            self._username = str(me["username"])  # type: ignore[index]
        return self._username

    async def upload(self, user_id: int, sticker: Prepared) -> str:
        result = await self._post(
            "uploadStickerFile",
            data={"user_id": str(user_id), "sticker_format": sticker.format},
            files={"sticker": (sticker.filename, sticker.data)},
        )
        return str(result["file_id"])  # type: ignore[index]

    async def create(self, user_id: int, name: str, title: str, items: list[dict]) -> None:
        await self._post(
            "createNewStickerSet",
            json={"user_id": user_id, "name": name, "title": title[:MAX_TITLE], "stickers": items},
        )

    async def add(self, user_id: int, name: str, item: dict) -> None:
        await self._post(
            "addStickerToSet", json={"user_id": user_id, "name": name, "sticker": item}
        )
