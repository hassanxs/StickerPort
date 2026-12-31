"""Converts one source file into a WhatsApp sticker. Port of StickerConversionEngine.kt."""

import logging
from dataclasses import dataclass
from pathlib import Path

from PIL import Image

from stickerport_web.convert.decode import (
    DecodeError,
    Source,
    decode_frames,
    decode_still,
    decode_strip,
)
from stickerport_web.convert.decode import detect_file as detect_source
from stickerport_web.convert.encode import encode_best_fit, encode_still
from stickerport_web.convert.frames import Frame
from stickerport_web.convert.rules import Config, validate

log = logging.getLogger(__name__)


@dataclass(frozen=True)
class Result:
    webp: bytes | None
    animated: bool
    error: str | None = None
    preview: Image.Image | None = None  # the first frame, for the tray icon

    @property
    def ok(self) -> bool:
        return self.webp is not None and self.error is None


def convert(
    path: Path,
    animated_pack: bool,
    config: Config,
    clip_ms: tuple[int, int] | None = None,
    strip: tuple[int, int] | None = None,
) -> Result:
    """The pack decides still or animated, not the file: a GIF can hold a single frame, and a
    still picture in an animated pack is held over two frames."""
    try:
        if not animated_pack:
            if strip:  # a still pack takes the first frame of browser-drawn ones
                image = decode_strip(path, strip[0], strip[1])[0].image
            else:
                image = decode_still(path)
            webp = encode_still(image, config)
            if webp is None:
                limit = config.max_static_bytes // 1024
                return Result(None, False, f"The picture can't be made smaller than {limit} KB.")
            return Result(webp, False, validate(webp, False, config), image)
        if strip:  # frames drawn in the browser: (count, ms each)
            frames = decode_strip(path, strip[0], strip[1], config.target_fps)
        else:
            frames = decode_frames(path, config.target_fps, clip_ms)
        if not frames:
            return Result(None, True, "No frames could be read.")
        if len(frames) == 1:
            # WhatsApp rejects single-frame animated stickers, so hold the image over two frames.
            frames = [Frame(frames[0].image, 500), Frame(frames[0].image, 500)]
        webp = encode_best_fit(frames, config.target_fps, config)
        if webp is None:
            limit = config.max_animated_bytes // 1024
            return Result(None, True, f"The animation can't be made smaller than {limit} KB.")
        return Result(webp, True, validate(webp, True, config), frames[0].image)
    except DecodeError as e:
        return Result(None, animated_pack, str(e))
    except MemoryError:
        return Result(None, animated_pack, "Not enough memory to convert this sticker.")
    except Exception:  # one bad file must not stop the pack
        log.exception("conversion failed (%s)", detect_source(path))
        return Result(None, animated_pack, "This sticker could not be converted.")


__all__ = ["Result", "Source", "convert"]
