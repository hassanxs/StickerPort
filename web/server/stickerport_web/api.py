"""The api. Run with: uvicorn stickerport_web.api:app"""

import asyncio
from collections.abc import AsyncIterator
from contextlib import asynccontextmanager

from arq import create_pool
from arq.connections import ArqRedis
from fastapi import FastAPI, Request
from redis.exceptions import RedisError

from stickerport_web import __version__
from stickerport_web.config import get_settings


@asynccontextmanager
async def lifespan(app: FastAPI) -> AsyncIterator[None]:
    settings = get_settings()
    settings.data_dir.mkdir(parents=True, exist_ok=True)
    try:
        app.state.redis = await create_pool(settings.redis_settings())
    except (OSError, RedisError):
        # Start anyway; /api/health reports the queue as down.
        app.state.redis = None
    yield
    if app.state.redis is not None:
        await app.state.redis.aclose()


app = FastAPI(
    title="StickerPort Web",
    version=__version__,
    lifespan=lifespan,
    docs_url=None,
    redoc_url=None,
    openapi_url=None,
)


def queue(request: Request) -> ArqRedis | None:
    return request.app.state.redis


@app.get("/api/health")
async def health(request: Request) -> dict[str, str]:
    """api status, and whether Redis answers."""
    redis = queue(request)
    redis_ok = False
    if redis is not None:
        try:
            redis_ok = bool(await asyncio.wait_for(redis.ping(), timeout=2))
        except (OSError, RedisError, TimeoutError):
            redis_ok = False
    return {"api": "ok", "redis": "ok" if redis_ok else "down", "version": __version__}


@app.get("/api/health/worker")
async def worker_health(request: Request) -> dict[str, str]:
    """Round trip through the queue: enqueue a ping job and wait for a worker to run it."""
    redis = queue(request)
    if redis is None:
        return {"worker": "down", "reason": "no queue"}
    try:
        job = await redis.enqueue_job("ping")
        if job is None:
            return {"worker": "down", "reason": "not queued"}
        result = await job.result(timeout=5)
    except (OSError, RedisError, TimeoutError):
        return {"worker": "down", "reason": "no answer"}
    return dict(result)
