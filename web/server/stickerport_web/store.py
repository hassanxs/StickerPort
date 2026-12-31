"""What the api and the worker share through Redis: looked-up packs and job progress.

Everything expires after a day. Nothing here holds file contents, and visitors' addresses are only
kept as a hash, to count their jobs."""

import hashlib
import json
import secrets
import time
from typing import Any

from redis.asyncio import Redis

DAY = 24 * 3600
PREFIX = "sp:"


def new_id() -> str:
    return secrets.token_urlsafe(12)


def ip_key(ip: str) -> str:
    return hashlib.sha256(f"stickerport:{ip}".encode()).hexdigest()[:24]


async def put_json(redis: Redis, key: str, value: Any, ttl: int = DAY) -> None:
    await redis.set(PREFIX + key, json.dumps(value), ex=ttl)


async def get_json(redis: Redis, key: str) -> Any:
    raw = await redis.get(PREFIX + key)
    return json.loads(raw) if raw else None


# --- jobs ------------------------------------------------------------------------------------


async def create_job(redis: Redis, job_id: str, fields: dict[str, Any]) -> None:
    key = f"{PREFIX}job:{job_id}"
    await redis.hset(key, mapping={k: json.dumps(v) for k, v in fields.items()})
    await redis.expire(key, DAY)


async def update_job(redis: Redis, job_id: str, **fields: Any) -> None:
    await redis.hset(f"{PREFIX}job:{job_id}", mapping={k: json.dumps(v) for k, v in fields.items()})


async def add_progress(redis: Redis, job_id: str, ok: bool) -> None:
    await redis.hincrby(f"{PREFIX}job:{job_id}", "done" if ok else "failed", 1)


async def get_job(redis: Redis, job_id: str) -> dict[str, Any] | None:
    raw = await redis.hgetall(f"{PREFIX}job:{job_id}")
    if not raw:
        return None
    job: dict[str, Any] = {}
    for k, v in raw.items():
        key = k.decode() if isinstance(k, bytes) else k
        job[key] = json.loads(v)
    return job


# --- limits per visitor ----------------------------------------------------------------------


async def start_visitor_job(
    redis: Redis, ip: str, job_id: str, max_active: int, max_daily: int
) -> str | None:
    """Counts the job against the visitor; returns why it is refused, or None."""
    who = ip_key(ip)
    active_key = f"{PREFIX}active:{who}"
    daily_key = f"{PREFIX}daily:{who}:{time.strftime('%Y%m%d', time.gmtime())}"
    # Forget jobs that died without saying so (a worker restart), after an hour.
    await redis.zremrangebyscore(active_key, 0, time.time() - 3600)
    if await redis.zcard(active_key) >= max_active:
        return "You already have conversions running. Wait for one to finish."
    if int(await redis.get(daily_key) or 0) >= max_daily:
        return "You've reached today's limit. Try again tomorrow."
    await redis.zadd(active_key, {job_id: time.time()})
    await redis.expire(active_key, DAY)
    await redis.incr(daily_key)
    await redis.expire(daily_key, DAY)
    return None


async def finish_visitor_job(redis: Redis, who: str, job_id: str) -> None:
    await redis.zrem(f"{PREFIX}active:{who}", job_id)


async def count_visitor_upload(
    redis: Redis, ip: str, max_daily: int, what: str = "uploads"
) -> str | None:
    """Counts one upload (or cut-out) against the visitor; returns why it is refused, or None."""
    key = f"{PREFIX}{what}:{ip_key(ip)}:{time.strftime('%Y%m%d', time.gmtime())}"
    count = await redis.incr(key)
    await redis.expire(key, DAY)
    if count > max_daily:
        return "You've uploaded a lot today. Try again tomorrow."
    return None


async def within_hourly(redis: Redis, ip: str, what: str, limit: int) -> bool:
    """Counts one request of a kind for the visitor this hour; False once over the limit."""
    key = f"{PREFIX}{what}:{ip_key(ip)}:{time.strftime('%Y%m%d%H', time.gmtime())}"
    count = await redis.incr(key)
    await redis.expire(key, 3600)
    return count <= limit
