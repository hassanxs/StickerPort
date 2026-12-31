"""Logging setup. httpx logs every request URL at INFO, and Bot API URLs hold the bot token, so
those loggers are kept at WARNING.

With SP_ALERT_CHAT_ID set (the same chat the app's crash reports go to), errors are also sent to
that Telegram chat by the bot: at most one a minute, the message only (never file contents, and the
token is never part of it)."""

import logging
import os
import threading
import time

ALERT_GAP_S = 60
MAX_TEXT = 3500


class TelegramAlerts(logging.Handler):
    def __init__(self, token: str, chat_id: str) -> None:
        super().__init__(level=logging.ERROR)
        self._token = token
        self._chat = chat_id
        self._last = 0.0
        self._lock = threading.Lock()

    def emit(self, record: logging.LogRecord) -> None:
        with self._lock:
            now = time.monotonic()
            if now - self._last < ALERT_GAP_S:
                return
            self._last = now
        text = f"StickerPort Web ({record.name}): {record.getMessage()}"
        if record.exc_info and record.exc_info[1] is not None:
            text += f"\n{type(record.exc_info[1]).__name__}: {record.exc_info[1]}"
        text = text.replace(self._token, "<token>")[:MAX_TEXT]
        threading.Thread(target=self._send, args=(text,), daemon=True).start()

    def _send(self, text: str) -> None:
        import httpx

        try:
            httpx.post(
                f"https://api.telegram.org/bot{self._token}/sendMessage",
                json={"chat_id": self._chat, "text": text, "disable_notification": False},
                timeout=10,
            )
        except httpx.HTTPError:
            pass  # an alert that can't be sent must not cause more errors


def setup() -> None:
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s %(message)s")
    for name in ("httpx", "httpcore"):
        logging.getLogger(name).setLevel(logging.WARNING)
    token = os.environ.get("SP_TELEGRAM_BOT_TOKEN", "").strip()
    chat = os.environ.get("SP_ALERT_CHAT_ID", "").strip()
    root = logging.getLogger()
    if token and chat and not any(isinstance(h, TelegramAlerts) for h in root.handlers):
        root.addHandler(TelegramAlerts(token, chat))
