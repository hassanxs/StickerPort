"""Frames of a GIF, animated WebP, TGS or video clip, for the browser's editor to change.

Port of the app's AnimatedSource: at most 60 frames (every n-th kept, each showing as long as the
ones it stands for), videos at 15 fps within the chosen clip, cut at 10 s. The frames come back as
one PNG, 512 px frames stacked, with each frame's time alongside.
"""

import io
from pathlib import Path

from PIL import Image

from stickerport_web.convert.decode import (
    DecodeError,
    Source,
    decode_ffmpeg,
    decode_pillow_animation,
    decode_tgs,
    detect_file,
)
from stickerport_web.convert.frames import Frame
from stickerport_web.convert.rules import STICKER_SIZE

MAX_FRAMES = 60
VIDEO_FPS = 15
DEFAULT_CLIP_MS = 3000


def thin(frames: list[Frame], max_frames: int = MAX_FRAMES) -> list[Frame]:
    """Keeps every n-th frame so there are at most max_frames; kept ones show as long as all did."""
    if len(frames) <= max_frames:
        return frames
    step = -(-len(frames) // max_frames)
    return [
        Frame(frames[i].image, sum(f.duration_ms for f in frames[i : i + step]))
        for i in range(0, len(frames), step)
    ]


def frames_for_editor(path: Path, clip: tuple[int, int] | None) -> tuple[bytes, list[int]]:
    """The strip PNG and each frame's time in ms."""
    source = detect_file(path)
    match source:
        case Source.VIDEO | Source.WEBM:
            start, length = clip or (0, DEFAULT_CLIP_MS)
            frames = decode_ffmpeg(path, VIDEO_FPS, start_ms=start, length_ms=length)
        case Source.TGS:
            frames = decode_tgs(path, VIDEO_FPS)
        case Source.GIF | Source.ANIMATED_WEBP:
            frames = decode_pillow_animation(path)
        case _:
            raise DecodeError("This isn't a moving picture.")
    if len(frames) < 2:
        raise DecodeError("This picture doesn't move.")
    frames = thin(frames)
    size = STICKER_SIZE
    strip = Image.new("RGBA", (size, size * len(frames)), (0, 0, 0, 0))
    for i, f in enumerate(frames):
        strip.paste(f.image.convert("RGBA"), (0, i * size))
    buf = io.BytesIO()
    strip.save(buf, "PNG", compress_level=3)
    return buf.getvalue(), [max(16, f.duration_ms) for f in frames]
