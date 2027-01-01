"""The conversion worker. Run with: arq stickerport_web.worker.WorkerSettings"""

from typing import Any

from arq import cron

from stickerport_web import __version__, logs
from stickerport_web.config import get_settings
from stickerport_web.jobs import cleanup, convert_pack, cutout_job, send_reminders, telegram_send
from stickerport_web.sources import Clients

logs.setup()


async def ping(ctx: dict[str, Any]) -> dict[str, str]:
    """A no-op job: proves the queue and a worker are alive."""
    return {"worker": "ok", "version": __version__}


async def startup(ctx: dict[str, Any]) -> None:
    settings = get_settings()
    token = settings.telegram_bot_token.get_secret_value() if settings.telegram_bot_token else None
    ctx["clients"] = Clients.make(token)
    ctx["data_dir"] = settings.data_dir
    settings.data_dir.mkdir(parents=True, exist_ok=True)


async def shutdown(ctx: dict[str, Any]) -> None:
    await ctx["clients"].aclose()


class WorkerSettings:
    functions = [ping, convert_pack, cutout_job, telegram_send]
    cron_jobs = [
        cron(cleanup, minute={7, 37}, run_at_startup=True),
        # 9:00 and 21:00 in Pakistan (UTC+5), like the app's checks; a reminder goes once a day
        cron(send_reminders, hour={4, 16}, minute=0),
    ]
    on_startup = startup
    on_shutdown = shutdown
    redis_settings = get_settings().redis_settings()
    # Two jobs at a time (packs, or a background removal); a pack converts one by one.
    max_jobs = 2
    job_timeout = 30 * 60
    keep_result = 3600
