"""Occasion reminders: the app's calendar, and Web Push to the browsers that asked."""

import json
from datetime import UTC, date, datetime
from pathlib import Path
from typing import Any

import pytest

from stickerport_web import reminders


def test_days_match_the_apps_calendar() -> None:
    assert reminders.due_on(date(2027, 2, 7)).key == "RAMADAN"  # the day before 1 Ramadan 1448
    assert reminders.due_on(date(2027, 3, 8)).key == "EID"  # 29 Ramadan
    assert reminders.due_on(date(2027, 5, 15)).key == "EID_ADHA"  # 9 Dhul Hijjah
    assert reminders.due_on(date(2027, 3, 22)).key == "PAKISTAN_DAY"
    assert reminders.due_on(date(2027, 8, 13)).key == "AZADI"
    assert reminders.due_on(date(2027, 1, 1)).key == "JUMMA"  # a Friday
    assert reminders.due_on(date(2027, 1, 2)) is None
    reminders.due_on(date(2200, 1, 3))  # past the calendar: no crash


def test_pakistan_date_is_used() -> None:
    # 20:00 UTC on Thursday is already Friday 01:00 in Pakistan
    assert reminders.pakistan_today(datetime(2026, 12, 31, 20, 0, tzinfo=UTC)) == date(2027, 1, 1)


def test_only_real_push_services() -> None:
    assert reminders.valid_endpoint("https://fcm.googleapis.com/fcm/send/abc")
    assert reminders.valid_endpoint("https://updates.push.services.mozilla.com/wpush/v2/x")
    assert reminders.valid_endpoint("https://web.push.apple.com/QK1")
    assert not reminders.valid_endpoint("http://fcm.googleapis.com/x")
    assert not reminders.valid_endpoint("https://evil.example.com/googleapis.com")
    assert not reminders.valid_endpoint("https://169.254.169.254/latest")


def test_sends_once_a_day_and_forgets_gone_browsers(
    tmp_path: Path, monkeypatch: pytest.MonkeyPatch
) -> None:
    subs = reminders.Subscriptions(tmp_path)
    subs.add("https://fcm.googleapis.com/a", "p" * 40, "a" * 16)
    subs.add("https://fcm.googleapis.com/gone", "p" * 40, "a" * 16)
    sent: list[dict[str, Any]] = []

    import pywebpush

    class Gone:
        status_code = 410

    def fake(info: dict, data: str, **kw: Any) -> None:
        if info["endpoint"].endswith("gone"):
            raise pywebpush.WebPushException("gone", response=Gone())
        sent.append(
            {"endpoint": info["endpoint"], "data": json.loads(data), "sub": kw["vapid_claims"]}
        )

    monkeypatch.setattr(pywebpush, "webpush", fake)
    friday = datetime(2027, 1, 1, 4, 0, tzinfo=UTC)  # 9:00 in Pakistan
    assert reminders.send_due(subs, "key", "https://stickerport.x.org.pk", friday) == 1
    note = sent[0]["data"]
    assert note["title"] == "Jumma Mubarak 🕌"
    assert note["url"] == "https://stickerport.x.org.pk/?occasion=JUMMA#make"
    assert list(subs.all()) == ["https://fcm.googleapis.com/a"]  # the gone one is forgotten
    # 21:00 the same day: already sent
    assert (
        reminders.send_due(subs, "key", "https://stickerport.x.org.pk", friday.replace(hour=16))
        == 0
    )
    # a Saturday: nothing due
    assert reminders.send_due(subs, "key", "x", datetime(2027, 1, 2, 4, 0, tzinfo=UTC)) == 0
