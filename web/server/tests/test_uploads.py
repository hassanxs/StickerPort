"""Make your own: uploads are checked by their contents, and become a pack in their order."""

import io
import os
import time
import zipfile
from pathlib import Path
from typing import Any

import fakeredis
import httpx
import pytest
import redis.asyncio as aioredis
import samples
from arq.connections import ArqRedis

from stickerport_web import api, jobs, uploads
from stickerport_web.config import get_settings
from stickerport_web.convert.rules import Config, frame_delays, validate


@pytest.fixture
def setup(tmp_path: Path, monkeypatch: pytest.MonkeyPatch) -> Any:
    monkeypatch.setenv("SP_DATA_DIR", str(tmp_path / "data"))
    get_settings.cache_clear()
    pool = aioredis.ConnectionPool(
        connection_class=fakeredis.FakeAsyncRedisConnection, server=fakeredis.FakeServer()
    )
    redis = ArqRedis(connection_pool=pool)
    api.app.state.redis = redis
    transport = httpx.ASGITransport(app=api.app)
    yield {
        "redis": redis,
        "client": httpx.AsyncClient(transport=transport, base_url="http://test"),
        "data": tmp_path / "data",
        "tmp": tmp_path,
    }
    get_settings.cache_clear()


async def send(client: httpx.AsyncClient, path: Path, name: str = "x", **headers: str) -> Any:
    files = {"file": (name, path.read_bytes(), "application/octet-stream")}  # noqa: ASYNC240
    return await client.post("/api/uploads", files=files, headers=headers)


async def test_kinds_are_found_from_contents(setup: dict[str, Any]) -> None:
    client, tmp = setup["client"], setup["tmp"]
    # names say nothing true about the files: only their contents count
    png = (await send(client, samples.still_png(tmp / "a.png"), "photo.mp4")).json()
    assert png["kind"] == "still"
    gif = (await send(client, samples.gif(tmp / "b.gif"), "clip.jpg")).json()
    assert gif["kind"] == "animated"
    video = (await send(client, samples.mp4(tmp / "c.mp4", seconds=5))).json()
    assert video["kind"] == "video" and 4500 <= video["duration_ms"] <= 5500
    webm = (await send(client, samples.webm_with_alpha(tmp / "d.webm"))).json()
    assert webm["kind"] == "video"


async def test_refuses_what_is_not_a_sticker(setup: dict[str, Any]) -> None:
    client, tmp = setup["client"], setup["tmp"]
    text = tmp / "notes.png"
    text.write_text("not a picture at all")
    res = await send(client, text)
    assert res.status_code == 400
    empty = tmp / "empty.png"
    empty.write_bytes(b"")
    assert (await send(client, empty)).status_code == 400
    # nothing is kept of refused files
    assert not any((setup["data"] / "uploads").glob("*/file"))


async def test_refuses_files_over_the_limit(
    setup: dict[str, Any], monkeypatch: pytest.MonkeyPatch
) -> None:
    monkeypatch.setattr(uploads, "MAX_PICTURE_BYTES", 10_000)
    monkeypatch.setattr(uploads, "CHUNK", 4096)
    res = await send(setup["client"], samples.still_png(setup["tmp"] / "big.png", noisy=True))
    assert res.status_code == 400 and "MB" in res.json()["detail"]


async def test_daily_upload_limit(setup: dict[str, Any], monkeypatch: pytest.MonkeyPatch) -> None:
    monkeypatch.setenv("SP_MAX_DAILY_UPLOADS", "2")
    get_settings.cache_clear()
    png = samples.still_png(setup["tmp"] / "a.png", size=(160, 120))
    ip = {"X-SP-Peer": "203.0.113.20"}
    assert (await send(setup["client"], png, **ip)).status_code == 200
    assert (await send(setup["client"], png, **ip)).status_code == 200
    assert (await send(setup["client"], png, **ip)).status_code == 429


async def test_own_pack_end_to_end(setup: dict[str, Any]) -> None:
    client, tmp = setup["client"], setup["tmp"]
    ids = [
        (await send(client, samples.still_png(tmp / "a.png"))).json()["id"],
        (await send(client, samples.gif(tmp / "b.gif"))).json()["id"],
        (await send(client, samples.mp4(tmp / "c.mp4", seconds=5))).json()["id"],
    ]
    items = [{"upload": ids[0]}, {"upload": ids[1]},
             {"upload": ids[2], "start_ms": 1000, "length_ms": 2000}]  # fmt: skip
    res = await client.post(
        "/api/own-jobs",
        json={"items": items, "quality": "balanced", "title": "My Own", "author": "Me"},
    )
    assert res.status_code == 200, res.text
    job_id = res.json()["id"]
    ctx = {"redis": setup["redis"], "clients": None, "data_dir": setup["data"]}
    await jobs.convert_pack(ctx, job_id)

    status = (await client.get(f"/api/jobs/{job_id}")).json()
    assert status["status"] == "done", status
    assert status["done"] == 3 and status["animated"] is True
    pack = await client.get(f"/api/jobs/{job_id}/files/My Own.wastickers")
    config = Config.for_quality("balanced")  # type: ignore[arg-type]
    with zipfile.ZipFile(io.BytesIO(pack.content)) as z:
        assert z.read("title.txt").decode() == "My Own"
        assert z.read("author.txt").decode() == "Me"
        stickers = sorted(n for n in z.namelist() if n.startswith("sticker_"))
        assert len(stickers) == 3
        for name in stickers:
            webp = z.read(name)
            assert validate(webp, True, config) is None, name
        # the video's clip is the 2 s asked for, not the whole 5 s
        assert 1800 <= sum(frame_delays(z.read(stickers[2]))) <= 2200


async def test_own_pack_needs_known_uploads(setup: dict[str, Any]) -> None:
    client = setup["client"]
    items = [{"upload": "aaaaaaaaaaaa"}] * 3
    assert (await client.post("/api/own-jobs", json={"items": items})).status_code == 404
    png = (await send(client, samples.still_png(setup["tmp"] / "a.png"))).json()["id"]
    two = [{"upload": png}] * 2
    assert (await client.post("/api/own-jobs", json={"items": two})).status_code == 400


async def test_old_uploads_are_deleted(setup: dict[str, Any]) -> None:
    client = setup["client"]
    upload_id = (await send(client, samples.still_png(setup["tmp"] / "a.png"))).json()["id"]
    folder = uploads.upload_dir(setup["data"], upload_id)
    assert folder.is_dir()
    ctx = {"redis": setup["redis"], "data_dir": setup["data"]}
    await jobs.cleanup(ctx)
    assert folder.is_dir()  # still fresh
    old = time.time() - uploads.KEEP_S - 60
    os.utime(folder, (old, old))
    await jobs.cleanup(ctx)
    assert not folder.exists()


def strip_png(path: Path, count: int) -> Path:
    """count 512 px frames stacked, a dot moving across: what the browser sends for moving words."""
    from PIL import Image, ImageDraw

    img = Image.new("RGBA", (512, 512 * count), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    for i in range(count):
        x = 40 + i * 18
        d.ellipse((x, 512 * i + 200, x + 120, 512 * i + 320), fill=(255, 200, 0, 255))
    img.save(path)
    return path


async def test_browser_frames_become_a_moving_sticker(setup: dict[str, Any]) -> None:
    client, tmp = setup["client"], setup["tmp"]
    files = {"file": ("words.png", strip_png(tmp / "s.png", 24).read_bytes(), "image/png")}  # noqa: ASYNC240
    res = await client.post("/api/uploads?frames=24&frame_ms=50", files=files)
    assert res.status_code == 200, res.text
    assert res.json()["kind"] == "animated" and res.json()["duration_ms"] == 1200
    moving = res.json()["id"]
    # a strip that isn't 512 x 512*frames is refused
    bad = {"file": ("x.png", samples.still_png(tmp / "b.png").read_bytes(), "image/png")}  # noqa: ASYNC240
    assert (await client.post("/api/uploads?frames=24", files=bad)).status_code == 400

    still = (await send(client, samples.still_png(tmp / "a.png"))).json()["id"]
    items = [{"upload": moving}, {"upload": still}, {"upload": moving}]
    job_id = (await client.post("/api/own-jobs", json={"items": items, "title": "Words"})).json()[
        "id"
    ]
    await jobs.convert_pack(
        {"redis": setup["redis"], "clients": None, "data_dir": setup["data"]}, job_id
    )
    status = (await client.get(f"/api/jobs/{job_id}")).json()
    assert status["status"] == "done" and status["done"] == 3 and status["animated"], status
    pack = await client.get(f"/api/jobs/{job_id}/files/Words.wastickers")
    with zipfile.ZipFile(io.BytesIO(pack.content)) as z:
        delays = frame_delays(z.read("sticker_01.webp"))
        assert len(delays) >= 12 and 1100 <= sum(delays) <= 1300  # the 1.2 s loop kept


async def test_cutout_says_when_not_set_up(
    setup: dict[str, Any], monkeypatch: pytest.MonkeyPatch
) -> None:
    monkeypatch.setenv("SP_CUTOUT_MODEL", str(setup["tmp"] / "missing.onnx"))
    get_settings.cache_clear()
    png = samples.still_png(setup["tmp"] / "a.png").read_bytes()  # noqa: ASYNC240
    res = await setup["client"].post("/api/cutout", files={"file": ("a.png", png, "image/png")})
    assert res.status_code == 503 and "set up" in res.json()["detail"]


async def test_editor_gets_the_frames_of_a_gif_and_a_video_clip(setup: dict[str, Any]) -> None:
    client, tmp = setup["client"], setup["tmp"]
    gif = (await send(client, samples.gif(tmp / "a.gif", frames=12, duration=80))).json()["id"]
    res = await client.get(f"/api/uploads/{gif}/frames")
    assert res.status_code == 200 and res.headers["content-type"] == "image/png"
    times = [int(t) for t in res.headers["x-durations"].split(",")]
    assert len(times) == 12 and sum(times) == 960
    from PIL import Image

    strip = Image.open(io.BytesIO(res.content))
    assert strip.size == (512, 512 * 12)

    video = (await send(client, samples.mp4(tmp / "v.mp4", seconds=8))).json()["id"]
    res = await client.get(f"/api/uploads/{video}/frames?start_ms=1000&length_ms=2000")
    times = [int(t) for t in res.headers["x-durations"].split(",")]
    assert 25 <= len(times) <= 31 and 1900 <= sum(times) <= 2100  # 2 s at 15 fps

    still = (await send(client, samples.still_png(tmp / "s.png"))).json()["id"]
    assert (await client.get(f"/api/uploads/{still}/frames")).status_code == 404


async def test_edited_frames_keep_their_own_times(setup: dict[str, Any]) -> None:
    client, tmp = setup["client"], setup["tmp"]
    png = strip_png(tmp / "s.png", 3).read_bytes()  # noqa: ASYNC240
    files = {"file": ("e.png", png, "image/png")}
    res = await client.post("/api/uploads?durations=100,300,600", files=files)
    assert res.status_code == 200 and res.json()["duration_ms"] == 1000
    assert (await client.post("/api/uploads?durations=100,abc", files=files)).status_code == 400
    assert (await client.post("/api/uploads?durations=100", files=files)).status_code == 400
    moving = res.json()["id"]
    still = (await send(client, samples.still_png(tmp / "a.png"))).json()["id"]
    items = [{"upload": moving}, {"upload": still}, {"upload": moving}]
    job_id = (await client.post("/api/own-jobs", json={"items": items, "title": "E"})).json()["id"]
    ctx = {"redis": setup["redis"], "clients": None, "data_dir": setup["data"]}
    await jobs.convert_pack(ctx, job_id)
    pack = await client.get(f"/api/jobs/{job_id}/files/E.wastickers")
    with zipfile.ZipFile(io.BytesIO(pack.content)) as z:
        assert 950 <= sum(frame_delays(z.read("sticker_01.webp"))) <= 1050


async def test_webp_strips_with_merged_frames(setup: dict[str, Any]) -> None:
    """The browser sends WebP where it can, with repeated frames merged into longer ones."""
    client, tmp = setup["client"], setup["tmp"]
    png = strip_png(tmp / "s.png", 3)
    from PIL import Image

    webp = tmp / "s.webp"
    Image.open(png).save(webp, "WEBP", quality=90)
    files = {"file": ("e.webp", webp.read_bytes(), "image/webp")}  # noqa: ASYNC240
    res = await client.post("/api/uploads?durations=50,1100,50", files=files)
    assert res.status_code == 200, res.text
    assert res.json()["kind"] == "animated" and res.json()["duration_ms"] == 1200
    still = (await send(client, samples.still_png(tmp / "a.png"))).json()["id"]
    items = [{"upload": res.json()["id"]}, {"upload": still}, {"upload": still}]
    job_id = (await client.post("/api/own-jobs", json={"items": items, "title": "W"})).json()["id"]
    ctx = {"redis": setup["redis"], "clients": None, "data_dir": setup["data"]}
    await jobs.convert_pack(ctx, job_id)
    status = (await client.get(f"/api/jobs/{job_id}")).json()
    assert status["status"] == "done" and status["failed"] == 0, status
    pack = await client.get(f"/api/jobs/{job_id}/files/W.wastickers")
    with zipfile.ZipFile(io.BytesIO(pack.content)) as z:
        assert 1150 <= sum(frame_delays(z.read("sticker_01.webp"))) <= 1250


async def test_reminder_subscriptions(
    setup: dict[str, Any], monkeypatch: pytest.MonkeyPatch
) -> None:
    client = setup["client"]
    assert (await client.get("/api/push/key")).status_code == 503  # not set up
    monkeypatch.setenv("SP_VAPID_PRIVATE_KEY", "private")
    monkeypatch.setenv("SP_VAPID_PUBLIC_KEY", "BPublicKey")
    get_settings.cache_clear()
    assert (await client.get("/api/push/key")).json() == {"key": "BPublicKey"}
    sub = {"endpoint": "https://fcm.googleapis.com/fcm/send/xyz",
           "keys": {"p256dh": "p" * 40, "auth": "a" * 16}}  # fmt: skip
    assert (await client.post("/api/push/subscribe", json=sub)).status_code == 200
    bad = {**sub, "endpoint": "https://example.com/steal"}
    assert (await client.post("/api/push/subscribe", json=bad)).status_code == 400
    from stickerport_web import reminders

    subs = reminders.Subscriptions(setup["data"])
    assert list(subs.all()) == [sub["endpoint"]]
    await client.post("/api/push/unsubscribe", json={"endpoint": sub["endpoint"]})
    assert subs.all() == {}
