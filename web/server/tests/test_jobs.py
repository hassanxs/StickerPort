"""The whole path: open a pack, start a job, run it in the worker, download the packs."""

import io
import zipfile
from pathlib import Path
from typing import Any

import fakeredis
import httpx
import pytest
import redis.asyncio as aioredis
import samples
from arq.connections import ArqRedis
from PIL import Image

from stickerport_web import api, jobs, store
from stickerport_web.config import get_settings
from stickerport_web.convert.rules import Config, frame_delays, validate


class FakeClients:
    """Stands in for Telegram: every sticker is one of our sample files."""

    def __init__(self, files: list[bytes]) -> None:
        self.files = files

    async def aclose(self) -> None:
        pass


@pytest.fixture
def setup(tmp_path: Path, monkeypatch: pytest.MonkeyPatch) -> dict[str, Any]:
    monkeypatch.setenv("SP_DATA_DIR", str(tmp_path / "data"))
    get_settings.cache_clear()
    server = fakeredis.FakeServer()
    pool = aioredis.ConnectionPool(
        connection_class=fakeredis.FakeAsyncRedisConnection, server=server
    )
    redis = ArqRedis(connection_pool=pool)

    gif = samples.gif(tmp_path / "s.gif").read_bytes()
    tgs = samples.tgs(tmp_path / "s.tgs").read_bytes()
    still = samples.still_png(tmp_path / "s.png").read_bytes()
    files = [tgs, gif, tgs, still, gif] * 7  # 35 stickers: two packs (30 + 5 -> 30 + 5)
    record = {
        "kind": "telegram", "name": "Samples", "title": "Sample Pack", "author": "",
        "stickers": [
            {"ref": i, "thumb": i, "emoji": "🙂", "animated": i % 5 in (0, 1, 2, 4)}
            for i in range(len(files))
        ],
    }  # fmt: skip

    async def fake_lookup(clients: Any, text: str) -> dict:
        return record

    async def fake_fetch(clients: Any, rec: dict, ref: Any) -> bytes:
        return files[int(ref)]

    monkeypatch.setattr(api, "lookup", fake_lookup)
    monkeypatch.setattr(api, "fetch", fake_fetch)
    monkeypatch.setattr(jobs, "fetch", fake_fetch)
    api.app.state.redis = redis
    api.app.state.clients = FakeClients(files)
    transport = httpx.ASGITransport(app=api.app)  # no lifespan: state is set above
    yield {
        "redis": redis,
        "client": httpx.AsyncClient(transport=transport, base_url="http://test"),
        "data": tmp_path / "data",
    }
    get_settings.cache_clear()


async def run_queued_job(setup: dict[str, Any], job_id: str) -> None:
    ctx = {"redis": setup["redis"], "clients": None, "data_dir": setup["data"]}
    await jobs.convert_pack(ctx, job_id)


async def test_pack_end_to_end(setup: dict[str, Any]) -> None:
    client: httpx.AsyncClient = setup["client"]
    res = await client.post("/api/sources", json={"link": "https://t.me/addstickers/Samples"})
    assert res.status_code == 200, res.text
    source = res.json()
    assert source["title"] == "Sample Pack" and len(source["stickers"]) == 35

    preview = await client.get(f"/api/sources/{source['id']}/preview/1")
    assert preview.status_code == 200 and preview.headers["content-type"] == "image/gif"

    res = await client.post(
        "/api/jobs", json={"source": source["id"], "indices": list(range(35)), "quality": "small"}
    )
    assert res.status_code == 200, res.text
    job_id = res.json()["id"]
    assert (await client.get(f"/api/jobs/{job_id}")).json()["status"] == "queued"

    await run_queued_job(setup, job_id)
    status = (await client.get(f"/api/jobs/{job_id}")).json()
    assert status["status"] == "done", status
    assert status["done"] == 35 and status["failed"] == 0 and status["animated"] is True
    names = [f["name"] for f in status["files"]]
    assert names == ["Sample Pack 1.wastickers", "Sample Pack 2.wastickers", "Sample Pack.zip"]
    assert [f["count"] for f in status["files"]] == [30, 5, 35]

    config = Config.for_quality("small")  # type: ignore[arg-type]
    pack = await client.get(f"/api/jobs/{job_id}/files/Sample Pack 1.wastickers")
    assert pack.status_code == 200
    with zipfile.ZipFile(io.BytesIO(pack.content)) as z:
        assert z.read("title.txt").decode() == "Sample Pack (1/2)"
        assert z.read("author.txt").decode() == "StickerPort"
        with Image.open(io.BytesIO(z.read("cover.png"))) as tray:
            assert tray.size == (96, 96)
        stickers = [n for n in z.namelist() if n.startswith("sticker_")]
        assert len(stickers) == 30 and stickers[0] == "sticker_01.webp"
        for name in stickers:
            webp = z.read(name)
            assert validate(webp, True, config) is None, name
            assert len(frame_delays(webp)) >= 2  # the still picture too: the pack is animated

    listed = (await client.get(f"/api/jobs/{job_id}/stickers")).json()
    assert len(listed) == 35 and listed[0] == {"n": 0, "emoji": "🙂"}
    one = await client.get(f"/api/jobs/{job_id}/stickers/34")
    assert one.status_code == 200 and one.content[:4] == b"RIFF"
    assert (await client.get(f"/api/jobs/{job_id}/stickers/35")).status_code == 404

    redis = setup["redis"]
    assert (await store.get_job(redis, job_id) or {}).get("downloaded")
    assert not (setup["data"] / "jobs" / job_id / "in").exists()  # sources deleted


async def test_too_few_stickers_refused(setup: dict[str, Any]) -> None:
    client: httpx.AsyncClient = setup["client"]
    source = (await client.post("/api/sources", json={"link": "Samples"})).json()
    res = await client.post("/api/jobs", json={"source": source["id"], "indices": [0, 1]})
    assert res.status_code == 400


async def test_visitor_limit(setup: dict[str, Any]) -> None:
    client: httpx.AsyncClient = setup["client"]
    source = (await client.post("/api/sources", json={"link": "Samples"})).json()
    body = {"source": source["id"], "indices": [0, 1, 2]}
    headers = {"X-SP-Peer": "203.0.113.9"}
    assert (await client.post("/api/jobs", json=body, headers=headers)).status_code == 200
    assert (await client.post("/api/jobs", json=body, headers=headers)).status_code == 200
    assert (await client.post("/api/jobs", json=body, headers=headers)).status_code == 429
    other = {"X-SP-Peer": "203.0.113.10"}
    assert (await client.post("/api/jobs", json=body, headers=other)).status_code == 200


async def test_downloads_only_listed_files(setup: dict[str, Any]) -> None:
    client: httpx.AsyncClient = setup["client"]
    assert (await client.get("/api/jobs/aaaaaaaaaaaa/files/x.zip")).status_code == 404
    assert (await client.get("/api/jobs/..%2F..%2Fetc/files/passwd")).status_code == 404


def test_visitor_address_trusts_cloudflare_only_from_cloudflare() -> None:
    from starlette.requests import Request

    def req(headers: dict[str, str]) -> Request:
        raw = [(k.lower().encode(), v.encode()) for k, v in headers.items()]
        return Request({"type": "http", "headers": raw, "client": ("172.18.0.5", 1234)})

    # through Cloudflare: the visitor is in CF-Connecting-IP
    assert (
        api.client_ip(req({"X-SP-Peer": "162.158.10.1", "CF-Connecting-IP": "198.51.100.7"}))
        == "198.51.100.7"
    )
    # straight to the VPS: a made-up CF-Connecting-IP is ignored
    assert (
        api.client_ip(req({"X-SP-Peer": "198.51.100.9", "CF-Connecting-IP": "1.2.3.4"}))
        == "198.51.100.9"
    )
    # no proxy headers at all (local runs): the connection's own address
    assert api.client_ip(req({})) == "172.18.0.5"


async def test_lookups_are_limited_per_visitor(
    setup: dict[str, Any], monkeypatch: pytest.MonkeyPatch
) -> None:
    monkeypatch.setenv("SP_MAX_HOURLY_LOOKUPS", "2")
    get_settings.cache_clear()
    client: httpx.AsyncClient = setup["client"]
    me = {"X-SP-Peer": "203.0.113.30"}
    for _ in range(2):
        assert (
            await client.post("/api/sources", json={"link": "Samples"}, headers=me)
        ).status_code == 200
    assert (
        await client.post("/api/sources", json={"link": "Samples"}, headers=me)
    ).status_code == 429
