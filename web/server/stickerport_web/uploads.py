"""Visitors' own files for "Make your own": saved while they stream in, checked by their contents.

An upload lives in data/uploads/<id>/file for a few hours, long enough to finish a pack, and its
facts (kind, video length) in Redis for as long. Nothing about a file's contents is logged.
"""

import asyncio
import shutil
import subprocess  # noqa: S404 - ffprobe is run with fixed arguments, no shell
from dataclasses import dataclass
from pathlib import Path

from fastapi import UploadFile
from PIL import Image

from stickerport_web.convert.decode import FFMPEG_TIMEOUT_S, HEAD_BYTES, Source, detect
from stickerport_web.convert.rules import STICKER_SIZE

KEEP_S = 3 * 3600
CHUNK = 1024 * 1024
MAX_PICTURE_BYTES = 20 * 1024 * 1024  # photos, GIFs, animated WebP, TGS
MAX_VIDEO_BYTES = 50 * 1024 * 1024
# Still pictures Pillow can read; anything else that isn't a known moving format is refused.
PICTURE_FORMATS = {"PNG", "JPEG", "WEBP", "BMP", "GIF", "TIFF", "ICO"}


class UploadError(Exception):
    """Why a file was refused, in words for the visitor."""


@dataclass(frozen=True)
class Saved:
    path: Path
    kind: str  # "still" | "animated" | "video"
    duration_ms: int | None
    durations: list[int] | None = None  # frames made in the browser: each one's time in ms


def upload_dir(data_dir: Path, upload_id: str) -> Path:
    return data_dir / "uploads" / upload_id


async def save(upload: UploadFile, folder: Path, durations: list[int] | None = None) -> Saved:
    """Streams [upload] to folder/file, refusing it as soon as it is too big or not a sticker."""
    await asyncio.to_thread(folder.mkdir, parents=True, exist_ok=True)
    path = folder / "file"
    head = await upload.read(CHUNK)
    if not head:
        raise UploadError("This file is empty.")
    source = detect(head[:HEAD_BYTES])
    video = source in (Source.VIDEO, Source.WEBM)
    limit = MAX_VIDEO_BYTES if video else MAX_PICTURE_BYTES
    size = len(head)
    with path.open("wb") as f:
        f.write(head)
        while chunk := await upload.read(CHUNK):
            size += len(chunk)
            if size > limit:
                raise UploadError(
                    f"This file is over {limit // (1024 * 1024)} MB. Pick a smaller one."
                )
            f.write(chunk)
    if durations:
        return await asyncio.to_thread(_check_strip, path, durations)
    return await asyncio.to_thread(_check, path, source)


def _check_strip(path: Path, durations: list[int]) -> Saved:
    """A moving sticker made in the browser: a PNG of 512 px frames stacked, one per duration."""
    count = len(durations)
    try:
        with Image.open(path) as img:
            # PNG, or WebP (smaller; the browser makes it where it can)
            ok = img.format in ("PNG", "WEBP") and img.size == (STICKER_SIZE, STICKER_SIZE * count)
            ok = ok and getattr(img, "n_frames", 1) == 1
    except (OSError, Image.DecompressionBombError) as e:
        raise UploadError("These frames can't be read.") from e
    if not ok:
        raise UploadError("These frames can't be read.")
    return Saved(path, "animated", sum(durations), durations)


def _check(path: Path, source: Source) -> Saved:
    if source in (Source.VIDEO, Source.WEBM):
        has_video, ms = _video_ms(path)
        if not has_video:
            raise UploadError("This video can't be read.")
        return Saved(path, "video", ms)  # ms is None when the file doesn't say (some WebM)
    if source == Source.TGS:
        return Saved(path, "animated", None)
    try:
        with Image.open(path) as img:
            if img.format not in PICTURE_FORMATS:
                raise UploadError("This kind of file can't be made into a sticker.")
            frames = getattr(img, "n_frames", 1)
    except (OSError, Image.DecompressionBombError) as e:
        raise UploadError("This file isn't a picture, GIF or video we can read.") from e
    return Saved(path, "animated" if frames > 1 else "still", None)


def _video_ms(path: Path) -> tuple[bool, int | None]:
    """Whether the file has a video stream, and how long it is if it says."""
    ffprobe = shutil.which("ffprobe") or "ffprobe"
    try:
        out = subprocess.run(  # noqa: S603
            [ffprobe, "-v", "error", "-select_streams", "v:0",
             "-show_entries", "format=duration:stream=codec_type",
             "-of", "default=nw=1:nk=1", "-protocol_whitelist", "file", str(path)],
            capture_output=True, timeout=FFMPEG_TIMEOUT_S, check=False, text=True,
        )  # fmt: skip
    except subprocess.TimeoutExpired:
        return False, None
    lines = out.stdout.split()
    if "video" not in lines:
        return False, None
    for value in lines:
        try:
            seconds = float(value)
        except ValueError:
            continue
        if seconds > 0:
            return True, round(seconds * 1000)
    return True, None
