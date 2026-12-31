"""Sample stickers made at test time, so no binary files live in the repo."""

import gzip
import json
import shutil
import subprocess  # noqa: S404
from pathlib import Path

from PIL import Image, ImageDraw

HAS_FFMPEG = shutil.which("ffmpeg") is not None and shutil.which("ffprobe") is not None


def still_png(path: Path, size: tuple[int, int] = (800, 600), noisy: bool = False) -> Path:
    if noisy:
        img = Image.effect_noise(size, 120).convert("RGBA")
    else:
        img = Image.new("RGBA", size, (0, 0, 0, 0))
        ImageDraw.Draw(img).ellipse((50, 50, size[0] - 50, size[1] - 50), fill=(220, 40, 90, 255))
    img.save(path)
    return path


def gif(path: Path, frames: int = 12, duration: int = 80) -> Path:
    images = []
    for i in range(frames):
        img = Image.new("RGB", (300, 300), "white")
        ImageDraw.Draw(img).rectangle((i * 20, 100, i * 20 + 60, 160), fill="blue")
        images.append(img)
    images[0].save(path, save_all=True, append_images=images[1:], duration=duration, loop=0)
    return path


def animated_webp(path: Path, frames: int = 10) -> Path:
    images = [Image.new("RGBA", (256, 256), (i * 25, 100, 200, 255)) for i in range(frames)]
    images[0].save(path, "WEBP", save_all=True, append_images=images[1:], duration=60, loop=0)
    return path


def tgs(path: Path, seconds: float = 3.0, fps: int = 60) -> Path:
    """A Lottie animation of a circle moving across a 512x512 canvas, gzipped like Telegram's."""
    frames = int(seconds * fps)
    lottie = {
        "v": "5.5.2", "fr": fps, "ip": 0, "op": frames, "w": 512, "h": 512, "ddd": 0, "assets": [],
        "layers": [{
            "ddd": 0, "ind": 1, "ty": 4, "nm": "dot", "sr": 1, "ip": 0, "op": frames, "st": 0,
            "ks": {
                "o": {"a": 0, "k": 100}, "r": {"a": 0, "k": 0}, "a": {"a": 0, "k": [0, 0, 0]},
                "s": {"a": 0, "k": [100, 100, 100]},
                "p": {"a": 1, "k": [
                    {"t": 0, "s": [100, 256, 0], "i": {"x": 0.5, "y": 0.5},
                     "o": {"x": 0.5, "y": 0.5}},
                    {"t": frames, "s": [412, 256, 0]},
                ]},
            },
            "shapes": [{"ty": "gr", "it": [
                {"ty": "el", "p": {"a": 0, "k": [0, 0]}, "s": {"a": 0, "k": [160, 160]}},
                {"ty": "fl", "c": {"a": 0, "k": [0.1, 0.6, 0.4, 1]}, "o": {"a": 0, "k": 100}},
                {"ty": "tr", "p": {"a": 0, "k": [0, 0]}, "a": {"a": 0, "k": [0, 0]},
                 "s": {"a": 0, "k": [100, 100]}, "r": {"a": 0, "k": 0}, "o": {"a": 0, "k": 100}},
            ]}],
        }],
    }  # fmt: skip
    path.write_bytes(gzip.compress(json.dumps(lottie).encode()))
    return path


def webm_with_alpha(path: Path, seconds: float = 3.0) -> Path:
    """A VP9 WebM with a see-through background, like Telegram's video stickers."""
    subprocess.run(  # noqa: S603
        ["ffmpeg", "-v", "error", "-y", "-f", "lavfi",
         "-i", f"color=c=black@0.0:s=512x512:d={seconds}:r=30,format=rgba",
         "-f", "lavfi", "-i", f"testsrc=s=128x128:d={seconds}:r=30,format=rgba",
         "-filter_complex", "[0][1]overlay=x='t*100':y=200:format=auto,format=rgba",
         "-c:v", "libvpx-vp9", "-pix_fmt", "yuva420p", "-b:v", "500k", str(path)],
        check=True, timeout=120,
    )  # fmt: skip
    return path


def mp4(path: Path, seconds: float = 5.0) -> Path:
    subprocess.run(  # noqa: S603
        ["ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", f"testsrc=s=640x360:d={seconds}:r=30",
         "-c:v", "libx264", "-pix_fmt", "yuv420p", str(path)],
        check=True, timeout=120,
    )  # fmt: skip
    return path
