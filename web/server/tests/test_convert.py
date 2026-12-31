from io import BytesIO
from pathlib import Path

import pytest
import samples
from PIL import Image

from stickerport_web.convert.decode import Source, detect_file, is_animated
from stickerport_web.convert.encode import encode_animation, encode_best_fit, encode_tray
from stickerport_web.convert.engine import convert
from stickerport_web.convert.frames import Frame, decimate, presentation_times
from stickerport_web.convert.rules import (
    MAX_TRAY_BYTES,
    TRAY_SIZE,
    Config,
    Quality,
    frame_delays,
    partition,
    validate,
)

needs_ffmpeg = pytest.mark.skipif(not samples.HAS_FFMPEG, reason="ffmpeg not installed")


@pytest.fixture
def files(tmp_path: Path) -> dict[str, Path]:
    made = {
        "still": samples.still_png(tmp_path / "a.png"),
        "noisy": samples.still_png(tmp_path / "n.png", size=(512, 512), noisy=True),
        "gif": samples.gif(tmp_path / "a.gif"),
        "awebp": samples.animated_webp(tmp_path / "a.webp"),
        "tgs": samples.tgs(tmp_path / "a.tgs"),
    }
    if samples.HAS_FFMPEG:
        made["webm"] = samples.webm_with_alpha(tmp_path / "a.webm")
        made["mp4"] = samples.mp4(tmp_path / "a.mp4")
    return made


def test_detects_by_content_not_name(files: dict[str, Path], tmp_path: Path) -> None:
    renamed = tmp_path / "sticker.png"
    renamed.write_bytes(files["tgs"].read_bytes())
    assert detect_file(renamed) == Source.TGS
    assert detect_file(files["gif"]) == Source.GIF
    assert detect_file(files["awebp"]) == Source.ANIMATED_WEBP
    assert detect_file(files["still"]) == Source.STILL
    assert is_animated(files["gif"]) and not is_animated(files["still"])


@pytest.mark.parametrize("quality", list(Quality))
@pytest.mark.parametrize("name", ["gif", "awebp", "tgs", "webm", "mp4"])
def test_animated_sources_pass_whatsapp_rules(
    files: dict[str, Path], name: str, quality: Quality
) -> None:
    if name not in files:
        pytest.skip("ffmpeg not installed")
    config = Config.for_quality(quality)
    result = convert(files[name], animated_pack=True, config=config)
    assert result.ok, result.error
    assert result.webp is not None
    assert validate(result.webp, True, config) is None
    assert len(result.webp) <= config.max_animated_bytes
    assert len(frame_delays(result.webp)) >= 2


@pytest.mark.parametrize("quality", list(Quality))
def test_still_passes_whatsapp_rules(files: dict[str, Path], quality: Quality) -> None:
    config = Config.for_quality(quality)
    result = convert(files["still"], animated_pack=False, config=config)
    assert result.ok and result.webp is not None
    assert validate(result.webp, False, config) is None
    with Image.open(BytesIO(result.webp)) as img:
        assert img.size == (512, 512)
        assert img.convert("RGBA").getpixel((0, 0))[3] == 0  # letterboxed on transparency


def test_noisy_still_is_squeezed_under_100_kb(files: dict[str, Path]) -> None:
    result = convert(files["noisy"], animated_pack=False, config=Config())
    assert result.ok and result.webp is not None
    assert len(result.webp) <= 100 * 1024


def test_still_in_animated_pack_holds_two_frames(files: dict[str, Path]) -> None:
    result = convert(files["still"], animated_pack=True, config=Config())
    assert result.ok and result.webp is not None
    assert len(frame_delays(result.webp)) == 2


def test_frames_that_never_change_stay_animated() -> None:
    image = Image.new("RGBA", (512, 512), (10, 20, 30, 255))
    data = encode_animation([Frame(image, 500), Frame(image, 500)], quality=80)
    assert data is not None
    assert len(frame_delays(data)) == 2


@needs_ffmpeg
def test_webm_keeps_its_see_through_background(files: dict[str, Path]) -> None:
    result = convert(files["webm"], animated_pack=True, config=Config())
    assert result.webp is not None
    with Image.open(BytesIO(result.webp)) as img:
        frame = img.convert("RGBA")
        assert frame.getpixel((5, 5))[3] == 0  # background
        assert frame.getpixel((60, 260))[3] == 255  # the moving square


def test_tgs_keeps_real_time_length(files: dict[str, Path]) -> None:
    result = convert(files["tgs"], animated_pack=True, config=Config())
    assert result.webp is not None
    assert abs(sum(frame_delays(result.webp)) - 3000) <= 20


def test_broken_file_fails_cleanly(tmp_path: Path) -> None:
    bad = tmp_path / "bad.tgs"
    bad.write_bytes(b"\x1f\x8bnot really gzip")
    result = convert(bad, animated_pack=True, config=Config())
    assert not result.ok and result.error


def test_tray_icon_is_96_px_png_under_50_kb() -> None:
    tray = encode_tray(Image.effect_noise((512, 512), 128).convert("RGBA"))
    assert len(tray) <= MAX_TRAY_BYTES
    with Image.open(BytesIO(tray)) as img:
        assert img.format == "PNG" and img.size == (TRAY_SIZE, TRAY_SIZE)


# --- the size ladder -------------------------------------------------------------------------


def busy_frames(count: int) -> list[Frame]:
    """Blurry moving noise: far too big at the top rung, fits further down."""
    return [
        Frame(
            Image.effect_noise((64, 64), 60 + i)
            .convert("RGBA")
            .resize((512, 512), Image.Resampling.BILINEAR),
            50,
        )
        for i in range(count)
    ]


def test_ladder_steps_down_until_it_fits() -> None:
    config = Config.for_quality(Quality.SMALL)
    data = encode_best_fit(busy_frames(40), 20, config)
    assert data is not None
    assert len(data) <= config.max_animated_bytes
    assert len(frame_delays(data)) < 40  # had to drop frames to fit
    assert validate(data, True, config) is None


def test_ladder_gives_up_when_nothing_fits() -> None:
    frames = [Frame(Image.effect_noise((512, 512), 128).convert("RGBA"), 50) for _ in range(60)]
    frames = [Frame(f.image.rotate(i * 7), 50) for i, f in enumerate(frames)]
    assert encode_best_fit(frames, 20, Config.for_quality(Quality.SMALL)) is None


def test_ladder_keeps_the_top_rung_for_simple_stickers() -> None:
    frames = [Frame(Image.new("RGBA", (512, 512), (i * 6, 0, 0, 255)), 50) for i in range(40)]
    data = encode_best_fit(frames, 20, Config())
    assert data is not None
    assert len(frame_delays(data)) == 40  # 20 fps kept: no frames dropped


def test_next_rung_prediction() -> None:
    config = Config()
    last = len(config.ladder) - 1
    assert config.next_rung(last, 10 * 1024, 0) == 0  # tiny: start at the top
    assert config.next_rung(last, 400 * 1024, 0) == last  # huge: nothing better fits
    middle = config.next_rung(last, 100 * 1024, 0)
    assert 0 < middle < last


def test_small_quality_drops_to_15_fps() -> None:
    assert max(r.fps for r in Config.for_quality(Quality.SMALL).ladder) == 15


# --- timing --------------------------------------------------------------------------------


def test_decimate_keeps_total_time() -> None:
    image = Image.new("RGBA", (8, 8))
    frames = [Frame(image, 50) for _ in range(20)]
    out = decimate(frames, 20, 10)
    assert len(out) == 10
    assert sum(f.duration_ms for f in out) == 1000


def test_decimate_caps_at_ten_seconds() -> None:
    image = Image.new("RGBA", (8, 8))
    out = decimate([Frame(image, 100) for _ in range(150)], 10, 10)
    assert sum(f.duration_ms for f in out) <= 10_000


def test_presentation_times_follow_the_clock() -> None:
    picks = presentation_times([0, 100_000, 200_000, 300_000], 20, 400_000)
    assert [ms for _, ms in picks] == [100, 100, 100, 100]


# --- packs ---------------------------------------------------------------------------------


@pytest.mark.parametrize(
    ("count", "sizes"),
    [(2, []), (3, [3]), (30, [30]), (31, [28, 3]), (32, [29, 3]), (33, [30, 3]), (61, [30, 28, 3])],
)
def test_partition(count: int, sizes: list[int]) -> None:
    packs = partition(list(range(count)))
    assert [len(p) for p in packs] == sizes
    assert [x for p in packs for x in p] == (list(range(count)) if sizes else [])


def test_validate_rejects_wrong_size_and_single_frame() -> None:
    buf = BytesIO()
    Image.new("RGBA", (256, 256)).save(buf, "WEBP")
    assert "512x512" in (validate(buf.getvalue(), False, Config()) or "")
    buf = BytesIO()
    Image.new("RGBA", (512, 512)).save(buf, "WEBP")
    assert "single frame" in (validate(buf.getvalue(), True, Config()) or "")
