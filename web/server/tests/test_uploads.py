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
    ip = {"CF-Connecting-IP": "203.0.113.20"}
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
