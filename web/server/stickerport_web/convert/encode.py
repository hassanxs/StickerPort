"""WebP encoding. Port of StaticStickerConverter.kt, the ladder in StickerConversionEngine.kt and
the app's native libwebp bridge (Pillow uses the same WebPAnimEncoder)."""

from io import BytesIO

from PIL import Image

from stickerport_web.convert.frames import Frame, decimate
from stickerport_web.convert.rules import MAX_TRAY_BYTES, TRAY_SIZE, Config, Rung


def encode_still(image: Image.Image, config: Config) -> bytes | None:
    """Lossless if it fits (flat art often does), else the highest lossy quality that fits."""
    buf = BytesIO()
    image.save(buf, "WEBP", lossless=True, quality=75, method=4)
    if buf.tell() <= config.max_static_bytes:
        return buf.getvalue()
    best: bytes | None = None
    low, high = 10, config.max_still_quality
    quality = high  # most stickers fit at the top quality, which saves the whole search
    while low <= high:
        buf = BytesIO()
        image.save(buf, "WEBP", quality=quality, method=4, alpha_quality=100)
        if buf.tell() <= config.max_static_bytes:
            best = buf.getvalue()
            low = quality + 1
        else:
            high = quality - 1
        quality = (low + high) // 2
    return best


def _nudged(image: Image.Image) -> Image.Image:
    """libwebp drops a frame that looks like the one before it, so a sticker that never moves would
    end up with one frame, and WhatsApp rejects the whole pack for that. Changing one corner pixel's
    alpha by 1/255 keeps the frame."""
    copy = image.copy()
    r, g, b, a = copy.getpixel((0, 0))
    copy.putpixel((0, 0), (r, g, b, a + 1 if a < 255 else a - 1))
    return copy


def encode_animation(
    frames: list[Frame], quality: int, method: int = 2, minimize_size: bool = False
) -> bytes | None:
    if len(frames) < 2:
        return None
    images = [f.image for f in frames]
    images[-1] = _nudged(images[-1])
    buf = BytesIO()
    images[0].save(
        buf,
        "WEBP",
        save_all=True,
        append_images=images[1:],
        duration=[f.duration_ms for f in frames],
        loop=0,  # WhatsApp requires an endless loop
        quality=quality,
        method=method,
        allow_mixed=True,  # per-frame lossy/lossless choice
        minimize_size=minimize_size,
        alpha_quality=100,
        lossless=False,
    )
    return buf.getvalue() or None


def _encode_rung(
    frames: list[Frame], source_fps: int, rung: Rung, method: int = 2, minimize: bool = False
) -> bytes | None:
    step = decimate(frames, source_fps, rung.fps)
    if len(step) < 2:
        return None
    return encode_animation(step, rung.quality, method, minimize)


def encode_best_fit(frames: list[Frame], source_fps: int, config: Config) -> bytes | None:
    """The best rung that fits, without paying for the ones that clearly won't. Each rung re-encodes
    every frame, so the cheap last rung goes first: its size predicts where to start, and it is the
    fallback. Every real size then narrows the range between the best fit and the last miss."""
    ladder = config.ladder
    last = len(ladder) - 1
    smallest = _encode_rung(frames, source_fps, ladder[last])
    if smallest is not None and len(smallest) > config.max_animated_bytes:
        squeezed = _encode_rung(frames, source_fps, ladder[last], method=4, minimize=True)
        return squeezed if squeezed and len(squeezed) <= config.max_animated_bytes else None
    best = smallest
    fits = last
    too_big = -1
    index = 0 if smallest is None else config.next_rung(last, len(smallest), 0)
    while too_big + 1 <= index < fits:
        data = _encode_rung(frames, source_fps, ladder[index])
        if data is not None and len(data) <= config.max_animated_bytes:
            best = data
            fits = index
        else:
            too_big = index
        index = index + 1 if data is None else config.next_rung(index, len(data), too_big + 1)
    return best


def encode_tray(image: Image.Image) -> bytes:
    """The pack's 96x96 PNG tray icon, under WhatsApp's 50 KB."""
    tray = image.convert("RGBA").resize((TRAY_SIZE, TRAY_SIZE), Image.Resampling.LANCZOS)
    buf = BytesIO()
    tray.save(buf, "PNG", optimize=True)
    if buf.tell() > MAX_TRAY_BYTES:  # only noisy photos; fewer colours always fit
        buf = BytesIO()
        tray.quantize(colors=128, method=Image.Quantize.FASTOCTREE).save(buf, "PNG", optimize=True)
    return buf.getvalue()
