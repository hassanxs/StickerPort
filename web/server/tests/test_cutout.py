"""Background removal: off until the model is there; the U²-Net steps give the subject's alpha."""

import io
from pathlib import Path
from typing import Any

import numpy as np
import pytest
import samples
from PIL import Image

from stickerport_web import cutout


class FakeSession:
    """Stands in for U²-Net: says the middle of the picture is the subject."""

    class Input:
        name = "input.1"

    def get_inputs(self) -> list[Any]:
        return [self.Input()]

    def run(self, outputs: Any, feed: dict[str, np.ndarray]) -> list[np.ndarray]:
        x = feed["input.1"]
        assert x.shape == (1, 3, 320, 320) and x.dtype == np.float32
        pred = np.zeros((1, 1, 320, 320), dtype=np.float32)
        pred[0, 0, 80:240, 80:240] = 1.0
        return [pred]


def test_cut_gives_the_subject_as_alpha(tmp_path: Path, monkeypatch: pytest.MonkeyPatch) -> None:
    model = tmp_path / "u2net.onnx"
    model.write_bytes(b"model")
    monkeypatch.setattr(cutout, "_load", lambda m: FakeSession())
    picture = samples.still_png(tmp_path / "p.png", size=(640, 480)).read_bytes()
    out = Image.open(io.BytesIO(cutout.cut(picture, model)))
    assert out.size == (640, 480) and out.mode == "RGBA"
    alpha = out.getchannel("A")
    assert alpha.getpixel((320, 240)) > 250  # the middle stays
    assert alpha.getpixel((10, 10)) < 5  # the edge goes


def test_cut_refuses_without_a_model(tmp_path: Path) -> None:
    with pytest.raises(cutout.CutoutError, match="isn't set up"):
        cutout.cut(b"x", tmp_path / "missing.onnx")


def test_cut_says_when_nothing_stands_out(tmp_path: Path, monkeypatch: pytest.MonkeyPatch) -> None:
    model = tmp_path / "u2net.onnx"
    model.write_bytes(b"model")

    class Flat(FakeSession):
        def run(self, outputs: Any, feed: dict[str, np.ndarray]) -> list[np.ndarray]:
            return [np.full((1, 1, 320, 320), 0.3, dtype=np.float32)]

    monkeypatch.setattr(cutout, "_load", lambda m: Flat())
    picture = samples.still_png(tmp_path / "p.png").read_bytes()
    with pytest.raises(cutout.CutoutError, match="No clear subject"):
        cutout.cut(picture, model)
