"""WhatsApp sticker rules and our encoding targets.

Port of the app's engine/ConversionConfig.kt, engine/WhatsAppStickerValidator.kt and
engine/BatchPartitioner.kt. Keep the numbers in step with the app.
"""

import struct
from dataclasses import dataclass, field
from enum import StrEnum
from io import BytesIO

from PIL import Image

STICKER_SIZE = 512
TRAY_SIZE = 96
MAX_TRAY_BYTES = 50 * 1024
MAX_DURATION_MS = 10_000
MIN_PACK = 3
MAX_PACK = 30
MIN_FRAME_MS = 8  # WhatsApp's rule; we encode no frame shorter than frames.MIN_FRAME_MS
PREDICTION_MARGIN = 0.9  # predict 10% low: a wasted attempt costs a second, a skipped one quality


class Quality(StrEnum):
    BEST = "best"
    BALANCED = "balanced"
    SMALL = "small"


@dataclass(frozen=True)
class Rung:
    fps: int
    quality: int
    relative_size: float  # typical output size compared with the first rung


# Smooth and sharp first; trades a little motion before visible blockiness. Relative sizes are
# medians measured on real TGS packs (in the app); re-measure them if a rung changes.
_LADDER = (
    Rung(20, 82, 1.00),
    Rung(20, 68, 0.81),
    Rung(15, 72, 0.62),
    Rung(15, 56, 0.56),
    Rung(12, 60, 0.46),
    Rung(10, 50, 0.36),
    Rung(8, 40, 0.27),
    Rung(5, 25, 0.15),
)


@dataclass(frozen=True)
class Config:
    max_static_bytes: int = 100 * 1024
    max_animated_bytes: int = 500 * 1024
    target_fps: int = 20
    max_still_quality: int = 100
    ladder: tuple[Rung, ...] = field(init=False)

    def __post_init__(self) -> None:
        ladder = tuple(r for r in _LADDER if r.fps <= self.target_fps)
        object.__setattr__(self, "ladder", ladder)

    @classmethod
    def for_quality(cls, quality: Quality) -> "Config":
        return {
            Quality.BEST: cls(100 * 1024, 500 * 1024, 20, 100),
            Quality.BALANCED: cls(70 * 1024, 350 * 1024, 20, 90),
            Quality.SMALL: cls(40 * 1024, 220 * 1024, 15, 80),
        }[quality]

    def next_rung(self, known: int, size: int, start: int) -> int:
        """First rung at or after `start` predicted to fit, knowing rung `known` came out at `size`
        bytes. Falls back to the last rung when none is."""
        first_rung_bytes = size / self.ladder[known].relative_size * PREDICTION_MARGIN
        for i in range(start, len(self.ladder)):
            if first_rung_bytes * self.ladder[i].relative_size <= self.max_animated_bytes:
                return i
        return len(self.ladder) - 1


def frame_delays(webp: bytes) -> list[int]:
    """The delay of each animation frame in ms; empty for a still WebP."""
    delays: list[int] = []
    pos = 12  # after "RIFF", the size and "WEBP"
    while pos + 24 <= len(webp):
        tag = webp[pos : pos + 4]
        (size,) = struct.unpack_from("<I", webp, pos + 4)
        if size > len(webp):
            break
        if tag == b"ANMF":
            delays.append(int.from_bytes(webp[pos + 20 : pos + 23], "little"))
        pos += 8 + size + (size & 1)
    return delays


def validate(webp: bytes, animated: bool, config: Config) -> str | None:
    """Why WhatsApp would reject this sticker, or None. Same rules as StickerPackValidator in
    github.com/WhatsApp/stickers: one bad file makes WhatsApp reject the whole pack."""
    if not webp:
        return "The sticker is empty."
    limit = config.max_animated_bytes if animated else config.max_static_bytes
    if len(webp) > limit:
        return f"Sticker is {len(webp) // 1024} KB; the limit is {limit // 1024} KB."
    try:
        with Image.open(BytesIO(webp)) as img:
            if img.format != "WEBP":
                return "The sticker is not a WebP."
            size = img.size
    except OSError:
        return "The sticker can't be read."
    if size != (STICKER_SIZE, STICKER_SIZE):
        return f"Sticker is {size[0]}x{size[1]}; it must be {STICKER_SIZE}x{STICKER_SIZE}."
    delays = frame_delays(webp)
    if not animated:
        return f"Still sticker has {len(delays)} frames." if len(delays) > 1 else None
    if len(delays) < 2:
        return "Animated sticker has a single frame."
    if min(delays) < MIN_FRAME_MS:
        return f"Shortest frame is {min(delays)} ms; the minimum is {MIN_FRAME_MS} ms."
    if sum(delays) > MAX_DURATION_MS:
        return f"Sticker runs {sum(delays)} ms; the limit is {MAX_DURATION_MS} ms."
    return None


def partition[T](items: list[T]) -> list[list[T]]:
    """Splits stickers into WhatsApp-valid packs of 3..30. A last pack of 1 or 2 borrows from the
    one before it (31 -> 28+3, 32 -> 29+3). Fewer than 3 stickers make no pack."""
    if len(items) < MIN_PACK:
        return []
    chunks = [items[i : i + MAX_PACK] for i in range(0, len(items), MAX_PACK)]
    if len(chunks) > 1 and len(chunks[-1]) < MIN_PACK:
        borrow = MIN_PACK - len(chunks[-1])
        chunks[-1] = chunks[-2][-borrow:] + chunks[-1]
        chunks[-2] = chunks[-2][:-borrow]
    return chunks
