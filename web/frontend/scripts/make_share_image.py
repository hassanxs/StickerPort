"""Draws public/og.png, the 1200x630 picture link previews show (WhatsApp, Telegram, X, Facebook).

Porty comes from the app's own Lottie file, the type is Manrope, the colours are the app's.
Run from web/server (it has Pillow and rlottie): uv run python ../frontend/scripts/make_share_image.py
"""

import math
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter, ImageFont
from rlottie_python import LottieAnimation

FRONT = Path(__file__).resolve().parents[1]
PUBLIC = FRONT / "public"
W, H = 1200, 630
SS = 2  # draw at 2x and scale down for smooth edges

VIOLET = (91, 60, 196)
VIOLET_DEEP = (58, 36, 140)
LAVENDER = (233, 227, 255)
OUT = (35, 26, 74)
PINK = (255, 111, 145)
YELLOW = (255, 201, 74)


def font(weight: int, size: int) -> ImageFont.FreeTypeFont:
    f = ImageFont.truetype(str(PUBLIC / "fonts" / "manrope.ttf"), size * SS)
    f.set_variation_by_axes([weight])
    return f


def s(v: float) -> int:
    return round(v * SS)


def glow(base: Image.Image, xy: tuple[float, float], r: float, colour, alpha: int) -> None:
    layer = Image.new("RGBA", base.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    x, y = xy
    d.ellipse([s(x - r), s(y - r), s(x + r), s(y + r)], fill=(*colour, alpha))
    layer = layer.filter(ImageFilter.GaussianBlur(s(r * 0.55)))
    base.alpha_composite(layer)


def star_points(cx, cy, outer, inner, n=5, rot=-90):
    pts = []
    for i in range(n * 2):
        r = outer if i % 2 == 0 else inner
        a = math.radians(rot + 180 / n * i)
        pts.append((s(cx + math.cos(a) * r), s(cy + math.sin(a) * r)))
    return pts


def heart_points(cx, cy, size):
    pts = []
    for i in range(80):
        t = math.tau * i / 80
        x = 16 * math.sin(t) ** 3
        y = -(13 * math.cos(t) - 5 * math.cos(2 * t) - 2 * math.cos(3 * t) - math.cos(4 * t))
        pts.append((s(cx + x * size / 32), s(cy + y * size / 32)))
    return pts


def sticker_tile(img: Image.Image, cx, cy, size, angle, content) -> None:
    """A white die-cut sticker like the ones Porty carries, rotated by angle."""
    tile = Image.new("RGBA", (s(size * 1.6), s(size * 1.6)), (0, 0, 0, 0))
    d = ImageDraw.Draw(tile)
    c = size * 0.8
    h = size / 2
    d.rounded_rectangle([s(c - h), s(c - h), s(c + h), s(c + h)], radius=s(size * 0.24),
                        fill="white", outline=OUT, width=s(3.2))
    content(d, c, c, size)
    tile = tile.rotate(angle, resample=Image.BICUBIC)
    shadow = Image.new("RGBA", tile.size, (0, 0, 0, 0))
    shadow.paste((20, 10, 60, 90), mask=tile.split()[3])
    shadow = shadow.filter(ImageFilter.GaussianBlur(s(6)))
    img.alpha_composite(shadow, (s(cx - size * 0.8), s(cy - size * 0.8 + 6)))
    img.alpha_composite(tile, (s(cx - size * 0.8), s(cy - size * 0.8)))


def heart_content(d, cx, cy, size):
    d.polygon(heart_points(cx, cy + size * 0.03, size * 0.56), fill=PINK)


def star_content(d, cx, cy, size):
    d.polygon(star_points(cx, cy + size * 0.02, size * 0.33, size * 0.15), fill=YELLOW,
              outline=OUT, width=s(2.6))


def main() -> None:
    img = Image.new("RGBA", (s(W), s(H)), (*VIOLET, 255))

    # Depth: a deeper violet at the bottom left, the app's glows on top.
    grad = Image.linear_gradient("L").resize((s(W), s(H))).rotate(-25, expand=False)
    deep = Image.new("RGBA", img.size, (*VIOLET_DEEP, 255))
    img = Image.composite(deep, img, grad.point(lambda v: int(v * 0.75)))
    glow(img, (930, 300), 330, (143, 117, 245), 200)
    glow(img, (1120, 40), 180, (255, 157, 181), 120)
    glow(img, (140, 640), 260, (127, 184, 255), 70)

    d = ImageDraw.Draw(img)

    # Little sparkles in the sky, as in Porty's scenes.
    for x, y, r, col in [(700, 92, 11, YELLOW), (1135, 470, 9, (255, 255, 255)),
                         (650, 520, 7, (203, 192, 238)), (1060, 150, 7, (255, 255, 255))]:
        d.polygon(star_points(x, y, r, r * 0.36, n=4, rot=0), fill=col)

    # Porty, waving: a frame of the app's mascot_hello, big on the right.
    anim = LottieAnimation.from_file(str(PUBLIC / "mascot" / "mascot_hello.json"))
    pw, ph = 152 * 2.75, 172 * 2.75
    porty = anim.render_pillow_frame(28, width=s(pw), height=s(ph)).convert("RGBA")
    shadow = Image.new("RGBA", img.size, (0, 0, 0, 0))
    ImageDraw.Draw(shadow).ellipse([s(800), s(560), s(1080), s(600)], fill=(20, 10, 60, 110))
    img.alpha_composite(shadow.filter(ImageFilter.GaussianBlur(s(12))))
    img.alpha_composite(porty, (s(735), s(130)))

    # The stickers he brings over.
    sticker_tile(img, 1110, 330, 78, -12, heart_content)
    sticker_tile(img, 760, 175, 64, 14, star_content)
    sticker_tile(img, 730, 470, 56, -8, heart_content)

    d = ImageDraw.Draw(img)

    # Brand row: the app's logo tile and name.
    # (the logo is Porty on a violet tile; on violet, the tile gets a light ring)
    d.rounded_rectangle([s(72), s(66), s(136), s(130)], radius=s(17), fill=VIOLET,
                        outline=(203, 192, 238), width=s(2))
    face = anim.render_pillow_frame(0, width=s(56), height=s(63)).convert("RGBA")
    img.alpha_composite(face, (s(76), s(68)))
    d.text((s(150), s(78)), "StickerPort", font=font(700, 34), fill="white")

    # Headline and promise.
    head = font(800, 66)
    y = 182
    for line in ("Telegram & Signal", "stickers, now on", "WhatsApp."):
        d.text((s(72), s(y)), line, font=head, fill="white")
        y += 76
    d.text((s(74), s(y + 22)), "Free · No sign-up · Animated stickers too", font=font(600, 26),
           fill=LAVENDER)

    # Address pill.
    pill = font(700, 24)
    label = "stickerport.x.org.pk"
    tw = d.textlength(label, font=pill) / SS
    x0, y0 = 72, 530
    d.rounded_rectangle([s(x0), s(y0), s(x0 + tw + 48), s(y0 + 52)], radius=s(26), fill="white")
    d.text((s(x0 + 24), s(y0 + 12)), label, font=pill, fill=VIOLET)

    out = img.resize((W, H), Image.LANCZOS).convert("RGB")
    out.save(PUBLIC / "og.png", optimize=True)
    print("wrote", PUBLIC / "og.png", (PUBLIC / "og.png").stat().st_size, "bytes")


if __name__ == "__main__":
    main()
