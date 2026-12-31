"""Telegram sticker packs through the Bot API.

The Cloudflare Worker owns the bot's webhook, so this never calls setWebhook or getUpdates. The
token is only ever put in request URLs; httpx's request logging is silenced so it never reaches a
log (see stickerport_web.logs)."""

import asyncio
import re
from dataclasses import dataclass

import httpx

API = "https://api.telegram.org"
MAX_FILE_BYTES = 20 * 1024 * 1024  # the Bot API's own download limit
# file_unique_id becomes a file name, so only accept Telegram's URL-safe alphabet.
SAFE_ID = re.compile(r"^[A-Za-z0-9_-]{1,128}$")
SET_NAME = re.compile(r"^[A-Za-z0-9_]{1,64}$")
LINK = re.compile(
    r"(?:https?://)?(?:t(?:elegram)?\.me|telegram\.dog)/addstickers/([A-Za-z0-9_]{1,64})", re.I
)
TG_LINK = re.compile(r"tg://addstickers\?set=([A-Za-z0-9_]{1,64})", re.I)


class TelegramError(Exception):
    """Why a request failed, in words for the visitor."""


@dataclass(frozen=True)
class Sticker:
    file_id: str
    unique_id: str
    animated: bool  # TGS
    video: bool  # WebM
    emoji: str
    thumb_file_id: str | None


@dataclass(frozen=True)
class StickerSet:
    name: str
    title: str
    stickers: list[Sticker]


def parse_link(text: str) -> str | None:
    """The set name in a t.me/addstickers link, or a bare set name."""
    text = text.strip()
    for pattern in (LINK, TG_LINK):
        if m := pattern.search(text):
            return m.group(1)
    return text if SET_NAME.match(text) and not text.isdigit() else None


def parse_set(result: dict) -> StickerSet:
    stickers = []
    for s in result.get("stickers") or []:
        file_id, unique_id = s.get("file_id"), s.get("file_unique_id")
        if not file_id or not unique_id or not SAFE_ID.match(unique_id):
            continue
        thumb = s.get("thumbnail") or s.get("thumb") or {}
        stickers.append(
            Sticker(
                file_id=file_id,
                unique_id=unique_id,
                animated=bool(s.get("is_animated")),
                video=bool(s.get("is_video")),
                emoji=s.get("emoji") or "",
                thumb_file_id=thumb.get("file_id"),
            )
        )
    return StickerSet(result.get("name") or "", result.get("title") or "", stickers)


class TelegramClient:
    def __init__(self, token: str, client: httpx.AsyncClient, parallel: int = 4) -> None:
        self._token = token
        self._client = client
        # Stay well inside Telegram's rate limits for file downloads.
        self._gate = asyncio.Semaphore(parallel)

    async def _call(self, method: str, params: dict[str, str]) -> dict:
        try:
            res = await self._client.get(f"{API}/bot{self._token}/{method}", params=params)
        except httpx.HTTPError as e:
            raise TelegramError("Telegram can't be reached right now. Try again soon.") from e
        if res.status_code == 429:
            raise TelegramError("Telegram is busy. Try again in a minute.")
        if res.status_code in (401, 403, 404) and method != "getStickerSet":
            raise TelegramError("Telegram import isn't working right now.")
        try:
            body = res.json()
        except ValueError as e:
            raise TelegramError("Telegram sent an answer we can't read.") from e
        if not body.get("ok"):
            if method == "getStickerSet":
                raise TelegramError("There's no Telegram sticker pack with that name.")
            raise TelegramError("Telegram refused the request.")
        return body["result"]

    async def get_sticker_set(self, name: str) -> StickerSet:
        return parse_set(await self._call("getStickerSet", {"name": name}))

    async def download(self, file_id: str) -> bytes:
        async with self._gate:
            info = await self._call("getFile", {"file_id": file_id})
            if int(info.get("file_size") or 0) > MAX_FILE_BYTES or not info.get("file_path"):
                raise TelegramError("This sticker file is too large.")
            try:
                res = await self._client.get(f"{API}/file/bot{self._token}/{info['file_path']}")
                res.raise_for_status()
            except httpx.HTTPError as e:
                raise TelegramError("A sticker could not be downloaded from Telegram.") from e
            if len(res.content) > MAX_FILE_BYTES:
                raise TelegramError("This sticker file is too large.")
            return res.content
