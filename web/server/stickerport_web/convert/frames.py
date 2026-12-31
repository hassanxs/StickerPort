"""Frames and timing. Port of engine/frame/FrameNormalizer.kt and FrameTimingAdjuster.kt."""

from dataclasses import dataclass, replace

from PIL import Image

from stickerport_web.convert.rules import MAX_DURATION_MS, STICKER_SIZE

# Keep safely above 10 ms so no WebP player treats short frames as a 100 ms browser default.
MIN_FRAME_MS = 16


@dataclass(frozen=True)
class Frame:
    image: Image.Image  # RGBA
    duration_ms: int


def fit(image: Image.Image, size: int = STICKER_SIZE) -> Image.Image:
    """`image` fitted into size x size with its aspect ratio kept, centred on transparency."""
    image = image.convert("RGBA")
    if image.size == (size, size):
        return image
    scale = min(size / image.width, size / image.height)
    # At least 1 px, so extreme panoramas still give a valid (thin) sticker.
    w = max(1, round(image.width * scale))
    h = max(1, round(image.height * scale))
    canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    canvas.paste(image.resize((w, h), Image.Resampling.LANCZOS), ((size - w) // 2, (size - h) // 2))
    return canvas


def cap_total(frames: list[Frame]) -> list[Frame]:
    """Enforces the minimum frame delay and trims the animation to WhatsApp's 10 s limit."""
    out: list[Frame] = []
    total = 0
    for f in frames:
        left = MAX_DURATION_MS - total
        if left < MIN_FRAME_MS:
            break
        # Always leaves room for a second frame: WhatsApp rejects single-frame animations.
        duration = min(max(f.duration_ms, MIN_FRAME_MS), MAX_DURATION_MS - MIN_FRAME_MS, left)
        out.append(replace(f, duration_ms=duration))
        total += duration
    return out


def decimate(frames: list[Frame], current_fps: int, target_fps: int) -> list[Frame]:
    """Keeps about target/current of the frames. A dropped frame's time goes to the frame shown
    before it, so playback speed is unchanged."""
    if target_fps >= current_fps or not frames:
        return cap_total(frames)
    keep = target_fps / current_fps
    out: list[Frame] = []
    credit = 1.0 - keep  # keep the first frame, then evenly spaced ones
    for f in frames:
        credit += keep
        if credit >= 1.0 or not out:
            if credit >= 1.0:
                credit -= 1.0
            out.append(f)
        else:
            last = out.pop()
            out.append(replace(last, duration_ms=last.duration_ms + f.duration_ms))
    return cap_total(out)


def presentation_times(pts_us: list[int], target_fps: int, total_us: int) -> list[tuple[int, int]]:
    """The source frame on screen at each tick of a target_fps clock, each with the time until the
    next pick (ms). Keeps real-time speed for any source frame rate."""
    if not pts_us or target_fps <= 0:
        return []
    ordered = sorted(pts_us)
    start = ordered[0]
    end = start + total_us
    interval = 1_000_000 / target_fps
    picks: list[int] = []
    cursor = 0
    tick = 0
    while not picks or start + int(tick * interval) < end:
        t = start + int(tick * interval)
        while cursor + 1 < len(ordered) and ordered[cursor + 1] <= t:
            cursor += 1
        if not picks or picks[-1] != ordered[cursor]:
            picks.append(ordered[cursor])
        tick += 1
    out = []
    for i, pts in enumerate(picks):
        if i + 1 < len(picks):
            nxt = picks[i + 1]
        elif end > pts:
            nxt = end
        else:
            nxt = pts + int(interval)
        out.append((pts, max((nxt - pts) // 1000, MIN_FRAME_MS)))
    return out


def resample(frames: list[Frame], target_fps: int) -> list[Frame]:
    """Re-times variable-delay frames (GIF, animated WebP) onto the target fps clock."""
    if len(frames) < 2:
        return frames
    starts: list[int] = []
    t = 0
    for f in frames:
        starts.append(t)
        t += f.duration_ms * 1000
    by_start = dict(zip(starts, frames, strict=True))
    return [Frame(by_start[pts].image, ms) for pts, ms in presentation_times(starts, target_fps, t)]
