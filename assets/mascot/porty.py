"""Porty, the StickerPort mascot: a die-cut sticker with a peeled violet corner."""
from lot import *

OUT = '#231A4A'
WHITE = '#FFFFFF'
PEEL = '#8F75F5'
PEEL_DARK = '#5B3CC4'
SHADOW = '#CBC0EE'
CHEEK = '#FF9DB5'
TONGUE = '#FF6F91'
SHOE = '#5B3CC4'
YELLOW = '#FFC94A'
PINK = '#FF6F91'
MINT = '#4FD1A5'
SKY = '#7FB8FF'
OW = 3.4  # outline width


def outlined(shapes, c, w=OW, **t):
    return group(shapes + [fill(c), stroke(OUT, w)], **t)


def body_shape():
    return rpoly([(-42, -39, 22), (16, -39, 5), (42, -13, 5), (42, 39, 22), (-42, 39, 22)])


def heart(c=(0, 0), sc=1.0, col=PINK, outline=True, **t):
    h = cubic((0, -4), [((0, -9), (-9, -10), (-9, -3)), ((-9, 2), (-3, 6), (0, 9)),
                        ((3, 6), (9, 2), (9, -3)), ((9, -10), (0, -9), (0, -4))])
    items = [h, fill(col)] + ([stroke(OUT, 2.6 / sc)] if outline else [])
    return group(items, p=t.pop('p', c), s=t.pop('s', (100 * sc, 100 * sc)), **t)


def sticker_tile(content, c=(0, 0), size=34, **t):
    """A little white die-cut sticker holding `content` groups."""
    hs = size / 2
    tile = outlined([rpoly([(-hs, -hs, 8), (hs, -hs, 8), (hs, hs, 8), (-hs, hs, 8)])], WHITE, 2.8)
    return group([tile] + content, p=t.pop('p', c), **t)


def eye(x, kind, look, blink_s, n):
    if kind == 'happy':
        arch = group([path([(-6, 3), (6, 3)], [[0, 0], [0, -8]], [[0, -8], [0, 0]], closed=False),
                      stroke(OUT, 3.6)], p=(x, -6))
        return arch
    parts = [group([ell((0, 0), (12, 16)), fill(OUT)]),
             group([ell((2.4, -3.6), (4.6, 4.6)), fill(WHITE)]),
             group([ell((-2.6, 3.4), (2.2, 2.2)), fill(WHITE)])]
    pos = look if look is not None else (0, 0)
    if is_anim(pos):
        pos = kmap(pos, lambda v: [v[0] + x, v[1] - 6])
    else:
        pos = (pos[0] + x, pos[1] - 6)
    return group(parts, p=pos, s=blink_s if blink_s is not None else (100, 100))


def brows(kind):
    if kind == 'worried':
        return [group([line((-19, -20), (-9, -23)), stroke(OUT, 3)]),
                group([line((19, -20), (9, -23)), stroke(OUT, 3)])]
    if kind == 'determined':
        return [group([line((-20, -23), (-8, -19)), stroke(OUT, 3.4)]),
                group([line((20, -23), (8, -19)), stroke(OUT, 3.4)])]
    return []


def mouth(kind):
    if kind in ('smile', 'open'):
        w, d = (8, 9) if kind == 'smile' else (10, 14)
        m = path([(-w, 0), (w, 0)], [[0, d * 1.1], [0, 0]], [[0, 0], [0, d * 1.1]])
        return group([group([m, fill(OUT)]),
                      group([ell((0, d * 0.62), (w * 0.95, d * 0.42)), fill(TONGUE)])], p=(0, 9))
    if kind == 'o':
        return group([ell((0, 0), (7, 9)), fill(OUT)], p=(0, 13))
    if kind == 'worried':
        return group([path([(-7, 3), (0, 0), (7, 3)], [[0, 0], [-3, 0], [0, 0]], [[0, 0], [3, 0], [0, 0]],
                           closed=False), stroke(OUT, 3)], p=(0, 12))
    if kind == 'grin':
        m = path([(-11, 0), (11, 0)], [[0, 9], [0, 0]], [[0, 0], [0, 9]])
        return group([group([m, fill(WHITE), stroke(OUT, 3)]),
                      group([line((-10, 1.5), (10, 1.5)), stroke(OUT, 2)])], p=(0, 8))
    return group([])


def arm(shoulder, angle, length=26, held=None):
    items = [group([line((0, 0), (0, length)), stroke(OUT, 6.2)]),
             outlined([ell((0, length), (13, 13))], WHITE, 3)]
    if held is not None:
        items.append(group([held], p=(0, length)))
    return group(items, p=shoulder, r=angle)


def leg(hip, angle, side, length=11):
    return group([group([line((0, 0), (0, length)), stroke(OUT, 6.2)]),
                  outlined([ell((3 * side, length + 2), (19, 10))], SHOE, 3)], p=hip, r=angle)


def porty(n, eyes='open', mouth_kind='smile', brow='', look=None, blinks=(), arm_l=20, arm_r=-20,
          arms_front=(False, False), legs=True, leg_l=0, leg_r=0, held_l=None, held_r=None,
          body_r=0, extra_front=None, **t):
    blink_s = blink(blinks, n) if blinks else None
    face = [eye(-14, eyes, look, blink_s, n), eye(14, eyes, look, blink_s, n)] + brows(brow) + [
        group([ell((-27, 9), (10, 6)), fill(CHEEK, 70)]),
        group([ell((27, 9), (10, 6)), fill(CHEEK, 70)]),
        mouth(mouth_kind)]
    flap = outlined([path([(16, -39), (42, -13), (20, -17)])], PEEL, 3)
    body = [group([body_shape(), fill(SHADOW)], p=(4, 5)),
            outlined([body_shape()], WHITE),
            flap,
            group([line((-30, -27), (-22, -33)), stroke(SHADOW, 3.2)])]
    al = arm((-38, 10), arm_l, held=held_l)
    ar = arm((38, 10), arm_r, held=held_r)
    items = []
    if not arms_front[0]: items.append(al)
    if not arms_front[1]: items.append(ar)
    if legs:
        items += [leg((-15, 36), leg_l, -1), leg((15, 36), leg_r, 1)]
    items += body + face
    if arms_front[0]: items.append(al)
    if arms_front[1]: items.append(ar)
    if extra_front: items += extra_front
    inner = group(items, r=body_r)
    return group([inner], **t)


# ---------------------------------------------------------------- props

def cloud(c, sc=1.0, col=WHITE, o=100):
    parts = [ell((-14, 4), (26, 18)), ell((0, -3), (28, 26)), ell((14, 4), (24, 18)), rect((0, 8), (48, 12), 6)]
    return group(parts + [fill(col, o)], p=c, s=(100 * sc, 100 * sc))


def sparkle(c, size=8, col=YELLOW, scale_anim=None, rot=0):
    return group([star((0, 0), size, size * 0.38, 4, 0, 0), fill(col)], p=c,
                 s=scale_anim if scale_anim is not None else (100, 100), r=rot)


def star_sticker(c, sc=1.0, **t):
    return group([star((0, 0), 11, 5, 5, 0, 30), fill(YELLOW), stroke(OUT, 2.6)], p=c, s=(100 * sc, 100 * sc), **t)
