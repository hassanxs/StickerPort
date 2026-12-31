"""The pack conversion job, run by the worker."""

import asyncio
import logging
import shutil
import time
from pathlib import Path
from typing import Any

from PIL import Image

from stickerport_web import cutout, store
from stickerport_web.config import get_settings
from stickerport_web.convert.decode import is_animated
from stickerport_web.convert.encode import encode_tray
from stickerport_web.convert.engine import convert
from stickerport_web.convert.rules import Config, Quality, partition
from stickerport_web.packs import PackPart, clean_text, safe_file_name, write_wastickers, write_zip
from stickerport_web.sources import Clients, SourceError, fetch
from stickerport_web.uploads import KEEP_S as UPLOAD_KEEP_S
from stickerport_web.uploads import upload_dir

log = logging.getLogger(__name__)

DOWNLOAD_PARALLEL = 4
KEEP_AFTER_DOWNLOAD_S = 3600
KEEP_MAX_S = 24 * 3600


def job_dir(data_dir: Path, job_id: str) -> Path:
    return data_dir / "jobs" / job_id


async def convert_pack(ctx: dict[str, Any], job_id: str) -> None:
    redis = ctx["redis"]
    clients: Clients = ctx["clients"]
    data_dir: Path = ctx["data_dir"]
    job = await store.get_job(redis, job_id)
    if job is None:
        return
    record = await store.get_json(redis, f"source:{job['source']}")
    work = job_dir(data_dir, job_id)
    try:
        if record is None:
            raise SourceError("This pack has expired. Paste the link again.")
        await store.update_job(redis, job_id, status="running", started=time.time())
        await _run(redis, clients, record, job, work, job_id)
    except SourceError as e:
        await store.update_job(redis, job_id, status="failed", error=str(e))
    except Exception:
        log.exception("job failed")
        await store.update_job(redis, job_id, status="failed", error="Something went wrong.")
    finally:
        shutil.rmtree(work / "in", ignore_errors=True)
        await store.finish_visitor_job(redis, job["who"], job_id)


async def _run(redis, clients: Clients, record: dict, job: dict, work: Path, job_id: str) -> None:  # noqa: ANN001
    indices: list[int] = job["indices"]
    config = Config.for_quality(Quality(job["quality"]))
    inputs = work / "in"
    outputs = work / "out"
    inputs.mkdir(parents=True, exist_ok=True)
    outputs.mkdir(parents=True, exist_ok=True)

    # 1. Download the chosen stickers, a few at a time.
    gate = asyncio.Semaphore(DOWNLOAD_PARALLEL)

    async def download(i: int) -> Path | None:
        async with gate:
            path = inputs / f"{i:03d}"
            ref = record["stickers"][i]["ref"]
            if record["kind"] == "own":  # the visitor's upload, already on this server
                own = upload_dir(work.parent.parent, str(ref)) / "file"
                if not own.is_file():
                    return None
                await asyncio.to_thread(shutil.copyfile, own, path)
                return path
            try:
                data = await fetch(clients, record, ref)
            except SourceError:
                return None
            path.write_bytes(data)
            return path

    paths = await asyncio.gather(*(download(i) for i in indices))
    for p in paths:
        if p is None:
            await store.add_progress(redis, job_id, ok=False)

    # 2. A WhatsApp pack is all still or all moving: moving if any chosen sticker moves.
    def moves(i: int, p: Path) -> bool:
        flag = record["stickers"][i]["animated"]
        return bool(flag) if flag is not None else is_animated(p)

    pairs = [(i, p) for i, p in zip(indices, paths, strict=True) if p is not None]
    animated = any(await asyncio.gather(*(asyncio.to_thread(moves, i, p) for i, p in pairs)))

    # 3. Convert one at a time: the worker container has little CPU to spare.
    made: list[Path] = []
    for i, path in pairs:
        clip = record["stickers"][i].get("clip")
        clip_ms = (int(clip[0]), int(clip[1])) if clip else None
        frames = record["stickers"][i].get("strip")
        strip = (int(frames[0]), int(frames[1])) if frames else None
        result = await asyncio.to_thread(convert, path, animated, config, clip_ms, strip)
        if result.ok and result.webp:
            out = outputs / f"{i:03d}.webp"
            out.write_bytes(result.webp)
            made.append(out)
        path.unlink(missing_ok=True)
        await store.add_progress(redis, job_id, ok=result.ok)

    groups = partition(made)
    if not groups:
        raise SourceError(
            "Fewer than 3 stickers could be converted, and WhatsApp needs at least 3 in a pack."
        )

    # 4. Pack files: a .wastickers per pack (over 30 stickers are split) and one ZIP of all.
    title = clean_text(job.get("title") or record.get("title") or "", "Stickers")
    author = clean_text(job.get("author") or record.get("author") or "", "StickerPort")
    parts = []
    for n, group in enumerate(groups, 1):
        part_title = title if len(groups) == 1 else clean_text(f"{title} ({n}/{len(groups)})", "")
        tray = await asyncio.to_thread(_tray, group[0])
        parts.append(PackPart(part_title, author, tray, group, animated))

    files = []
    base = safe_file_name(title)
    for n, part in enumerate(parts, 1):
        suffix = f" {n}" if len(parts) > 1 else ""
        name = f"{base}{suffix}.wastickers"
        await asyncio.to_thread(write_wastickers, work / name, part)
        files.append({"name": name, "kind": "wastickers", "count": len(part.stickers)})
    zip_name = f"{base}.zip"
    await asyncio.to_thread(write_zip, work / zip_name, parts)
    files.append({"name": zip_name, "kind": "zip", "count": len(made)})
    await store.update_job(
        redis, job_id, status="done", files=files, animated=animated, finished=time.time()
    )


def cutout_dir(data_dir: Path) -> Path:
    return data_dir / "cutouts"


async def cutout_job(ctx: dict[str, Any], token: str) -> dict[str, str]:
    """Cuts the subject out of data/cutouts/<token>.in into <token>.out (a PNG with alpha)."""
    folder = cutout_dir(ctx["data_dir"])
    source = folder / f"{token}.in"
    try:
        data = await asyncio.to_thread(source.read_bytes)
        png = await asyncio.to_thread(cutout.cut, data, get_settings().cutout_model)
        await asyncio.to_thread((folder / f"{token}.out").write_bytes, png)
        return {"ok": "yes"}
    except cutout.CutoutError as e:
        return {"error": str(e)}
    except Exception:
        log.exception("cut-out failed")
        return {"error": "Background removal didn't work. Use the brush instead."}
    finally:
        source.unlink(missing_ok=True)


def _tray(webp: Path) -> bytes:
    with Image.open(webp) as img:
        img.seek(0)
        return encode_tray(img.convert("RGBA"))


async def cleanup(ctx: dict[str, Any]) -> None:
    """Deletes job files once downloaded plus an hour, and everything after a day."""
    redis = ctx["redis"]
    data_dir: Path = ctx["data_dir"]
    now = time.time()
    for folder in ("jobs", "previews", "uploads", "cutouts"):
        root = data_dir / folder
        if not root.is_dir():
            continue
        for d in root.iterdir():
            age = now - d.stat().st_mtime
            keep = {"uploads": UPLOAD_KEEP_S, "cutouts": KEEP_AFTER_DOWNLOAD_S}.get(
                folder, KEEP_MAX_S
            )
            expired = age > keep
            if folder == "jobs" and not expired:
                job = await store.get_job(redis, d.name)
                downloaded = (job or {}).get("downloaded")
                expired = job is None or bool(
                    downloaded and now - downloaded > KEEP_AFTER_DOWNLOAD_S
                )
            if expired:
                if d.is_dir():
                    shutil.rmtree(d, ignore_errors=True)
                else:
                    d.unlink(missing_ok=True)
