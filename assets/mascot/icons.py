"""Draws Porty's face as Android vector drawables: python assets/mascot/icons.py

Writes ic_launcher_foreground.xml, ic_launcher_monochrome.xml, ic_logo.xml and ic_notification.xml to
app/src/main/res/drawable. Shapes and colours match porty.py, without the arms and legs.
"""
import math
import os

OUT = '#FF231A4A'
WHITE = '#FFFFFFFF'
PEEL = '#FF8F75F5'
SHADOW = '#FFCBC0EE'
CHEEK = '#B3FF9DB5'  # 70% opacity
TONGUE = '#FFFF6F91'
K = 0.5523

RES = os.path.join(os.path.dirname(__file__), '..', '..', 'app', 'src', 'main', 'res', 'drawable')


def n(v):
    return f"{v:.2f}".rstrip('0').rstrip('.')


def rpoly(corners, dx=0.0, dy=0.0):
    """Rounded polygon path data, same rounding as lot.rpoly."""
    pts = []
    count = len(corners)
    for k in range(count):
        x, y, r = corners[k]
        px, py, _ = corners[k - 1]
        nx, ny, _ = corners[(k + 1) % count]
        d1, d2 = math.hypot(px - x, py - y), math.hypot(nx - x, ny - y)
        rr = min(r, d1 / 2, d2 / 2)
        a = (x + (px - x) / d1 * rr, y + (py - y) / d1 * rr)
        b = (x + (nx - x) / d2 * rr, y + (ny - y) / d2 * rr)
        pts.append((a, (x, y), b))
    d = []
    for k, (a, c, b) in enumerate(pts):
        a, c, b = [(p[0] + dx, p[1] + dy) for p in (a, c, b)]
        d.append(('M' if k == 0 else 'L') + f"{n(a[0])},{n(a[1])}")
        c1 = (a[0] + (c[0] - a[0]) * K, a[1] + (c[1] - a[1]) * K)
        c2 = (b[0] + (c[0] - b[0]) * K, b[1] + (c[1] - b[1]) * K)
        d.append(f"C{n(c1[0])},{n(c1[1])} {n(c2[0])},{n(c2[1])} {n(b[0])},{n(b[1])}")
    return ''.join(d) + 'Z'


def ellipse(cx, cy, w, h):
    rx, ry = w / 2, h / 2
    return (f"M{n(cx - rx)},{n(cy)}a{n(rx)},{n(ry)} 0,1 0,{n(2 * rx)},0"
            f"a{n(rx)},{n(ry)} 0,1 0,{n(-2 * rx)},0Z")


BODY = [(-42, -39, 22), (16, -39, 5), (42, -13, 5), (42, 39, 22), (-42, 39, 22)]
FLAP = "M16,-39L42,-13L20,-17Z"
MOUTH = "M-8,9L8,9C8,18.9 -8,18.9 -8,9Z"


def face_paths():
    """(pathData, fill, stroke, strokeWidth) back to front, in Porty's own coordinates."""
    p = [
        (rpoly(BODY, 4, 5), SHADOW, None, 0),
        (rpoly(BODY), WHITE, OUT, 3.4),
        (FLAP, PEEL, OUT, 3),
        ("M-30,-27L-22,-33", None, SHADOW, 3.2),
    ]
    for x in (-14, 14):
        p += [(ellipse(x, -6, 12, 16), OUT, None, 0),
              (ellipse(x + 2.4, -9.6, 4.6, 4.6), WHITE, None, 0),
              (ellipse(x - 2.6, -2.6, 2.2, 2.2), WHITE, None, 0)]
    p += [(ellipse(-27, 9, 10, 6), CHEEK, None, 0), (ellipse(27, 9, 10, 6), CHEEK, None, 0),
          (MOUTH, OUT, None, 0), (ellipse(0, 14.6, 7.6, 3.8), TONGUE, None, 0)]
    return p


def path_xml(d, fill, stroke, width, indent):
    attrs = [f'android:pathData="{d}"']
    if fill:
        attrs.append(f'android:fillColor="{fill}"')
    if stroke:
        attrs += [f'android:strokeColor="{stroke}"', f'android:strokeWidth="{n(width)}"',
                  'android:strokeLineCap="round"', 'android:strokeLineJoin="round"']
    pad = ' ' * indent
    return f"{pad}<path\n" + ''.join(f"{pad}    {a}\n" for a in attrs[:-1]) + f"{pad}    {attrs[-1]} />\n"


def vector(comment, body):
    return ('<?xml version="1.0" encoding="utf-8"?>\n'
            f'<!-- {comment} Made by assets/mascot/icons.py. -->\n'
            '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
            '    android:width="108dp"\n    android:height="108dp"\n'
            '    android:viewportWidth="108"\n    android:viewportHeight="108">\n'
            f'{body}</vector>\n')


def face_group(scale, cy=54):
    inner = ''.join(path_xml(*p, indent=8) for p in face_paths())
    return (f'    <group\n        android:translateX="54"\n        android:translateY="{n(cy)}"\n'
            f'        android:scaleX="{n(scale)}"\n        android:scaleY="{n(scale)}">\n{inner}    </group>\n')


def write(name, text):
    with open(os.path.join(RES, name), 'w', encoding='utf-8', newline='\n') as f:
        f.write(text)


# Launcher foreground: Porty inside the 66dp safe circle of the 108dp adaptive canvas.
write('ic_launcher_foreground.xml', vector(
    'Adaptive icon foreground: Porty\'s face. The background is @color/launcher_background.', face_group(0.64, 53)))

# In-app and splash logo: Porty on the brand violet tile.
tile = path_xml("M28,0h52a28,28 0,0 1,28 28v52a28,28 0,0 1,-28 28h-52a28,28 0,0 1,-28 -28v-52a28,28 0,0 1,28 -28z",
                '@color/launcher_background', None, 0, 4)
write('ic_logo.xml', vector('In-app and splash logo: Porty on the brand violet tile.', tile + face_group(0.98, 53)))

# Themed icon: one colour; eyes, mouth and the peeled corner are cut out of the body.
holes = ''.join([rpoly(BODY), "M19,-35L38,-15L21.5,-18.5Z", ellipse(-14, -6, 12, 16), ellipse(14, -6, 12, 16), MOUTH])
mono = path_xml(holes, WHITE, None, 0, 8).replace('<path\n', '<path\n            android:fillType="evenOdd"\n', 1)
write('ic_launcher_monochrome.xml', vector(
    'Themed (monochrome) launcher icon: Porty\'s silhouette.',
    f'    <group\n        android:translateX="54"\n        android:translateY="54"\n'
    f'        android:scaleX="0.5"\n        android:scaleY="0.5">\n{mono}    </group>\n'))
# Status bar icon: the same silhouette on Android's 24dp notification canvas.
note = path_xml(holes, WHITE, None, 0, 8).replace('<path\n', '<path\n            android:fillType="evenOdd"\n', 1)
write('ic_notification.xml', (
    '<?xml version="1.0" encoding="utf-8"?>\n'
    '<!-- Status bar icon while converting: Porty\'s silhouette. Made by assets/mascot/icons.py. -->\n'
    '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
    '    android:width="24dp"\n    android:height="24dp"\n'
    '    android:viewportWidth="24"\n    android:viewportHeight="24">\n'
    '    <group\n        android:translateX="12"\n        android:translateY="12"\n'
    f'        android:scaleX="0.245"\n        android:scaleY="0.245">\n{note}    </group>\n</vector>\n'))
print('ok')
