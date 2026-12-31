"""The conversion worker. Run with: arq stickerport_web.worker.WorkerSettings"""

from typing import Any

from stickerport_web import __version__
from stickerport_web.config import get_settings


async def ping(ctx: dict[str, Any]) -> dict[str, str]:
    """A no-op job: proves the queue and a worker are alive."""
    return {"worker": "ok", "version": __version__}


class WorkerSettings:
    functions = [ping]
    redis_settings = get_settings().redis_settings()
    max_jobs = 4
    job_timeout = 300
    keep_result = 3600
