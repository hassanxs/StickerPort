"""The api. Run with: uvicorn stickerport_web.api:app"""

import asyncio
import ipaddress
import re
import shutil
import time
from collections.abc import AsyncIterator
from contextlib import asynccontextmanager
from pathlib import Path
from typing import Any

import httpx
from arq import create_pool
from arq.connections import ArqRedis
from fastapi import FastAPI, File, HTTPException, Query, Request, UploadFile
from fastapi.responses import FileResponse, RedirectResponse, Response
from pydantic import BaseModel, Field
from redis.exceptions import RedisError

from stickerport_web import __version__, cutout, editframes, logs, reminders, store, tgsend, uploads
from stickerport_web.config import get_settings
from stickerport_web.convert.decode import DecodeError
from stickerport_web.convert.rules import Quality
from stickerport_web.jobs import cutout_dir, job_dir
from stickerport_web.sources import Clients, SourceError, fetch, lookup, telegram

logs.setup()


@asynccontextmanager
async def lifespan(app: FastAPI) -> AsyncIterator[None]:
    settings = get_settings()
    settings.data_dir.mkdir(parents=True, exist_ok=True)
    token = settings.telegram_bot_token.get_secret_value() if settings.telegram_bot_token else None
    app.state.clients = Clients.make(token)
    try:
        app.state.redis = await create_pool(settings.redis_settings())
    except (OSError, RedisError):
        # Start anyway; /api/health reports the queue as down.
        app.state.redis = None
    yield
    await app.state.clients.aclose()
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


# --- packs ---------------------------------------------------------------------------------

ID = re.compile(r"^[A-Za-z0-9_-]{8,32}$")
FILE_NAME = re.compile(r"^[^/\\\x00]{1,80}\.(wastickers|zip)$")
IMAGE_TYPES = {b"RIFF": "image/webp", b"\x89PNG": "image/png", b"\xff\xd8\xff": "image/jpeg",
               b"GIF8": "image/gif"}  # fmt: skip


def redis_or_503(request: Request) -> ArqRedis:
    redis = queue(request)
    if redis is None:
        raise HTTPException(503, "The server is starting up. Try again in a moment.")
    return redis


# Cloudflare's addresses (https://www.cloudflare.com/ips/). Only a request that reached NPM from one
# of these may say who the visitor is with CF-Connecting-IP; anyone else could make that header up.
CLOUDFLARE = [
    ipaddress.ip_network(n)
    for n in (
        "173.245.48.0/20", "103.21.244.0/22", "103.22.200.0/22", "103.31.4.0/22",
        "141.101.64.0/18", "108.162.192.0/18", "190.93.240.0/20", "188.114.96.0/20",
        "197.234.240.0/22", "198.41.128.0/17", "162.158.0.0/15", "104.16.0.0/13",
        "104.24.0.0/14", "172.64.0.0/13", "131.0.72.0/22", "2400:cb00::/32", "2606:4700::/32",
        "2803:f800::/32", "2405:b500::/32", "2405:8100::/32", "2a06:98c0::/29", "2c0f:f248::/32",
    )
]  # fmt: skip


def _from_cloudflare(addr: str) -> bool:
    try:
        ip = ipaddress.ip_address(addr)
    except ValueError:
        return False
    return any(ip in net for net in CLOUDFLARE)


def client_ip(request: Request) -> str:
    """The visitor's address. NPM puts the address that reached it in X-Real-IP (overwriting any
    sent by the visitor) and Caddy passes it on as X-SP-Peer; when that peer is Cloudflare, the
    visitor is in CF-Connecting-IP."""
    peer = request.headers.get("x-sp-peer", "").strip() or (
        request.client.host if request.client else "unknown"
    )
    cf = request.headers.get("cf-connecting-ip", "").strip()
    if cf and _from_cloudflare(peer):
        return cf
    return peer


def check_id(value: str) -> str:
    if not ID.match(value):
        raise HTTPException(404, "Not found.")
    return value


class LookupIn(BaseModel):
    link: str = Field(max_length=500)


@app.post("/api/sources")
async def open_pack(body: LookupIn, request: Request) -> dict[str, Any]:
    """Opens the pack in a pasted Telegram or Signal link."""
    redis = redis_or_503(request)
    if not await store.within_hourly(
        redis, client_ip(request), "lookups", get_settings().max_hourly_lookups
    ):
        raise HTTPException(429, "You've opened a lot of packs this hour. Try again later.")
    clients: Clients = request.app.state.clients
    cache_key = None
    if name := telegram.parse_link(body.link):
        cache_key = f"tgset:{name.lower()}"  # Telegram packs are cached by name for a day
    record = await store.get_json(redis, cache_key) if cache_key else None
    if record is None:
        try:
            record = await lookup(clients, body.link)
        except SourceError as e:
            raise HTTPException(400, str(e)) from e
        if cache_key and record["kind"] == "telegram":
            await store.put_json(redis, cache_key, record)
    source_id = store.new_id()
    await store.put_json(redis, f"source:{source_id}", record)
    return {
        "id": source_id,
        "kind": record["kind"],
        "title": record["title"],
        "author": record["author"],
        "stickers": [
            {"emoji": s["emoji"], "animated": s["animated"], "preview": s["thumb"] is not None}
            for s in record["stickers"]
        ],
    }


@app.get("/api/sources/{source_id}/preview/{index}")
async def preview(source_id: str, index: int, request: Request) -> Response:
    """A still (or moving) picture of one sticker, fetched once and kept for a day."""
    redis = redis_or_503(request)
    check_id(source_id)
    record = await store.get_json(redis, f"source:{source_id}")
    if record is None or not 0 <= index < len(record["stickers"]):
        raise HTTPException(404, "Not found.")
    thumb = record["stickers"][index]["thumb"]
    if thumb is None:
        raise HTTPException(404, "No preview.")
    cache = get_settings().data_dir / "previews" / source_id / str(index)
    if cache.exists():
        data = await asyncio.to_thread(cache.read_bytes)
    else:
        try:
            data = await fetch(request.app.state.clients, record, thumb)
        except SourceError as e:
            raise HTTPException(502, str(e)) from e
        cache.parent.mkdir(parents=True, exist_ok=True)
        await asyncio.to_thread(cache.write_bytes, data)
    media = next((t for magic, t in IMAGE_TYPES.items() if data.startswith(magic)), None)
    if media is None:
        raise HTTPException(415, "No preview.")
    return Response(data, media_type=media, headers={"Cache-Control": "private, max-age=86400"})


class JobIn(BaseModel):
    source: str = Field(max_length=32)
    indices: list[int] = Field(min_length=1, max_length=120)
    quality: Quality = Quality.BEST
    title: str = Field("", max_length=128)
    author: str = Field("", max_length=128)


@app.post("/api/jobs")
async def start_job(body: JobIn, request: Request) -> dict[str, str]:
    redis = redis_or_503(request)
    check_id(body.source)
    record = await store.get_json(redis, f"source:{body.source}")
    if record is None:
        raise HTTPException(404, "This pack has expired. Paste the link again.")
    indices = sorted(set(body.indices))
    if indices[0] < 0 or indices[-1] >= len(record["stickers"]):
        raise HTTPException(400, "Pick stickers from the pack.")
    return await queue_job(request, redis, body.source, indices, body)


async def queue_job(
    request: Request, redis: ArqRedis, source: str, indices: list[int], body: Any
) -> dict[str, str]:
    """Counts the job against the visitor and hands it to the worker."""
    settings = get_settings()
    if len(indices) < 3:
        raise HTTPException(400, "Pick at least 3 stickers: WhatsApp needs 3 in a pack.")
    job_id = store.new_id()
    ip = client_ip(request)
    refused = await store.start_visitor_job(
        redis, ip, job_id, settings.max_active_jobs, settings.max_daily_jobs
    )
    if refused:
        raise HTTPException(429, refused)
    await store.create_job(
        redis,
        job_id,
        {
            "status": "queued", "source": source, "indices": indices,
            "quality": body.quality.value, "title": body.title, "author": body.author,
            "total": len(indices), "done": 0, "failed": 0, "who": store.ip_key(ip),
            "created": time.time(),
        },
    )  # fmt: skip
    await redis.enqueue_job("convert_pack", job_id, _job_id=job_id)
    return {"id": job_id}


# --- make your own -------------------------------------------------------------------------


MAX_STRIP_FRAMES = 60


def strip_times(frames: int | None, frame_ms: int, durations: str | None) -> list[int] | None:
    """Each strip frame's time in ms (from frames + frame_ms, or a durations list), or None."""
    if durations:
        try:
            times = [int(x) for x in durations.split(",")]
        except ValueError as e:
            raise HTTPException(400, "These frames can't be read.") from e
        # merged frames (the same picture held) can show for a while, but never past 10 s in all
        ok = 2 <= len(times) <= MAX_STRIP_FRAMES and all(16 <= t <= 10_000 for t in times)
        if not ok or sum(times) > 20_000:
            raise HTTPException(400, "These frames can't be read.")
        return times
    return [frame_ms] * frames if frames else None


@app.post("/api/uploads")
async def upload(
    request: Request,
    file: UploadFile = File(...),  # noqa: B008
    frames: int | None = Query(None, ge=2, le=MAX_STRIP_FRAMES),
    frame_ms: int = Query(50, ge=20, le=1000),
    durations: str | None = Query(None, max_length=600),
) -> dict[str, Any]:
    """One of the visitor's own pictures, GIFs or videos, kept for a few hours. With frames (each
    frame_ms long) or durations (one time per frame, comma-separated), a moving sticker made in
    the browser: a PNG of 512 px frames stacked."""
    times = strip_times(frames, frame_ms, durations)
    redis = redis_or_503(request)
    refused = await store.count_visitor_upload(
        redis, client_ip(request), get_settings().max_daily_uploads
    )
    if refused:
        raise HTTPException(429, refused)
    upload_id = store.new_id()
    folder = uploads.upload_dir(get_settings().data_dir, upload_id)
    try:
        saved = await uploads.save(file, folder, times)
    except uploads.UploadError as e:
        await asyncio.to_thread(shutil.rmtree, folder, True)
        raise HTTPException(400, str(e)) from e
    info = {"kind": saved.kind, "duration_ms": saved.duration_ms, "durations": saved.durations}
    await store.put_json(redis, f"upload:{upload_id}", info, ttl=uploads.KEEP_S)
    return {"id": upload_id, "kind": saved.kind, "duration_ms": saved.duration_ms}


@app.get("/api/uploads/{upload_id}/frames")
async def upload_frames(
    upload_id: str,
    request: Request,
    start_ms: int = Query(0, ge=0, le=24 * 3600 * 1000),
    length_ms: int = Query(editframes.DEFAULT_CLIP_MS, ge=100, le=10_000),
) -> Response:
    """The frames of an uploaded GIF or video (its chosen part), for the editor: one PNG of
    512 px frames stacked, each frame's time in the X-Durations header."""
    redis = redis_or_503(request)
    info = await store.get_json(redis, f"upload:{check_id(upload_id)}")
    if info is None or info["kind"] not in ("animated", "video") or info.get("durations"):
        raise HTTPException(404, "This file can't be edited frame by frame.")
    if not await store.within_hourly(redis, client_ip(request), "frames", 60):
        raise HTTPException(429, "You've opened a lot of clips this hour. Try again later.")
    path = uploads.upload_dir(get_settings().data_dir, upload_id) / "file"
    clip = (start_ms, length_ms) if info["kind"] == "video" else None
    try:
        png, times = await asyncio.to_thread(editframes.frames_for_editor, path, clip)
    except (DecodeError, OSError) as e:
        raise HTTPException(422, "This clip can't be opened for editing.") from e
    return Response(
        png,
        media_type="image/png",
        headers={"X-Durations": ",".join(map(str, times)), "Cache-Control": "no-store"},
    )


class OwnItem(BaseModel):
    upload: str = Field(max_length=32)
    # emojis for the sticker (from its words), kept for Telegram and My Packs
    emoji: str = Field("", max_length=32)
    # The part of a video to use; ignored for pictures and GIFs.
    start_ms: int = Field(0, ge=0, le=24 * 3600 * 1000)
    length_ms: int | None = Field(None, ge=100, le=10_000)


class OwnJobIn(BaseModel):
    items: list[OwnItem] = Field(min_length=1, max_length=30)
    quality: Quality = Quality.BEST
    title: str = Field("", max_length=128)
    author: str = Field("", max_length=128)


@app.post("/api/own-jobs")
async def start_own_job(body: OwnJobIn, request: Request) -> dict[str, str]:
    """Makes a pack of the visitor's own uploads, in their order."""
    redis = redis_or_503(request)
    stickers = []
    for item in body.items:
        check_id(item.upload)
        info = await store.get_json(redis, f"upload:{item.upload}")
        if info is None:
            raise HTTPException(404, "Some files have expired. Add them again.")
        video = info["kind"] == "video"
        stickers.append({
            "ref": item.upload, "thumb": None, "emoji": item.emoji,
            "animated": None if info["kind"] == "still" else True,
            "clip": [item.start_ms, item.length_ms or 3000] if video else None,
            "durations": info.get("durations"),
        })  # fmt: skip
    record = {"kind": "own", "name": "", "title": body.title, "author": body.author,
              "stickers": stickers}  # fmt: skip
    source_id = store.new_id()
    await store.put_json(redis, f"source:{source_id}", record)
    return await queue_job(request, redis, source_id, list(range(len(stickers))), body)


@app.get("/api/jobs/{job_id}")
async def job_status(job_id: str, request: Request) -> dict[str, Any]:
    redis = redis_or_503(request)
    job = await store.get_job(redis, check_id(job_id))
    if job is None:
        raise HTTPException(404, "This conversion has expired.")
    keys = ("status", "total", "done", "failed", "error", "files", "animated")
    return {k: job.get(k) for k in keys}


@app.get("/api/jobs/{job_id}/stickers")
async def job_stickers(job_id: str, request: Request) -> list[dict[str, Any]]:
    """The finished stickers of a job, in order, with their emojis (for saving to My Packs)."""
    redis = redis_or_503(request)
    job = await store.get_job(redis, check_id(job_id))
    if job is None or job.get("status") != "done":
        raise HTTPException(404, "Not found.")
    return [{"n": n, "emoji": s["emoji"]} for n, s in enumerate(job.get("stickers") or [])]


@app.get("/api/jobs/{job_id}/stickers/{n}")
async def job_sticker(job_id: str, n: int, request: Request) -> FileResponse:
    redis = redis_or_503(request)
    job = await store.get_job(redis, check_id(job_id))
    made = (job or {}).get("stickers") or []
    if job is None or job.get("status") != "done" or not 0 <= n < len(made):
        raise HTTPException(404, "Not found.")
    path = job_dir(get_settings().data_dir, job_id) / "out" / made[n]["file"]
    if not await asyncio.to_thread(path.is_file):
        raise HTTPException(404, "This sticker has been deleted.")
    return FileResponse(path, media_type="image/webp")


@app.get("/api/jobs/{job_id}/files/{name}")
async def download(job_id: str, name: str, request: Request) -> FileResponse:
    redis = redis_or_503(request)
    job = await store.get_job(redis, check_id(job_id))
    if job is None or job.get("status") != "done" or not FILE_NAME.match(name):
        raise HTTPException(404, "Not found.")
    if name not in {f["name"] for f in job.get("files") or []}:
        raise HTTPException(404, "Not found.")
    path: Path = job_dir(get_settings().data_dir, job_id) / name
    if not await asyncio.to_thread(path.is_file):
        raise HTTPException(404, "This file has been deleted. Convert the pack again.")
    if not job.get("downloaded"):
        await store.update_job(redis, job_id, downloaded=time.time())
    media = "application/zip"
    return FileResponse(path, media_type=media, filename=name)


# --- background removal --------------------------------------------------------------------

CUTOUT_WAIT_S = 90


@app.post("/api/cutout")
async def remove_background(request: Request, file: UploadFile = File(...)) -> Response:  # noqa: B008
    """The picture's subject cut out by the worker: a PNG the same size, the subject opaque."""
    redis = redis_or_503(request)
    settings = get_settings()
    if not await asyncio.to_thread(cutout.available, settings.cutout_model):
        raise HTTPException(503, "Background removal isn't set up yet. Use the brush instead.")
    refused = await store.count_visitor_upload(
        redis, client_ip(request), settings.max_daily_cutouts, "cutouts"
    )
    if refused:
        raise HTTPException(429, refused)
    data = await file.read(uploads.MAX_PICTURE_BYTES + 1)
    if not data or len(data) > uploads.MAX_PICTURE_BYTES:
        raise HTTPException(400, "This picture is too big.")
    folder = cutout_dir(settings.data_dir)
    token = store.new_id()
    await asyncio.to_thread(folder.mkdir, parents=True, exist_ok=True)
    await asyncio.to_thread((folder / f"{token}.in").write_bytes, data)
    out = folder / f"{token}.out"
    try:
        job = await redis.enqueue_job("cutout_job", token)
        if job is None:
            raise HTTPException(503, "Background removal is busy. Try again.")
        result = await job.result(timeout=CUTOUT_WAIT_S)
    except TimeoutError as e:
        raise HTTPException(504, "Background removal took too long. Use the brush instead.") from e
    if result.get("error"):
        raise HTTPException(422, result["error"])
    try:
        png = await asyncio.to_thread(out.read_bytes)
    finally:
        await asyncio.to_thread(out.unlink, True)
    return Response(png, media_type="image/png", headers={"Cache-Control": "no-store"})


# --- send to Telegram ----------------------------------------------------------------------


def bot_token() -> str:
    token = get_settings().telegram_bot_token
    if token is None:
        raise HTTPException(503, "Telegram isn't set up on this server yet.")
    return token.get_secret_value()


@app.get("/api/telegram/bot")
async def telegram_bot(request: Request) -> dict[str, str]:
    """The bot's @username, for the Login Widget."""
    bot = tgsend.Bot(bot_token(), request.app.state.clients.http)
    try:
        return {"username": await bot.username()}
    except tgsend.SendError as e:
        raise HTTPException(502, str(e)) from e


class TelegramLoginIn(BaseModel):
    id: int
    first_name: str = Field("", max_length=256)
    last_name: str = Field("", max_length=256)
    username: str = Field("", max_length=64)
    photo_url: str = Field("", max_length=512)
    auth_date: int
    hash: str = Field(max_length=128)


@app.post("/api/telegram/login")
async def telegram_login(body: TelegramLoginIn) -> dict[str, str]:
    """Checks a Login Widget answer and gives a session token; nothing about the user is kept."""
    token = bot_token()
    try:
        user_id = tgsend.verify_login(body.model_dump(), token)
    except tgsend.SendError as e:
        raise HTTPException(401, str(e)) from e
    return {"session": tgsend.make_session(user_id, token), "name": body.first_name}


class LinkCodeIn(BaseModel):
    code: str = Field(max_length=64)


@app.get("/api/telegram/code")
async def telegram_code_available() -> dict[str, bool]:
    """Whether codes from the bot are accepted here."""
    return {"available": get_settings().web_check_key is not None}


@app.post("/api/telegram/code")
async def telegram_code(body: LinkCodeIn, request: Request) -> dict[str, str]:
    """Logs in with the code the bot sends in Telegram, the same code the app uses."""
    token = bot_token()
    settings = get_settings()
    key = settings.web_check_key
    if key is None:
        raise HTTPException(503, "Codes from the bot aren't set up yet. Use the Telegram button.")
    redis = redis_or_503(request)
    if not await store.within_hourly(redis, client_ip(request), "codes", 20):
        raise HTTPException(429, "Too many tries. Wait an hour and try again.")
    try:
        user_id = await tgsend.check_link_code(
            body.code, settings.worker_url, key.get_secret_value(), request.app.state.clients.http
        )
    except tgsend.SendError as e:
        raise HTTPException(401, str(e)) from e
    return {"session": tgsend.make_session(user_id, token), "name": ""}


class SendItem(BaseModel):
    upload: str = Field(max_length=32)
    emojis: list[str] = Field(default_factory=list, max_length=20)


class SendIn(BaseModel):
    session: str = Field(max_length=80)
    title: str = Field(min_length=1, max_length=64)
    items: list[SendItem] = Field(min_length=1, max_length=tgsend.MAX_STICKERS)


@app.post("/api/telegram/send")
async def telegram_send(body: SendIn, request: Request) -> dict[str, str]:
    """Starts sending uploaded stickers to Telegram as the visitor's own new pack."""
    redis = redis_or_503(request)
    token = bot_token()
    try:
        user_id = tgsend.check_session(body.session, token)
    except tgsend.SendError as e:
        raise HTTPException(401, str(e)) from e
    for item in body.items:
        check_id(item.upload)
        if await store.get_json(redis, f"upload:{item.upload}") is None:
            raise HTTPException(404, "Some stickers have expired. Make the pack again.")
    settings = get_settings()
    send_id = store.new_id()
    ip = client_ip(request)
    refused = await store.start_visitor_job(
        redis, ip, send_id, settings.max_active_jobs, settings.max_daily_jobs
    )
    if refused:
        raise HTTPException(429, refused)
    task = {
        "status": "queued", "user": user_id, "title": body.title.strip(), "done": 0,
        "total": len(body.items), "who": store.ip_key(ip),
        "items": [i.model_dump() for i in body.items],
    }  # fmt: skip
    await store.put_json(redis, f"tgsend:{send_id}", task)
    await redis.enqueue_job("telegram_send", send_id, _job_id=f"tg-{send_id}")
    return {"id": send_id}


@app.get("/api/telegram/send/{send_id}")
async def telegram_send_status(send_id: str, request: Request) -> dict[str, Any]:
    redis = redis_or_503(request)
    task = await store.get_json(redis, f"tgsend:{check_id(send_id)}")
    if task is None:
        raise HTTPException(404, "Not found.")
    return {k: task.get(k) for k in ("status", "done", "total", "link", "error")}


# --- occasion reminders --------------------------------------------------------------------


@app.get("/api/push/key")
async def push_key() -> dict[str, str]:
    """The key browsers need to ask for reminders; 503 when reminders aren't set up."""
    settings = get_settings()
    if settings.vapid_private_key is None or not settings.vapid_public_key:
        raise HTTPException(503, "Reminders aren't set up on this server yet.")
    return {"key": settings.vapid_public_key}


class PushKeys(BaseModel):
    p256dh: str = Field(min_length=20, max_length=200)
    auth: str = Field(min_length=8, max_length=100)


class PushIn(BaseModel):
    endpoint: str = Field(max_length=1000)
    keys: PushKeys | None = None


@app.post("/api/push/subscribe")
async def push_subscribe(body: PushIn, request: Request) -> dict[str, bool]:
    """Keeps a browser's push address, to send occasion reminders to it."""
    redis = redis_or_503(request)
    if get_settings().vapid_private_key is None:
        raise HTTPException(503, "Reminders aren't set up on this server yet.")
    if not reminders.valid_endpoint(body.endpoint) or body.keys is None:
        raise HTTPException(400, "This browser's push address can't be used.")
    if not await store.within_hourly(redis, client_ip(request), "push", 20):
        raise HTTPException(429, "Too many tries. Wait an hour and try again.")
    subs = reminders.Subscriptions(get_settings().data_dir)
    ok = await asyncio.to_thread(subs.add, body.endpoint, body.keys.p256dh, body.keys.auth)
    if not ok:
        raise HTTPException(503, "Reminders are full right now. Try again later.")
    return {"ok": True}


@app.post("/api/push/unsubscribe")
async def push_unsubscribe(body: PushIn) -> dict[str, bool]:
    """Forgets a browser's push address: no more reminders."""
    subs = reminders.Subscriptions(get_settings().data_dir)
    await asyncio.to_thread(subs.remove, body.endpoint)
    return {"ok": True}


# --- the Android app -----------------------------------------------------------------------

APP_REPO = "hassanxs/StickerPort"
APP_RELEASES = f"https://github.com/{APP_REPO}/releases/latest"


async def latest_app(request: Request) -> dict[str, Any] | None:
    """The app's latest GitHub release and its APK, looked up at most once an hour. Web releases
    (web-v*) are never marked latest, so this is always the app's."""
    redis = queue(request)
    cached = await store.get_json(redis, "app:latest") if redis is not None else None
    if cached:
        return cached
    try:
        res = await request.app.state.clients.http.get(
            f"https://api.github.com/repos/{APP_REPO}/releases/latest",
            headers={"Accept": "application/vnd.github+json"},
        )
        body = res.json()
    except (httpx.HTTPError, ValueError):
        return None
    apk = next(
        (a for a in body.get("assets") or [] if str(a.get("name", "")).endswith(".apk")), None
    )
    tag = str(body.get("tag_name") or "")
    url = str((apk or {}).get("browser_download_url") or "")
    if (
        res.status_code != 200
        or not apk
        or not tag.startswith("v")
        or not url.startswith(f"https://github.com/{APP_REPO}/releases/download/")
    ):
        return None
    info = {"version": tag, "url": url, "size": int(apk.get("size") or 0)}
    if redis is not None:
        await store.put_json(redis, "app:latest", info, ttl=3600)
    return info


@app.get("/api/app/latest")
async def app_latest(request: Request) -> dict[str, Any]:
    """The Android app's latest version and its APK, for the download button."""
    info = await latest_app(request)
    if info is None:
        return {"version": None, "url": APP_RELEASES, "size": 0}
    return info


@app.get("/api/app/download")
async def app_download(request: Request) -> RedirectResponse:
    """Straight to the latest APK on GitHub (or the releases page if GitHub can't be asked)."""
    info = await latest_app(request)
    return RedirectResponse(info["url"] if info else APP_RELEASES, status_code=302)
