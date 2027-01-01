"""Occasion reminders: a browser notification before Jumma, Ramadan, Eid, 23 March and 14 August.

Port of the app's reminder/OccasionReminders.kt: the same days and words. Islamic dates come from
the Umm al-Qura calendar (the app's HijrahDate); the moon is often sighted a day later in
Pakistan, so the notes say a day is near rather than naming it. The app checks on the phone at
about 9:00 and 21:00; the web can only reach a closed page through Web Push, so the worker sends
at 9:00 and 21:00 Pakistan time to the browsers that asked, once a day per reminder.

Subscriptions are kept in data/push (Redis here keeps nothing across restarts): only the push
address the browser gave and its keys, nothing about the visitor.
"""

import json
import logging
import threading
import time
from dataclasses import dataclass
from datetime import UTC, date, datetime, timedelta, timezone
from pathlib import Path
from urllib.parse import urlparse

log = logging.getLogger(__name__)

PAKISTAN = timezone(timedelta(hours=5))  # no daylight saving
MAX_SUBSCRIPTIONS = 50_000
# Push services browsers use; nothing else is ever sent to (no requests to made-up addresses).
PUSH_HOSTS = (".googleapis.com", ".mozilla.com", ".push.apple.com", ".notify.windows.com")


@dataclass(frozen=True)
class Reminder:
    key: str
    title: str
    text: str
    days: tuple[str, ...]  # occasion stickers shown first when the note is opened


JUMMA = Reminder(
    "JUMMA", "Jumma Mubarak 🕌", "Make a Jumma Mubarak sticker for your groups.", ("JUMMA",)
)
RAMADAN = Reminder(
    "RAMADAN", "Ramadan is almost here 🌙",
    "Make a Ramadan Kareem sticker to send, with names if you like.", ("RAMADAN",),
)  # fmt: skip
EID = Reminder(
    "EID", "Eid is almost here 🌙",
    "Make Chaand Raat and Eid Mubarak stickers, one for each name in the family.",
    ("EID", "CHAAND_RAAT"),
)  # fmt: skip
EID_ADHA = Reminder(
    "EID_ADHA", "Eid ul Adha is almost here",
    "Make an Eid ul Adha Mubarak sticker to send, with names if you like.", ("EID_ADHA",),
)  # fmt: skip
PAKISTAN_DAY = Reminder(
    "PAKISTAN_DAY", "Pakistan Day is tomorrow 🇵🇰", "Make a 23 March sticker to send.", ("PAKISTAN",)
)
AZADI = Reminder(
    "AZADI", "14 August is tomorrow 🇵🇰", "Make a Jashn-e-Azadi Mubarak sticker to send.",
    ("AZADI", "PAKISTAN"),
)  # fmt: skip

RAMADAN_MONTH = 9
DHUL_HIJJAH = 12
LAST_FAST = 29
ARAFAH = 9


def _hijri(d: date) -> tuple[int, int] | None:
    from hijridate import Gregorian

    try:
        h = Gregorian(d.year, d.month, d.day).to_hijri()
    except (OverflowError, ValueError):
        return None  # outside the years the calendar knows
    return h.month, h.day


def due_on(d: date) -> Reminder | None:
    """The reminder for day d (Pakistan's date), as the app's OccasionCalendar.dueOn."""
    today, tomorrow = _hijri(d), _hijri(d + timedelta(days=1))
    if tomorrow == (RAMADAN_MONTH, 1):
        return RAMADAN
    if today == (RAMADAN_MONTH, LAST_FAST):
        return EID
    if today == (DHUL_HIJJAH, ARAFAH):
        return EID_ADHA
    if (d.month, d.day) == (8, 13):
        return AZADI
    if (d.month, d.day) == (3, 22):
        return PAKISTAN_DAY
    if d.weekday() == 4:  # Friday
        return JUMMA
    return None


def pakistan_today(now: datetime | None = None) -> date:
    return (now or datetime.now(UTC)).astimezone(PAKISTAN).date()


def valid_endpoint(endpoint: str) -> bool:
    u = urlparse(endpoint)
    host = (u.hostname or "").lower()
    return u.scheme == "https" and len(endpoint) <= 1000 and host.endswith(PUSH_HOSTS)


class Subscriptions:
    """The browsers that asked for reminders, in one JSON file on the data volume."""

    def __init__(self, data_dir: Path) -> None:
        self.dir = data_dir / "push"
        self.file = self.dir / "subscriptions.json"
        self.sent = self.dir / "sent.json"
        self._lock = threading.Lock()

    def _load(self) -> dict[str, dict]:
        try:
            return json.loads(self.file.read_text(encoding="utf-8"))
        except (OSError, ValueError):
            return {}

    def _save(self, subs: dict[str, dict]) -> None:
        self.dir.mkdir(parents=True, exist_ok=True)
        tmp = self.file.with_suffix(".tmp")
        tmp.write_text(json.dumps(subs), encoding="utf-8")
        tmp.replace(self.file)

    def add(self, endpoint: str, p256dh: str, auth: str) -> bool:
        with self._lock:
            subs = self._load()
            if endpoint not in subs and len(subs) >= MAX_SUBSCRIPTIONS:
                return False
            subs[endpoint] = {"keys": {"p256dh": p256dh, "auth": auth}, "added": int(time.time())}
            self._save(subs)
            return True

    def remove(self, endpoint: str) -> None:
        with self._lock:
            subs = self._load()
            if subs.pop(endpoint, None) is not None:
                self._save(subs)

    def all(self) -> dict[str, dict]:
        with self._lock:
            return self._load()

    def already_sent(self, key: str) -> bool:
        try:
            return json.loads(self.sent.read_text(encoding="utf-8")).get("last") == key
        except (OSError, ValueError):
            return False

    def mark_sent(self, key: str) -> None:
        self.dir.mkdir(parents=True, exist_ok=True)
        self.sent.write_text(json.dumps({"last": key}), encoding="utf-8")


def send_due(subs: Subscriptions, private_key: str, site: str, now: datetime | None = None) -> int:
    """Sends today's reminder (if any, and not sent yet today) to every browser; returns how many
    got it. Browsers that have gone (404/410) are forgotten."""
    from pywebpush import WebPushException, webpush

    today = pakistan_today(now)
    reminder = due_on(today)
    if reminder is None:
        return 0
    key = f"{today.isoformat()}:{reminder.key}"
    if subs.already_sent(key):
        return 0
    payload = json.dumps({
        "title": reminder.title, "body": reminder.text,
        "url": f"{site}/?occasion={','.join(reminder.days)}#make", "tag": key,
    })  # fmt: skip
    sent = 0
    for endpoint, sub in subs.all().items():
        try:
            webpush(
                {"endpoint": endpoint, "keys": sub["keys"]},
                payload,
                vapid_private_key=private_key,
                vapid_claims={"sub": site},
                ttl=12 * 3600,
                timeout=10,
            )
            sent += 1
        except WebPushException as e:
            status = getattr(e.response, "status_code", None)
            if status in (404, 410):
                subs.remove(endpoint)
            else:
                log.warning("push failed with status %s", status)
    subs.mark_sent(key)
    return sent
