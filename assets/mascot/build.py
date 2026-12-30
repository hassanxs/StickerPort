"""Rebuilds Porty's animations: python assets/mascot/build.py [output folder]

porty.py draws Porty and his props, lot.py turns them into Lottie files.
The output goes to app/src/main/res/raw unless another folder is given.
clouds.json (the sky over the running progress bar) is not built here.
"""
import os
import random
import sys

from porty import *

OUTDIR = sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(__file__), '..', '..', 'app', 'src', 'main', 'res', 'raw')
os.makedirs(OUTDIR, exist_ok=True)


def hello():
    n = 150
    wave = kf((0, -168), (10, -138), (20, -168), (30, -138), (40, -168), (50, -138), (60, -168),
              (75, -168), (85, -138), (95, -168), (105, -138), (115, -168), (130, -168), (150, -168))
    p = porty(n, eyes='open', mouth_kind='open', blinks=(66, 128), arm_l=-28, arm_r=wave,
              arms_front=(True, False), legs=False,
              body_r=kf((0, -3), (75, 3), (150, -3)),
              p=(64, 98), s=(136, 136))
    return comp(152, 172, n, [p], "hello")


def lean():
    n = 210
    look = kf((0, [0, 0]), (30, [0, 0]), (40, [-4, 1]), (80, [-4, 1]), (90, [4, 1]), (130, [4, 1]),
              (140, [0, 0]), (210, [0, 0]))
    dip = kf((0, [64, 98]), (150, [64, 98]), (160, [64, 140]), (178, [64, 140]), (190, [64, 93]),
             (196, [64, 98]), (210, [64, 98]))
    p = porty(n, eyes='open', mouth_kind='smile', look=look, blinks=(20, 112), arm_l=-28, arm_r=28,
              arms_front=(True, True), legs=False, body_r=kf((0, 0), (60, -4), (120, 4), (150, 0), (210, 0)),
              p=dip, s=(136, 136))
    return comp(152, 172, n, [p], "lean")


def box_back():
    return group([
        outlined([path([(-46, -6), (46, -6), (60, -22), (-60, -22)])], '#B79A72', 3),
    ])


def box_front():
    front = outlined([rpoly([(-46, -6, 3), (46, -6, 3), (46, 46, 5), (-46, 46, 5)])], '#E2B985', 3.2)
    tape = group([rect((0, 8), (26, 9), 1), fill('#F5DDB6')])
    label = group([line((-30, 30), (-14, 30)), stroke('#B98A55', 3)])
    label2 = group([line((-30, 37), (-20, 37)), stroke('#B98A55', 3)])
    flap_l = outlined([path([(-46, -6), (-66, 10), (-60, 16), (-40, 0)])], '#D4A873', 3)
    flap_r = outlined([path([(46, -6), (66, 10), (60, 16), (40, 0)])], '#D4A873', 3)
    return group([flap_l, flap_r, front, tape, label, label2])


def question(c, n):
    q = group([group([path([(-5, -3), (0, -8), (5, -3), (0, 3), (0, 6)],
                           [[0, 0], [-3, 0], [0, -3], [3, -2], [0, 0]],
                           [[0, -3], [3, 0], [0, 3], [0, 0], [0, 0]], closed=False), stroke(PEEL_DARK, 3.4)]),
               group([ell((0, 12), (4, 4)), fill(PEEL_DARK)])],
              p=kf((0, [c[0], c[1]]), (n / 2, [c[0], c[1] - 6]), (n, [c[0], c[1]])),
              o=kf((0, 0), (20, 0), (35, 100), (150, 100), (170, 0), (180, 0)))
    return q


def empty():
    n = 180
    look = kf((0, [0, 0]), (25, [0, 0]), (35, [-4, 0]), (70, [-4, 0]), (80, [4, 0]), (115, [4, 0]),
              (125, [0, -2]), (180, [0, 0]))
    peek = kf((0, [120, 108]), (90, [120, 100]), (180, [120, 108]))
    p = porty(n, eyes='open', mouth_kind='o', look=look, blinks=(55, 140), arm_l=140, arm_r=-140,
              arms_front=(False, False), legs=False, p=peek, s=(86, 86))
    scene = group([box_back(), p, group([box_front()], p=(0, 0))], p=(0, 0))
    boxed = group([box_back()], p=(120, 128))
    front = group([box_front()], p=(120, 128))
    return comp(240, 190, n, [boxed, p, front, question((196, 40), n)], "empty")


def wifi_off(c, n):
    arcs = []
    for r in (8, 15, 22):
        arcs.append(group([path([(-r, 0), (0, -r * 0.62), (r, 0)], [[0, 0], [-r * 0.55, 0], [0, 0]],
                                [[0, 0], [r * 0.55, 0], [0, 0]], closed=False), stroke(PEEL, 4)]))
    dot = group([ell((0, 6), (6, 6)), fill(PEEL)])
    slash = group([line((-18, -20), (18, 12)), stroke('#E5484D', 4.2)])
    blinko = kf((0, 100), (15, 35), (30, 100), (45, 35), (60, 100), (120, 100))
    return group([group(arcs + [dot], p=(0, 2), o=blinko), slash], p=c)


def offline():
    n = 120
    plug = group([group([path([(0, 9), (-4, 22), (6, 34), (-2, 48)], [[0, 0], [2, -6], [-4, -4], [0, 0]],
                              [[-2, 6], [4, 4], [-2, 6], [0, 0]], closed=False), stroke(OUT, 3.4)]),
                  outlined([rect((0, 0), (16, 18), 3)], PEEL_DARK, 2.6),
                  group([line((-4, -9), (-4, -16)), stroke(OUT, 3)]),
                  group([line((4, -9), (4, -16)), stroke(OUT, 3)])],
                 r=kf((0, 140), (30, 128), (60, 140), (90, 128), (120, 140)))
    p = porty(n, eyes='open', brow='worried', mouth_kind='worried', blinks=(40, 95),
              arm_l=kf((0, 120), (30, 112), (60, 120), (90, 112), (120, 120)), arm_r=-24, held_l=plug,
              legs=True, body_r=kf((0, -2), (60, 2), (120, -2)), p=(124, 110), s=(90, 90))
    drop = group([cubic((0, -7), [((3, -2), (5, 2), (0, 5)), ((-5, 2), (-3, -2), (0, -7))]), fill(SKY), stroke(OUT, 2)],
                 p=kf((0, [170, 58]), (40, [170, 58]), (70, [172, 72]), (120, [172, 72])),
                 o=kf((0, 0), (40, 0), (44, 100), (64, 100), (72, 0), (120, 0)))
    shadow = group([ell((124, 164), (92, 12)), fill(SHADOW, 60)])
    sock = group([outlined([rpoly([(-12, -10, 4), (12, -10, 4), (12, 10, 4), (-12, 10, 4)])], WHITE, 2.6),
                  group([ell((-4, 0), (3.5, 6)), fill(OUT)]), group([ell((4, 0), (3.5, 6)), fill(OUT)])], p=(34, 156))
    return comp(220, 190, n, [shadow, sock, p, drop, wifi_off((124, 30), n)], "offline")


def confetti(n, origin, count=16, seed=4):
    rnd = random.Random(seed)
    cols = [YELLOW, PINK, MINT, PEEL, SKY]
    out = []
    for k in range(count):
        ang = -math.pi / 2 + (k / (count - 1) - 0.5) * 2.6
        dist = rnd.uniform(60, 100)
        dx, dy = math.cos(ang) * dist, math.sin(ang) * dist
        start = rnd.randint(0, 6)
        end = start + rnd.randint(55, 75)
        x0, y0 = origin
        pos = kf((0, [x0, y0]), (start, [x0, y0]), (start + 18, [x0 + dx, y0 + dy], 'out'),
                 (end, [x0 + dx * 1.3, y0 + dy + 90], 'in'), (n, [x0 + dx * 1.3, y0 + dy + 90]))
        op = kf((0, 0), (start, 0), (start + 2, 100), (end - 12, 100), (end, 0), (n, 0))
        rot = kf((0, 0), (n, rnd.choice([-1, 1]) * rnd.randint(300, 600)), ease='lin')
        shape = rect((0, 0), (8, 4.5), 1) if k % 3 else ell((0, 0), (6, 6))
        out.append(group([shape, fill(cols[k % len(cols)])], p=pos, o=op, r=rot))
    return out


def added():
    n = 120
    hop = kf((0, [110, 128]), (10, [110, 132]), (24, [110, 104], 'out'), (40, [110, 128], 'in'),
             (46, [110, 131]), (52, [110, 128]), (64, [110, 128]), (72, [110, 132]), (86, [110, 108], 'out'),
             (100, [110, 128], 'in'), (106, [110, 130]), (120, [110, 128]))
    squash = kf((0, [100, 100]), (10, [106, 94]), (16, [96, 104]), (40, [100, 100]), (44, [106, 94]),
                (52, [100, 100]), (64, [100, 100]), (72, [106, 94]), (78, [96, 104]), (100, [100, 100]),
                (104, [104, 96]), (120, [100, 100]))
    arms = kf((0, -150), (12, -150), (24, -170), (40, -150), (72, -150), (86, -170), (100, -150), (120, -150))
    arms_r = kmap(arms, lambda v: [-v[0]])
    p = porty(n, eyes='happy', mouth_kind='open', arm_l=arms_r, arm_r=arms, legs=True,
              leg_l=kf((0, 0), (24, 18), (40, 0), (72, 0), (86, 18), (100, 0), (120, 0)),
              leg_r=kf((0, 0), (24, -18), (40, 0), (72, 0), (86, -18), (100, 0), (120, 0)))
    porty_g = group([p], p=hop, s=kmap(squash, lambda v: [v[0] * 0.92, v[1] * 0.92]), a=(0, 50))
    shadow = group([ell((0, 0), (80, 10)), fill(SHADOW, 60)], p=(110, 180),
                   s=kf((0, [100, 100]), (24, [70, 70]), (40, [100, 100]), (72, [100, 100]), (86, [72, 72]),
                        (100, [100, 100]), (120, [100, 100])))
    badge = group([outlined([ell((0, 0), (30, 30))], MINT, 3),
                   group([line((-7, 0), (-2, 5), (7, -5)), stroke(WHITE, 3.6)])],
                  p=(172, 64), s=kf((0, [0, 0]), (18, [0, 0]), (30, [115, 115], 'out'), (38, [100, 100]), (120, [100, 100])),
                  r=kf((0, -30), (30, 0), (120, 0)))
    return comp(220, 220, n, [shadow, porty_g] + confetti(n, (110, 90)) + [badge], "added")


def run():
    n = 60
    step = 15
    leg_a = osc(32, -32, step * 2, n, ease='io')
    leg_b = osc(-32, 32, step * 2, n, ease='io')
    bob_frames = []
    for k in range(0, 9):
        t = k * 7.5
        bob_frames.append((t, [84, 96 if k % 2 == 0 else 89]))
    bob = kf(*bob_frames)
    held = sticker_tile([heart((0, 1), 0.85, outline=False)], size=24, r=12)
    p = porty(n, eyes='open', brow='determined', mouth_kind='open', look=(4, 0), arm_l=osc(-40, 40, step * 2, n),
              arm_r=osc(-120, -70, step * 2, n), held_r=held, legs=True, leg_l=leg_a, leg_r=leg_b, body_r=8,
              p=bob, s=(80, 80))
    lines = []
    for k, (y, l, d) in enumerate([(70, 18, 0), (88, 26, 10), (106, 14, 20)]):
        x0 = 26
        lines.append(group([line((0, 0), (l, 0)), stroke(PEEL, 3.4)],
                           p=kf((0, [x0, y]), (d, [x0, y]), (d + 20, [x0 - 18, y]), (60, [x0 - 18, y])),
                           o=kf((0, 0), (d, 0), (d + 4, 90), (d + 18, 0), (60, 0))))
    shadow = group([ell((0, 0), (60, 8)), fill(OUT, 18)], p=(86, 160),
                   s=osc([100, 100], [80, 80], step, n))
    return comp(170, 170, n, [shadow] + lines + [p], "run")


def plane(n):
    body = outlined([path([(-70, 6), (66, -30), (-20, 22)])], WHITE, 3.2)
    under = outlined([path([(-20, 22), (66, -30), (-6, 40)])], '#D9D0FF', 3.2)
    fold = outlined([path([(-20, 22), (-6, 40), (-30, 20)])], '#B6A4FF', 3)
    return group([under, fold, body])


def fly():
    n = 180
    clouds = []
    for (y, sc, sp, o, x0) in [(70, 1.4, 1.0, 95, 320), (390, 1.8, 0.8, 95, 60), (130, 0.9, 1.4, 70, 120),
                               (330, 1.1, 1.2, 80, 300)]:
        dist = 360 + 120
        x_start = x0
        frames = []
        # constant drift that wraps once per loop for seamless repeat
        pos = kf((0, [x_start, y]), (n, [x_start - dist, y]), ease='lin')
        clouds.append(group([cloud((0, 0), sc, WHITE, o)], p=pos))
        clouds.append(group([cloud((0, 0), sc, WHITE, o)], p=kf((0, [x_start + dist, y]), (n, [x_start, y]), ease='lin')))
    bob = kf((0, [200, 240]), (45, [200, 226]), (90, [200, 240]), (135, [200, 226]), (180, [200, 240]))
    tilt = kf((0, -10), (45, -6), (90, -10), (135, -6), (180, -10))
    rider = porty(n, eyes='open', mouth_kind='open', look=(3, 0), blinks=(70, 150), arm_l=40,
                  arm_r=kf((0, -130), (12, -100), (24, -130), (36, -100), (48, -130), (180, -130)),
                  legs=True, leg_l=-60, leg_r=-60, p=(8, -36), s=(78, 78))
    trail = []
    for k, (c, delay) in enumerate([((-92, 34), 0), ((-118, 54), 20), ((-140, 30), 40)]):
        trail.append(group([group([sticker_tile([heart((0, 1), 0.8, outline=False)], size=26)
                                   if k != 1 else star_sticker((0, 0), 0.9)])],
                           p=c, r=kf((0, -12), (45 + delay, 12), (90, -12), (135, 12), (180, -12))))
    dots = group([path([(-80, 30), (-110, 44), (-140, 30)], [[0, 0], [20, 0], [10, 0]], [[-20, 6], [-20, 0], [0, 0]],
                       closed=False), stroke(PEEL_DARK, 3, 60, cap=2), ], p=(0, 0))
    speed = []
    for k, (y, d) in enumerate([(-20, 0), (0, 22), (18, 44)]):
        speed.append(group([line((0, 0), (26, 0)), stroke(WHITE, 4)],
                           p=kf((0, [120, y]), (d, [120, y]), (d + 22, [96, y]), (180, [96, y])),
                           o=kf((0, 0), (d, 0), (d + 4, 100), (d + 22, 0), (180, 0))))
    craft = group(trail + [plane(n), rider] + speed, p=bob, r=tilt, s=(148, 148))
    return comp(360, 460, n, clouds + [craft], "fly")


def shield_shape():
    return cubic((0, -52), [((20, -40), (34, -40), (46, -40)), ((48, 0), (36, 34), (0, 56)),
                            ((-36, 34), (-48, 0), (-46, -40)), ((-34, -40), (-20, -40), (0, -52))])


def guard():
    n = 150
    shield = group([
        group([shield_shape(), fill(OUT, 25)], p=(5, 6)),
        outlined([shield_shape()], WHITE, 3.6),
        group([shield_shape(), fill(PEEL_DARK)], s=(78, 78), p=(0, 2)),
        outlined([rect((0, 8), (30, 24), 5)], YELLOW, 3),
        group([path([(-9, -4), (-9, -10), (9, -10), (9, -4)], [[0, 0], [0, 7], [-5, 0], [0, 0]],
                    [[0, -7], [5, 0], [0, 7], [0, 0]], closed=False), stroke(OUT, 3.6)]),
        group([path([(-9, -4), (-9, -12), (9, -12), (9, -4)], [[0, 0], [0, 6], [-6, 0], [0, 0]],
                    [[0, -6], [6, 0], [0, 6], [0, 0]], closed=False), stroke(WHITE, 0.1)]),
        group([ell((0, 6), (6, 6)), fill(OUT)]), group([line((0, 8), (0, 14)), stroke(OUT, 3)]),
    ], p=(0, 0))
    hero = porty(n, eyes='open', brow='determined', mouth_kind='smile', blinks=(50, 120), arm_l=30, arm_r=-62,
                 arms_front=(False, True), legs=True, body_r=-4, p=(-26, 0), s=(100, 100))
    sway = kf((0, [180, 250]), (75, [180, 244]), (150, [180, 250]))
    shield_g = group([shield], p=(40, 22), s=(80, 80), r=kf((0, -3), (75, 3), (150, -3)))
    figure = group([hero, shield_g], p=sway, s=(150, 150))
    orbit = []
    items = [lambda: heart((0, 0), 1.3), lambda: star_sticker((0, 0), 1.2),
             lambda: sticker_tile([group([ell((-4, -2), (4, 5)), fill(OUT)]), group([ell((4, -2), (4, 5)), fill(OUT)]),
                                   group([path([(-6, 4), (6, 4)], [[0, 0], [0, 5]], [[0, 5], [0, 0]], closed=False),
                                          stroke(OUT, 2.4)])], size=30)]
    for k, (c, d) in enumerate([((70, 96), 0), ((292, 120), 25), ((290, 380), 50), ((66, 360), 75)]):
        mk = items[k % 3]()
        orbit.append(group([mk], p=kf((0, list(c)), (75, [c[0], c[1] - 10]), (150, list(c))),
                           r=kf((0, -10), (75, 10), (150, -10))))
    spark = [sparkle(c, 9, WHITE, kf((0, [0, 0]), (d, [0, 0]), (d + 10, [100, 100]), (d + 22, [0, 0]), (150, [0, 0])))
             for c, d in [((110, 150), 10), ((260, 200), 50), ((120, 330), 90), ((250, 310), 120)]]
    ground = group([ell((180, 412), (190, 22)), fill(OUT, 22)])
    return comp(360, 460, n, [ground] + orbit + [figure] + spark, "guard")


def sent():
    n = 240
    idle = 78
    bubble_in = lambda t0: dict(
        s=kf((0, [0, 0]), (t0, [0, 0]), (t0 + 10, [104, 104], 'out'), (t0 + 15, [100, 100]), (n, [100, 100])),
        o=kf((0, 0), (t0, 0), (t0 + 4, 100), (n, 100)))
    def bubble(x, y, w, h, col, t0, tail_left):
        b = rpoly([(-w / 2, -h / 2, 14), (w / 2, -h / 2, 14), (w / 2, h / 2, 14 if tail_left else 3),
                   (-w / 2, h / 2, 3 if tail_left else 14)])
        lines = [group([line((-w / 2 + 14, -4), (w / 2 - 24, -4)), stroke(OUT, 4, 25)]),
                 group([line((-w / 2 + 14, 7), (w / 2 - 44, 7)), stroke(OUT, 4, 25)])]
        return group([group([b, fill(col)])] + lines, p=(x, y), **bubble_in(t0))
    msgs = [bubble(130, 70, 170, 44, WHITE, 2, True), bubble(222, 128, 150, 44, '#E9E3FF', 14, False)]
    pop = kf((0, [0, 0]), (36, [0, 0]), (52, [118, 118], 'out'), (60, [94, 94]), (68, [103, 103]), (idle, [100, 100]),
             (n, [100, 100]))
    wave = kf((0, -150), (idle, -150), (idle + 12, -110), (idle + 24, -150), (idle + 36, -110), (idle + 48, -150),
              (160, -150), (172, -110), (184, -150), (196, -110), (208, -150), (n, -150))
    figure = porty(n, eyes='open', mouth_kind='open', blinks=(120, 220), arm_l=-25, arm_r=wave,
                   arms_front=(True, False), legs=True, body_r=kf((0, 0), (idle, 0), (160, 4), (n, 0)))
    stk = group([group([rpoly([(-60, -62, 26), (60, -62, 26), (60, 62, 26), (-60, 62, 26)]), fill('#FFFFFF', 14)]),
                 group([figure], s=(108, 108), p=(0, -4))],
                p=(214, 262), s=kmap(pop, lambda v: [v[0] * 1.2, v[1] * 1.2]))
    ticks = group([group([line((-12, 0), (-7, 5), (2, -5)), stroke(MINT, 3.4)]),
                   group([line((-4, 0), (1, 5), (10, -5)), stroke(MINT, 3.4)])],
                  p=(282, 352), o=kf((0, 0), (66, 0), (72, 100), (n, 100)))
    hearts = []
    for k, (x, t0) in enumerate([(296, 86), (150, 150), (300, 200)]):
        hearts.append(group([heart((0, 0), 1.2)],
                            p=kf((0, [x, 300]), (t0, [x, 300]), (t0 + 34, [x - 8, 220], 'out'), (n, [x - 8, 220])),
                            s=kf((0, [0, 0]), (t0, [0, 0]), (t0 + 8, [110, 110]), (t0 + 30, [90, 90]), (t0 + 34, [0, 0]),
                                 (n, [0, 0]))))
    input_bar = group([group([rpoly([(-140, -20, 20), (140, -20, 20), (140, 20, 20), (-140, 20, 20)]), fill(WHITE, 92)]),
                       group([line((-110, 0), (-30, 0)), stroke(OUT, 4, 20)]),
                       outlined([ell((116, 0), (28, 28))], MINT, 0.1),
                       group([path([(-6, -5), (7, 0), (-6, 5), (-3, 0)]), fill(WHITE)], p=(117, 0))], p=(180, 418))
    return comp(360, 460, n, msgs + [stk, ticks] + hearts + [input_bar], "sent")


for fn, f in [("mascot_hello", hello), ("mascot_lean", lean), ("mascot_empty", empty), ("mascot_offline", offline),
              ("mascot_added", added), ("mascot_run", run), ("mascot_fly", fly), ("mascot_guard", guard),
              ("mascot_sent", sent)]:
    save(f(), os.path.join(OUTDIR, fn + ".json"))
print("ok")
