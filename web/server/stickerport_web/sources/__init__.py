"""Looked-up packs, from a link to a record the api and worker both understand.

A record is plain JSON kept in Redis for a day:
  {"kind": "telegram" | "signal", "title", "author", "name", "key" (Signal only),
   "stickers": [{"ref", "thumb", "emoji", "animated"}]}
"""

from dataclasses import dataclass
from typing import Any

import httpx

from stickerport_web.sources import signal, telegram


class SourceError(Exception):
    """A link that can't be opened, in words for the visitor."""


@dataclass
class Clients:
    http: httpx.AsyncClient
    telegram: telegram.TelegramClient | None
    signal: signal.SignalClient

    @classmethod
    def make(cls, token: str | None) -> "Clients":
        http = httpx.AsyncClient(
            timeout=httpx.Timeout(20, connect=10),
            follow_redirects=False,
            headers={"User-Agent": "StickerPortWeb/1"},
        )
        tg = telegram.TelegramClient(token, http) if token else None
        return cls(http, tg, signal.SignalClient(http))

    async def aclose(self) -> None:
        await self.http.aclose()


def _telegram_record(s: telegram.StickerSet) -> dict[str, Any]:
    return {
        "kind": "telegram",
        "name": s.name,
        "title": s.title,
        "author": "",
        "stickers": [
            {
                "ref": st.file_id,
                # A still sticker's own file is a fine preview; moving ones need their thumbnail.
                "thumb": st.thumb_file_id or (None if st.animated or st.video else st.file_id),
                "emoji": st.emoji,
                "animated": st.animated or st.video,
            }
            for st in s.stickers
        ],
    }


async def lookup(clients: Clients, text: str) -> dict[str, Any]:
    """Opens the pack in a pasted link."""
    try:
        if link := signal.parse_link(text):
            m = await clients.signal.manifest(link)
            return {
                "kind": "signal",
                "name": link.pack_id,
                "key": link.pack_key,
                "title": m.title,
                "author": m.author,
                "stickers": [
                    {"ref": s.id, "thumb": s.id, "emoji": s.emoji, "animated": None}
                    for s in m.stickers
                ],
            }
        if name := telegram.parse_link(text):
            if clients.telegram is None:
                raise SourceError("Telegram import isn't set up on this server yet.")
            s = await clients.telegram.get_sticker_set(name)
            if not s.stickers:
                raise SourceError("This Telegram pack has no stickers.")
            return _telegram_record(s)
    except (telegram.TelegramError, signal.SignalError) as e:
        raise SourceError(str(e)) from e
    raise SourceError("Paste a t.me/addstickers/… or signal.art/addstickers/… link.")


async def fetch(clients: Clients, record: dict[str, Any], ref: Any) -> bytes:
    """One file of the pack (a sticker or a thumbnail) by its ref."""
    try:
        if record["kind"] == "signal":
            link = signal.SignalLink(record["name"], record["key"])
            return await clients.signal.sticker(link, int(ref))
        if clients.telegram is None:
            raise SourceError("Telegram import isn't set up on this server yet.")
        return await clients.telegram.download(str(ref))
    except (telegram.TelegramError, signal.SignalError) as e:
        raise SourceError(str(e)) from e
