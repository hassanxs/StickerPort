"""Local demo without Redis, Telegram or Signal: the real api and worker on an in-memory Redis,
with a made-up pack of sample stickers behind any link.

    uv run python scripts/dev_demo.py      (then: npm run dev in web/frontend)
"""

import asyncio
import sys
import tempfile
from pathlib import Path
from typing import Any

import fakeredis
import redis.asyncio as aioredis
import uvicorn
from arq.connections import ArqRedis
from arq.worker import Worker

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tests"))

import samples  # noqa: E402

from stickerport_web import api, jobs  # noqa: E402
from stickerport_web.config import get_settings  # noqa: E402
from stickerport_web.worker import ping  # noqa: E402


def demo_pack(folder: Path) -> tuple[dict[str, Any], list[bytes]]:
    makers = [
        lambda p: samples.tgs(p.with_suffix(".tgs")),
        lambda p: samples.gif(p.with_suffix(".gif")),
        lambda p: samples.still_png(p.with_suffix(".png")),
        lambda p: samples.animated_webp(p.with_suffix(".webp")),
    ]
    if samples.HAS_FFMPEG:
        makers.append(lambda p: samples.webm_with_alpha(p.with_suffix(".webm")))
    files = [makers[i % len(makers)](folder / f"s{i}").read_bytes() for i in range(34)]
    previews = [samples.still_png(folder / f"p{i}.png", (256, 256)).read_bytes() for i in range(2)]
    record = {
        "kind": "telegram", "name": "Demo", "title": "Demo Pack", "author": "",
        "stickers": [
            {"ref": i, "thumb": f"p{i % 2}", "emoji": "🙂", "animated": i % len(makers) != 2}
            for i in range(len(files))
        ],
    }  # fmt: skip
    return record, files + previews


async def main() -> None:
    folder = Path(tempfile.mkdtemp(prefix="sp-demo-"))
    record, files = demo_pack(folder)

    async def lookup(clients: Any, text: str) -> dict:
        return record

    async def fetch(clients: Any, rec: dict, ref: Any) -> bytes:
        if isinstance(ref, str) and ref.startswith("p"):
            return files[-2 + int(ref[1:])]
        await asyncio.sleep(0.1)
        return files[int(ref)]

    api.lookup = lookup
    api.fetch = fetch
    jobs.fetch = fetch

    settings = get_settings()
    server = fakeredis.FakeServer()
    pool = aioredis.ConnectionPool(
        connection_class=fakeredis.FakeAsyncRedisConnection, server=server
    )
    redis = ArqRedis(connection_pool=pool)
    api.app.state.redis = redis
    api.app.state.clients = None

    worker = Worker(
        functions=[ping, jobs.convert_pack],
        redis_pool=redis,
        ctx={"clients": None, "data_dir": settings.data_dir},
        max_jobs=2,
        poll_delay=0.2,
        handle_signals=False,
    )
    config = uvicorn.Config(api.app, host="127.0.0.1", port=8000, lifespan="off")
    print("api on http://127.0.0.1:8000; any link opens the demo pack")
    await asyncio.gather(uvicorn.Server(config).serve(), worker.async_run())


if __name__ == "__main__":
    asyncio.run(main())
