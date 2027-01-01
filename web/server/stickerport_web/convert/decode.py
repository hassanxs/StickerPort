"""Decoders. Every source becomes RGBA frames at 512x512.

Sources are detected by their first bytes, never by name: TGS (gzip Lottie), WebM (VP8/VP9 with a
see-through background), GIF, animated WebP, video (MP4, MOV, 3GP) or a still image.
"""

import gzip
import json
import shutil
import subprocess  # noqa: S404 - ffmpeg is run with fixed arguments, no shell
from enum import StrEnum
from pathlib import Path

from PIL import Image, ImageSequence

from stickerport_web.convert.frames import Frame, fit, resample
from stickerport_web.convert.rules import MAX_DURATION_MS, STICKER_SIZE

HEAD_BYTES = 21
FFMPEG_TIMEOUT_S = 60
MAX_TGS_JSON_BYTES = 8 * 1024 * 1024  # a gzip bomb guard; real TGS files are well under 1 MB
MAX_PIXELS = 40_000_000  # refuse decompression bombs in still images
DEFAULT_CLIP_MS = 3_000  # a video without a chosen clip gives its first seconds

Image.MAX_IMAGE_PIXELS = MAX_PIXELS


class Source(StrEnum):
    TGS = "tgs"
    WEBM = "webm"
    GIF = "gif"
    ANIMATED_WEBP = "animated_webp"
    VIDEO = "video"
    STILL = "still"


class DecodeError(Exception):
    pass


def detect(head: bytes) -> Source:
    """The kind of file from its first bytes."""
    if head[:2] == b"\x1f\x8b":
        return Source.TGS
    if head[:4] == b"\x1a\x45\xdf\xa3":
        return Source.WEBM
    if head[:4] == b"GIF8":
        return Source.GIF
    if head[4:8] == b"ftyp":
        return Source.VIDEO
    if (
        len(head) >= HEAD_BYTES
        and head[:4] == b"RIFF"
        and head[8:16] == b"WEBPVP8X"
        and head[20] & 0x02
    ):
        return Source.ANIMATED_WEBP
    return Source.STILL


def detect_file(path: Path) -> Source:
    with path.open("rb") as f:
        return detect(f.read(HEAD_BYTES))


def is_animated(path: Path) -> bool:
    """True when the file has more than one frame, so it must go into an animated pack."""
    source = detect_file(path)
    if source in (Source.TGS, Source.WEBM, Source.VIDEO):
        return True
    if source in (Source.GIF, Source.ANIMATED_WEBP):
        try:
            with Image.open(path) as img:
                return getattr(img, "n_frames", 1) > 1
        except OSError:
            return False
    return False


def decode_still(path: Path) -> Image.Image:
    try:
        with Image.open(path) as img:
            img.seek(0)
            img.load()
            return fit(img)
    except (OSError, Image.DecompressionBombError) as e:
        raise DecodeError("This picture can't be read.") from e


def decode_frames(path: Path, fps: int, clip_ms: tuple[int, int] | None = None) -> list[Frame]:
    """Animated frames for any source; a still image gives one frame."""
    source = detect_file(path)
    match source:
        case Source.TGS:
            return decode_tgs(path, fps)
        case Source.WEBM | Source.VIDEO:
            start, length = clip_ms or (0, DEFAULT_CLIP_MS if source == Source.VIDEO else None)
            return decode_ffmpeg(path, fps, start_ms=start, length_ms=length)
        case Source.GIF | Source.ANIMATED_WEBP:
            return resample(decode_pillow_animation(path), fps)
        case Source.STILL:
            return [Frame(decode_still(path), 500)]


def decode_strip(path: Path, durations: list[int], fps: int | None = None) -> list[Frame]:
    """Frames made in the browser (moving words, edited GIFs and videos), sent as one PNG with the
    frames stacked top to bottom; durations says how long each shows, in ms."""
    count = len(durations)
    try:
        with Image.open(path) as img:
            if img.format not in ("PNG", "WEBP") or img.size != (
                STICKER_SIZE,
                STICKER_SIZE * count,
            ):
                raise DecodeError("These frames can't be read.")
            img.load()
            strip = img.convert("RGBA")
    except (OSError, Image.DecompressionBombError) as e:
        raise DecodeError("These frames can't be read.") from e
    size = STICKER_SIZE
    frames = [
        Frame(strip.crop((0, i * size, size, (i + 1) * size)), ms) for i, ms in enumerate(durations)
    ]
    return resample(frames, fps) if fps else frames


def decode_tgs(path: Path, fps: int) -> list[Frame]:
    """Samples the Lottie animation at fps in real time. Longer than 10 s is cut, not sped up;
    durations add up exactly to the rendered length."""
    from rlottie_python import LottieAnimation  # imported here: a native library

    try:
        with gzip.open(path, "rb") as f:
            data = f.read(MAX_TGS_JSON_BYTES + 1)
        if len(data) > MAX_TGS_JSON_BYTES:
            raise DecodeError("This animation is too large.")
        json.loads(data)  # rlottie crashes on some invalid input; check it is JSON first
        anim = LottieAnimation.from_data(data.decode("utf-8"))
    except (OSError, ValueError, UnicodeDecodeError) as e:
        raise DecodeError("This animated sticker can't be read.") from e
    try:
        total = anim.lottie_animation_get_totalframe()
        native_ms = max(anim.lottie_animation_get_duration() * 1000, 1.0)
        length_ms = min(native_ms, MAX_DURATION_MS)
        # At least 2 frames: WhatsApp rejects one-frame animated stickers.
        count = max(round(length_ms * fps / 1000), 2)
        frames: list[Frame] = []
        previous_end = 0
        for i in range(count):
            # i / count (never 1.0): the last frame must not repeat the first, or loops stutter.
            pos = (i * length_ms / count) / native_ms
            n = min(int(pos * total), max(total - 1, 0))
            image = anim.render_pillow_frame(frame_num=n, width=STICKER_SIZE, height=STICKER_SIZE)
            end = round((i + 1) * length_ms / count)
            frames.append(Frame(image.convert("RGBA"), end - previous_end))
            previous_end = end
        return frames
    finally:
        anim.lottie_animation_destroy()


def decode_pillow_animation(path: Path) -> list[Frame]:
    """GIF and animated WebP frames with their own delays, cut at 10 s."""
    frames: list[Frame] = []
    total = 0
    try:
        with Image.open(path) as img:
            for frame in ImageSequence.Iterator(img):
                ms = int(frame.info.get("duration", 100) or 0)
                if ms < 20:  # browsers play 0-19 ms GIF frames at 100 ms
                    ms = 100
                frames.append(Frame(fit(frame.copy()), ms))
                total += ms
                if total >= MAX_DURATION_MS:
                    break
    except (OSError, Image.DecompressionBombError) as e:
        raise DecodeError("This animation can't be read.") from e
    return frames


def _probe_codec(path: Path) -> str:
    ffprobe = shutil.which("ffprobe") or "ffprobe"
    out = subprocess.run(  # noqa: S603
        [
            ffprobe,
            "-v",
            "error",
            "-select_streams",
            "v:0",
            "-show_entries",
            "stream=codec_name",
            "-of",
            "default=nw=1:nk=1",
            "-protocol_whitelist",
            "file",
            str(path),
        ],
        capture_output=True,
        timeout=FFMPEG_TIMEOUT_S,
        check=False,
        text=True,
    )
    return out.stdout.strip()


def decode_ffmpeg(
    path: Path, fps: int, start_ms: int = 0, length_ms: int | None = None
) -> list[Frame]:
    """WebM and video frames through ffmpeg, scaled and centred on a transparent 512x512 canvas.

    VP8/VP9 keep their see-through background only with libvpx's decoders. ffmpeg runs with a
    timeout and may read only the one local file."""
    ffmpeg = shutil.which("ffmpeg") or "ffmpeg"
    codec = _probe_codec(path)
    decoder = {"vp9": ["-c:v", "libvpx-vp9"], "vp8": ["-c:v", "libvpx"]}.get(codec, [])
    length = min(length_ms or MAX_DURATION_MS, MAX_DURATION_MS)
    size = STICKER_SIZE
    vf = (
        f"fps={fps},format=rgba,"
        f"scale={size}:{size}:force_original_aspect_ratio=decrease:flags=lanczos,"
        f"pad={size}:{size}:(ow-iw)/2:(oh-ih)/2:color=black@0"
    )
    cmd = [
        ffmpeg, "-nostdin", "-v", "error", "-protocol_whitelist", "file,pipe",
        "-ss", f"{start_ms / 1000:.3f}", *decoder, "-i", str(path),
        "-t", f"{length / 1000:.3f}", "-an", "-vf", vf,
        "-f", "rawvideo", "-pix_fmt", "rgba", "pipe:1",
    ]  # fmt: skip
    try:
        out = subprocess.run(cmd, capture_output=True, timeout=FFMPEG_TIMEOUT_S, check=False)  # noqa: S603
    except subprocess.TimeoutExpired as e:
        raise DecodeError("This video took too long to read.") from e
    frame_bytes = size * size * 4
    count = len(out.stdout) // frame_bytes
    if count == 0:
        raise DecodeError("This video can't be read.")
    ms = 1000 / fps
    frames = []
    for i in range(count):
        chunk = out.stdout[i * frame_bytes : (i + 1) * frame_bytes]
        duration = round((i + 1) * ms) - round(i * ms)
        frames.append(Frame(Image.frombytes("RGBA", (size, size), chunk), duration))
    return frames


__all__ = [
    "DecodeError",
    "Source",
    "decode_frames",
    "decode_still",
    "decode_strip",
    "detect",
    "is_animated",
]
