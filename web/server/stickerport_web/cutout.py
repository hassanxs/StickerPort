"""Background removal: the main subject of a picture, found by U²-Net (Apache-2.0 weights).

The app uses Google's on-phone subject segmentation; the web runs U²-Net in the worker instead.
The model file is not in the image: it is put at SP_CUTOUT_MODEL on the VPS (see DEPLOY.md), and
until it is there the feature says it isn't set up. Same steps as rembg's u2net session: 320 px,
ImageNet normalisation, the first output min-max scaled into the alpha.
"""

import io
import threading
from pathlib import Path

from PIL import Image

INPUT = 320
MAX_SIDE = 1600
MEAN = (0.485, 0.456, 0.406)
STD = (0.229, 0.224, 0.225)

_session = None
_lock = threading.Lock()


class CutoutError(Exception):
    """Why no cut-out was made, in words for the visitor."""


def available(model: Path) -> bool:
    return model.is_file()


def _load(model: Path):  # noqa: ANN202 - onnxruntime is imported lazily
    global _session
    with _lock:
        if _session is None:
            import onnxruntime as ort

            options = ort.SessionOptions()
            options.intra_op_num_threads = 1  # the worker is capped at 1.5 CPUs
            options.inter_op_num_threads = 1
            # give memory back after each cut-out: the worker shares 1.5 GB with pack conversions
            options.enable_cpu_mem_arena = False
            options.enable_mem_pattern = False
            _session = ort.InferenceSession(str(model), options, providers=["CPUExecutionProvider"])
        return _session


def cut(data: bytes, model: Path) -> bytes:
    """A PNG the picture's size whose alpha is the subject (opaque) and background (clear)."""
    import numpy as np

    if not available(model):
        raise CutoutError("Background removal isn't set up yet. Use the brush instead.")
    try:
        with Image.open(io.BytesIO(data)) as img:
            img.load()
            picture = img.convert("RGB")
    except (OSError, Image.DecompressionBombError) as e:
        raise CutoutError("This picture can't be read.") from e
    if max(picture.size) > MAX_SIDE:
        picture.thumbnail((MAX_SIDE, MAX_SIDE), Image.Resampling.LANCZOS)
    small = picture.resize((INPUT, INPUT), Image.Resampling.LANCZOS)
    x = np.asarray(small, dtype=np.float32)
    x = x / max(float(x.max()), 1e-6)
    x = (x - np.array(MEAN, dtype=np.float32)) / np.array(STD, dtype=np.float32)
    x = x.transpose(2, 0, 1)[np.newaxis].astype(np.float32)
    session = _load(model)
    pred = session.run(None, {session.get_inputs()[0].name: x})[0][0, 0]
    lo, hi = float(pred.min()), float(pred.max())
    if hi - lo < 1e-6:
        raise CutoutError("No clear subject found to cut out.")
    alpha = ((pred - lo) / (hi - lo) * 255).clip(0, 255).astype(np.uint8)
    mask = Image.fromarray(alpha, "L").resize(picture.size, Image.Resampling.LANCZOS)
    if mask.getextrema()[1] < 128:
        raise CutoutError("No clear subject found to cut out.")
    out = Image.new("RGBA", picture.size, (0, 0, 0, 0))
    out.putalpha(mask)
    buf = io.BytesIO()
    out.save(buf, "PNG", optimize=False)
    return buf.getvalue()
