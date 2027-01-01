"""Send to Telegram: login checked with the bot token, stickers prepared, the pack made."""

import hashlib
import hmac
import io
import json
import time
from pathlib import Path
from typing import Any

import fakeredis
import httpx
import pytest
import redis.asyncio as aioredis
import samples
from arq.connections import ArqRedis
from PIL import Image

from stickerport_web import api, jobs, store, tgsend, uploads
from stickerport_web.config import get_settings

TOKEN = "123456:TEST-token"  # noqa: S105 - a made-up token for tests


def signed(fields: dict[str, Any], token: str = TOKEN) -> dict[str, Any]:
    check = "\n".join(f"{k}={fields[k]}" for k in sorted(fields))
    secret = hashlib.sha256(token.encode()).digest()
    return {**fields, "hash": hmac.new(secret, check.encode(), hashlib.sha256).hexdigest()}


def test_login_is_checked_with_the_bot_token() -> None:
    now = time.time()
    data = signed({"id": 42, "first_name": "Ali", "auth_date": int(now)})
    assert tgsend.verify_login(data, TOKEN, now) == 42
    with pytest.raises(tgsend.SendError):
        tgsend.verify_login({**data, "id": 43}, TOKEN, now)  # changed after signing
    with pytest.raises(tgsend.SendError):
        tgsend.verify_login(signed({"id": 42, "auth_date": int(now)}, "other:token"), TOKEN, now)
    with pytest.raises(tgsend.SendError, match="too old"):
        tgsend.verify_login(data, TOKEN, now + 2 * 86400)


def test_sessions_are_signed_and_end() -> None:
    now = time.time()
    session = tgsend.make_session(42, TOKEN, now)
    assert tgsend.check_session(session, TOKEN, now) == 42
    with pytest.raises(tgsend.SendError):
        tgsend.check_session(session.replace("42.", "43.", 1), TOKEN, now)
    with pytest.raises(tgsend.SendError):
        tgsend.check_session(session, TOKEN, now + tgsend.SESSION_S + 1)


def test_set_names_follow_telegram_rules() -> None:
    name = tgsend.set_name("Eid Mubarak! 2027", "StickerPortBot")
    assert name.startswith("Eid_Mubarak_2027_") and name.endswith("_by_StickerPortBot")
    assert len(tgsend.set_name("x" * 100, "StickerPortBot")) <= 64
    assert tgsend.set_name("عید مبارک", "Bot").startswith("stickers_")
    assert tgsend.set_name("2027", "Bot").startswith("s_2027_")


def test_stickers_become_static_webp_or_webm_video(tmp_path: Path) -> None:
    still = samples.still_png(tmp_path / "a.png").read_bytes()
    p = tgsend.prepare(still)
    assert p.format == "static" and len(p.data) <= tgsend.STATIC_MAX
    assert max(Image.open(io.BytesIO(p.data)).size) == 512
    moving = samples.animated_webp(tmp_path / "b.webp").read_bytes()
    v = tgsend.prepare(moving)
    assert v.format == "video" and v.data[:4] == b"\x1a\x45\xdf\xa3"
    assert len(v.data) <= tgsend.VIDEO_MAX


class FakeTelegram:
    """Answers the Bot API calls sending makes, and remembers them."""

    def __init__(self) -> None:
        self.calls: list[tuple[str, Any]] = []

    def __call__(self, request: httpx.Request) -> httpx.Response:
        method = request.url.path.rsplit("/", 1)[-1]
        if method == "getMe":
            return httpx.Response(200, json={"ok": True, "result": {"username": "StickerPortBot"}})
        if method == "uploadStickerFile":
            self.calls.append((method, request.content))
            return httpx.Response(
                200, json={"ok": True, "result": {"file_id": f"F{len(self.calls)}"}}
            )
        self.calls.append((method, json.loads(request.content)))
        return httpx.Response(200, json={"ok": True, "result": True})


@pytest.fixture
def setup(tmp_path: Path, monkeypatch: pytest.MonkeyPatch) -> Any:
    monkeypatch.setenv("SP_DATA_DIR", str(tmp_path / "data"))
    monkeypatch.setenv("SP_TELEGRAM_BOT_TOKEN", TOKEN)
    get_settings.cache_clear()
    pool = aioredis.ConnectionPool(
        connection_class=fakeredis.FakeAsyncRedisConnection, server=fakeredis.FakeServer()
    )
    redis = ArqRedis(connection_pool=pool)
    fake = FakeTelegram()

    class Clients:
        http = httpx.AsyncClient(transport=httpx.MockTransport(fake))

    api.app.state.redis = redis
    api.app.state.clients = Clients()
    yield {
        "redis": redis,
        "client": httpx.AsyncClient(
            transport=httpx.ASGITransport(app=api.app), base_url="http://t"
        ),
        "data": tmp_path / "data",
        "tmp": tmp_path,
        "fake": fake,
        "clients": Clients(),
    }
    get_settings.cache_clear()


async def test_login_then_send_makes_the_pack(setup: dict[str, Any]) -> None:
    client = setup["client"]
    assert (await client.get("/api/telegram/bot")).json() == {"username": "StickerPortBot"}
    login = signed({"id": 42, "first_name": "Ali", "auth_date": int(time.time())})
    res = await client.post("/api/telegram/login", json=login)
    assert res.status_code == 200, res.text
    session = res.json()["session"]
    assert (await client.post("/api/telegram/login", json={**login, "id": 7})).status_code == 401

    tmp = setup["tmp"]
    files = [samples.still_png(tmp / "a.png"), samples.animated_webp(tmp / "b.webp")]
    ids = []
    for f in files:
        up = await client.post("/api/uploads", files={"file": (f.name, f.read_bytes())})  # noqa: ASYNC240
        ids.append(up.json()["id"])
    body = {"session": session, "title": "My Pack",
            "items": [{"upload": ids[0], "emojis": ["😂"]}, {"upload": ids[1]}]}  # fmt: skip
    res = await client.post("/api/telegram/send", json=body)
    assert res.status_code == 200, res.text
    send_id = res.json()["id"]
    ctx = {"redis": setup["redis"], "clients": setup["clients"], "data_dir": setup["data"]}
    await jobs.telegram_send(ctx, send_id)

    status = (await client.get(f"/api/telegram/send/{send_id}")).json()
    assert status["status"] == "done", status
    assert status["link"].startswith("https://t.me/addstickers/My_Pack_")
    created = next(c for m, c in setup["fake"].calls if m == "createNewStickerSet")
    assert created["user_id"] == 42 and created["title"] == "My Pack"
    assert [s["format"] for s in created["stickers"]] == ["static", "video"]
    assert created["stickers"][0]["emoji_list"] == ["😂"]
    assert created["stickers"][1]["emoji_list"] == ["🙂"]
    assert await store.get_json(setup["redis"], f"upload:{ids[0]}")  # uploads untouched


async def test_send_needs_a_valid_session(setup: dict[str, Any]) -> None:
    body = {"session": "1.2.3", "title": "x", "items": [{"upload": "aaaaaaaaaaaa"}]}
    assert (await setup["client"].post("/api/telegram/send", json=body)).status_code == 401
    assert uploads.KEEP_S > 0


def link_code(user_id: int, secret: str) -> str:
    mac = hmac.new(secret.encode(), f"tg-link:{user_id}".encode(), hashlib.sha256).hexdigest()[:20]
    return f"SP-{user_id}-{mac}"


async def test_login_with_a_bot_code(
    setup: dict[str, Any], monkeypatch: pytest.MonkeyPatch
) -> None:
    """The worker checks codes (it alone has their secret); the site sends its own key along."""
    client = setup["client"]
    assert (await client.get("/api/telegram/code")).json() == {"available": False}
    assert (await client.post("/api/telegram/code", json={"code": "SP-1-x"})).status_code == 503
    monkeypatch.setenv("SP_WEB_CHECK_KEY", "web-key")
    get_settings.cache_clear()
    assert (await client.get("/api/telegram/code")).json() == {"available": True}
    fake = setup["fake"]
    good = link_code(42, "worker-secret")
    original = fake.__call__

    def worker(request: httpx.Request) -> httpx.Response:
        if request.url.path == "/v1/tg/webcheck":
            assert request.headers["X-Web-Key"] == "web-key"
            if json.loads(request.content)["code"] == good:
                return httpx.Response(200, json={"ok": True, "user_id": 42})
            return httpx.Response(400, json={"ok": False, "error": "invalid_code"})
        return original(request)

    setup["clients"].http._transport = httpx.MockTransport(worker)
    api.app.state.clients = setup["clients"]
    res = await client.post("/api/telegram/code", json={"code": f" {good}\n"})
    assert res.status_code == 200, res.text
    assert tgsend.check_session(res.json()["session"], TOKEN) == 42
    bad = await client.post("/api/telegram/code", json={"code": link_code(42, "nope")})
    assert bad.status_code == 401 and "isn't right" in bad.json()["detail"]
    junk = await client.post("/api/telegram/code", json={"code": "hello"})
    assert junk.status_code == 401


async def test_app_download_goes_to_the_latest_apk(setup: dict[str, Any]) -> None:
    fake = setup["fake"]
    original = fake.__call__

    def github(request: httpx.Request) -> httpx.Response:
        if request.url.host == "api.github.com":
            return httpx.Response(200, json={"tag_name": "v1.9.0", "assets": [
                {"name": "notes.txt", "browser_download_url": "https://github.com/x", "size": 1},
                {"name": "StickerPort-v1.9.0.apk", "size": 10_095_215,
                 "browser_download_url": "https://github.com/hassanxs/StickerPort/releases/download/v1.9.0/StickerPort-v1.9.0.apk"},
            ]})  # fmt: skip
        return original(request)

    setup["clients"].http._transport = httpx.MockTransport(github)
    api.app.state.clients = setup["clients"]
    client = setup["client"]
    info = (await client.get("/api/app/latest")).json()
    assert info["version"] == "v1.9.0" and info["url"].endswith("StickerPort-v1.9.0.apk")
    res = await client.get("/api/app/download")
    assert res.status_code == 302 and res.headers["location"] == info["url"]
