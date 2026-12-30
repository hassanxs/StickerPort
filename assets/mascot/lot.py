"""Tiny Lottie builder: groups listed back-to-front, emitted front-first as Lottie expects."""
import json, math

K = 0.5523


def hexc(h, a=1.0):
    h = h.lstrip('#')
    return [int(h[i:i + 2], 16) / 255 for i in (0, 2, 4)] + [a]


def is_anim(v):
    return isinstance(v, list) and v and isinstance(v[0], dict)


def prop(v):
    if is_anim(v):
        return {"a": 1, "k": v}
    return {"a": 0, "k": v}


EASE = {
    'io': ({"x": [0.42], "y": [0]}, {"x": [0.58], "y": [1]}),
    'lin': ({"x": [0.0], "y": [0]}, {"x": [1.0], "y": [1]}),
    'out': ({"x": [0.2], "y": [0.6]}, {"x": [0.4], "y": [1]}),
    'in': ({"x": [0.6], "y": [0]}, {"x": [0.8], "y": [0.4]}),
    'back': ({"x": [0.3], "y": [0]}, {"x": [0.3], "y": [1.45]}),
}


def kf(*frames, ease='io'):
    """frames: (t, value) or (t, value, ease). Scalars are wrapped in lists."""
    out = []
    for f in frames:
        t, v = f[0], f[1]
        e = f[2] if len(f) > 2 else ease
        v = v if isinstance(v, list) else [v]
        o, i = EASE[e]
        out.append({"t": t, "s": v, "o": o, "i": i})
    # Old-style keyframes (s + e, bare last frame) work in both lottie-android and rlottie.
    for a, b in zip(out, out[1:]):
        a["e"] = b["s"]
    if len(out) > 1:
        out[-1] = {"t": out[-1]["t"], "s": out[-1]["s"]}
    return out


def osc(a, b, period, n, ease='io'):
    """Alternates a,b every half period from t=0 (value a) to t=n; n must be a multiple of period."""
    half = period / 2
    frames, t, cur = [], 0, a
    while t <= n + 0.01:
        frames.append((round(t, 3), cur))
        cur = b if cur == a else a
        t += half
    return kf(*frames, ease=ease)


def blink(times, n, base=100, closed=8):
    frames = [(0, [100, base])]
    for t in times:
        frames += [(t, [100, base]), (t + 3, [100, closed]), (t + 6, [100, base])]
    frames.append((n, [100, base]))
    return kf(*frames)


def tr(p=(0, 0), a=(0, 0), s=(100, 100), r=0, o=100):
    return {"ty": "tr", "p": prop(list(p) if not is_anim(p) else p), "a": prop(list(a)),
            "s": prop(list(s) if not is_anim(s) else s), "r": prop(r), "o": prop(o),
            "sk": prop(0), "sa": prop(0)}


def group(items, **t):
    """Sub-groups back-to-front; shapes then styles, the first style listed drawn lowest."""
    subs = [x for x in items if x["ty"] == "gr"]
    styles = [x for x in items if x["ty"] in ("fl", "st")]
    prims = [x for x in items if x["ty"] not in ("gr", "fl", "st")]
    return {"ty": "gr", "it": list(reversed(subs)) + prims + list(reversed(styles)) + [tr(**t)]}


def fill(c, o=100):
    return {"ty": "fl", "c": prop(hexc(c)), "o": prop(o), "r": 1}


def stroke(c, w, o=100, cap=2, join=2):
    return {"ty": "st", "c": prop(hexc(c)), "o": prop(o), "w": prop(w), "lc": cap, "lj": join, "ml": 4}


def ell(c=(0, 0), size=(10, 10)):
    return {"ty": "el", "p": prop(list(c)), "s": prop(list(size) if not is_anim(size) else size), "d": 1}


def rect(c=(0, 0), size=(10, 10), r=0):
    return {"ty": "rc", "p": prop(list(c)), "s": prop(list(size)), "r": prop(r), "d": 1}


def star(c=(0, 0), outer=10, inner=4.5, pts=5, rot=0, round_=0):
    return {"ty": "sr", "sy": 1, "d": 1, "pt": prop(pts), "p": prop(list(c)), "r": prop(rot),
            "ir": prop(inner), "is": prop(round_), "or": prop(outer), "os": prop(round_)}


def path(v, i=None, o=None, closed=True):
    n = len(v)
    i = i or [[0, 0]] * n
    o = o or [[0, 0]] * n
    return {"ty": "sh", "ks": prop({"c": closed, "v": [list(p) for p in v], "i": [list(p) for p in i],
                                    "o": [list(p) for p in o]})}


def cubic(start, segs, closed=True):
    """SVG-like: start point, then (c1, c2, p) per segment."""
    v, ii, oo = [list(start)], [[0, 0]], [[0, 0]]
    for c1, c2, p in segs:
        oo[-1] = [c1[0] - v[-1][0], c1[1] - v[-1][1]]
        v.append(list(p)); ii.append([c2[0] - p[0], c2[1] - p[1]]); oo.append([0, 0])
    if closed and abs(v[-1][0] - v[0][0]) < 1e-6 and abs(v[-1][1] - v[0][1]) < 1e-6:
        ii[0] = ii[-1]; v.pop(); ii.pop(); oo.pop()
    return path(v, ii, oo, closed)


def line(*pts):
    return path(pts, closed=False)


def rpoly(corners):
    """corners: (x, y, radius) in order; rounded polygon."""
    n = len(corners)
    v, ii, oo = [], [], []
    for k in range(n):
        x, y, r = corners[k]
        px, py, _ = corners[k - 1]
        nx, ny, _ = corners[(k + 1) % n]
        if r <= 0:
            v.append([x, y]); ii.append([0, 0]); oo.append([0, 0]); continue
        def unit(ax, ay):
            d = math.hypot(ax, ay); return ax / d, ay / d, d
        ux, uy, d1 = unit(px - x, py - y)
        wx, wy, d2 = unit(nx - x, ny - y)
        rr = min(r, d1 / 2, d2 / 2)
        a = [x + ux * rr, y + uy * rr]
        b = [x + wx * rr, y + wy * rr]
        v.append(a); ii.append([0, 0]); oo.append([(x - a[0]) * K, (y - a[1]) * K])
        v.append(b); ii.append([(x - b[0]) * K, (y - b[1]) * K]); oo.append([0, 0])
    return path(v, ii, oo, True)


def shape_layer(groups, n, ind, nm=""):
    """groups back-to-front."""
    return {"ddd": 0, "ind": ind, "ty": 4, "nm": nm, "sr": 1, "ao": 0, "ip": 0, "op": n, "st": 0, "bm": 0,
            "ks": {"o": prop(100), "r": prop(0), "p": prop([0, 0, 0]), "a": prop([0, 0, 0]), "s": prop([100, 100, 100])},
            "shapes": list(reversed(groups))}


def comp(w, h, n, layers_back_to_front, name):
    layers = []
    for idx, g in enumerate(layers_back_to_front):
        layers.append(shape_layer(g if isinstance(g, list) else [g], n, idx + 1, f"l{idx}"))
    layers.reverse()
    for idx, l in enumerate(layers):
        l["ind"] = idx + 1
    return {"v": "5.7.4", "fr": 30, "ip": 0, "op": n, "w": w, "h": h, "nm": name, "ddd": 0, "assets": [],
            "layers": layers, "markers": []}


def save(c, fn):
    with open(fn, "w", encoding="utf-8") as f:
        json.dump(c, f, separators=(",", ":"))


def kmap(frames, fn):
    """Applies fn to every keyframe value (s and e)."""
    return [dict(k, s=fn(k['s']), **({'e': fn(k['e'])} if 'e' in k else {})) for k in frames]
