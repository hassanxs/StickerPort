/**
 * The frames of a moving text sticker: one loop of 24 frames, 50 ms each. Port of the app's
 * ui/editor/StickerAnimator.kt, with the same motions, timings and constants.
 */
import { frameOf, hasUrduLetters, RAINBOW, type Box, type Motion, type StickerLook } from "./look";
import { canvas, renderText, SIZE, type Canvas, type Rect } from "./render";

export const FRAME_COUNT = 24;
export const FRAME_MS = 50;
const ROOM = 0.84; // the words shrink a little so they stay inside while they move
const SHOWING_START: Partial<Record<Motion, number>> = { TYPING: 0.75, SLIDE: 0.5, DROP: 0.6, POP: 0.6 };

const ctx2d = (c: Canvas) => c.getContext("2d", { willReadFrequently: true })!;

type Scene = { box: Box; rightToLeft: boolean; lines: Rect[] };

/** Every frame of look's motion, each finished by finish (the frame and decorations go on there). */
export function frames(look: StickerLook, finish: (c: Canvas) => Canvas = (c) => c): Canvas[] {
  const still: StickerLook = { ...look, motion: "NONE" };
  const bases =
    look.motion === "COLOURS"
      ? RAINBOW.map((color) => renderText({ ...still, textColor: color }))
      : [renderText(still)];
  const lines = look.motion === "TYPING" ? textLines(bases[0]) : [];
  const scene: Scene = { box: frameOf(look.frame).box, rightToLeft: hasUrduLetters(look.caption), lines };
  return Array.from({ length: FRAME_COUNT }, (_, i) => {
    // motions that come in from nothing start the loop with the words showing, for the first frame
    const t = (i / FRAME_COUNT + (SHOWING_START[look.motion] ?? 0)) % 1;
    const base = bases[Math.floor(t * bases.length) % bases.length];
    return finish(frame(base, look.motion, t, scene));
  });
}

/** Android's Matrix with post* operations: each one is applied after those before it. */
class Post {
  m = new DOMMatrix();
  private then(x: DOMMatrix) {
    this.m = x.multiply(this.m);
  }
  scale(sx: number, sy: number, px: number, py: number) {
    this.then(new DOMMatrix().translate(px, py).scale(sx, sy).translate(-px, -py));
  }
  rotate(deg: number, px: number, py: number) {
    this.then(new DOMMatrix().translate(px, py).rotate(deg).translate(-px, -py));
  }
  translate(dx: number, dy: number) {
    this.then(new DOMMatrix().translate(dx, dy));
  }
}

const cx = (b: Box) => (b.left + b.right) / 2;
const cy = (b: Box) => (b.top + b.bottom) / 2;
const { sin, cos, abs, PI } = Math;

const BOUNCE_PX = 44;
const WIGGLE_DEGREES = 9;
const SWING_DEGREES = 12;
const SHAKE_DEGREES = 3;
const SHAKE_PX = 12;
const SHAKES = 6;
const JELLY = 0.1;
const BEAT = 0.14;
const THINNEST = 0.04;
const ENTER_PART = 0.4;
const SLIDE_IN = 0.3;
const SLIDE_OUT = 0.85;
const BACK = 1.70158;

/** Grows past full size and settles back, like something popping in. */
export const easeOutBack = (x: number) => 1 + (BACK + 1) * (x - 1) ** 3 + BACK * (x - 1) ** 2;

/** Falls and bounces to a stop (the standard bounce curve). */
export function bounceOut(x: number): number {
  const n = 7.5625;
  const d = 2.75;
  if (x < 1 / d) return n * x * x;
  if (x < 2 / d) return n * (x - 1.5 / d) ** 2 + 0.75;
  if (x < 2.5 / d) return n * (x - 2.25 / d) ** 2 + 0.9375;
  return n * (x - 2.625 / d) ** 2 + 0.984375;
}

/** In from the right, a rest, then out to the left. */
export function slideX(t: number): number {
  if (t < SLIDE_IN) return SIZE * (1 - easeOutBack(t / SLIDE_IN));
  if (t < SLIDE_OUT) return 0;
  return -SIZE * ((t - SLIDE_OUT) / (1 - SLIDE_OUT)) ** 2;
}

/** Two quick beats, then a rest. */
export function beat(t: number): number {
  if (t < 0.15) return sin((PI * t) / 0.15);
  if (t >= 0.25 && t <= 0.4) return sin((PI * (t - 0.25)) / 0.15);
  return 0;
}

const MOVES: Partial<Record<Motion, (m: Post, t: number, b: Box) => void>> = {
  BOUNCE: (m, t, b) => {
    m.scale(ROOM, ROOM, cx(b), cy(b));
    m.translate(0, BOUNCE_PX * (1 - 2 * abs(sin(2 * PI * t))) * 0.5);
  },
  WIGGLE: (m, t, b) => {
    m.scale(ROOM, ROOM, cx(b), cy(b));
    m.rotate(WIGGLE_DEGREES * sin(2 * PI * t), cx(b), cy(b));
  },
  POP: (m, t, b) => {
    const s = t < ENTER_PART ? easeOutBack(t / ENTER_PART) : 1;
    m.scale(ROOM * s, ROOM * s, cx(b), cy(b));
  },
  SLIDE: (m, t, b) => {
    m.scale(ROOM, ROOM, cx(b), cy(b));
    m.translate(slideX(t), 0);
  },
  DROP: (m, t, b) => {
    m.scale(ROOM, ROOM, cx(b), cy(b));
    m.translate(0, t < ENTER_PART ? -SIZE * (1 - bounceOut(t / ENTER_PART)) : 0);
  },
  HEARTBEAT: (m, t, b) => {
    const s = ROOM * (1 + BEAT * beat(t));
    m.scale(s, s, cx(b), cy(b));
  },
  SWING: (m, t, b) => {
    m.scale(ROOM, ROOM, cx(b), cy(b));
    m.rotate(SWING_DEGREES * sin(2 * PI * t), cx(b), b.top);
  },
  JELLY: (m, t, b) => {
    const squash = JELLY * sin(4 * PI * t);
    m.scale(ROOM * (1 + squash), ROOM * (1 - squash), cx(b), b.bottom);
  },
  SHAKE: (m, t, b) => {
    m.scale(ROOM, ROOM, cx(b), cy(b));
    m.rotate(SHAKE_DEGREES * sin(2 * PI * SHAKES * t + 1), cx(b), cy(b));
    m.translate(SHAKE_PX * sin(2 * PI * SHAKES * t), 0);
  },
  FLIP: (m, t, b) => {
    const turn = Math.max(abs(cos(2 * PI * t)), THINNEST);
    m.scale(ROOM * turn, ROOM, cx(b), cy(b));
  },
  NEON: (m, _t, b) => m.scale(ROOM, ROOM, cx(b), cy(b)),
  COLOURS: () => {},
};

/** A neon sign: lit, with a flicker now and then. */
const NEON_DIM_FRAMES = new Set([3, 5, 14]);
const neonAlpha = (t: number) => (NEON_DIM_FRAMES.has(Math.floor(t * FRAME_COUNT)) ? 70 / 255 : 1);

function frame(base: Canvas, motion: Motion, t: number, scene: Scene): Canvas {
  const out = canvas();
  const c = ctx2d(out);
  c.imageSmoothingQuality = "high";
  if (motion === "TYPING") typing(c, base, t, scene);
  else if (motion === "WAVE") wave(c, base, t, scene.box);
  else {
    c.globalAlpha = motion === "NEON" ? neonAlpha(t) : 1;
    const m = new Post();
    MOVES[motion]?.(m, t, scene.box);
    c.setTransform(m.m);
    c.drawImage(base, 0, 0);
  }
  return out;
}

/** The words appear a line at a time, letter by letter, from the side they are read from. */
function typing(c: CanvasRenderingContext2D, base: Canvas, t: number, scene: Scene) {
  const WRITING_PART = 0.7;
  const total = scene.lines.reduce((s, l) => s + (l.right - l.left), 0);
  let left = total * Math.min(t / WRITING_PART, 1);
  for (const line of scene.lines) {
    if (left <= 0) break;
    const w = line.right - line.left;
    const shown = Math.min(left, w);
    left -= shown;
    c.save();
    c.beginPath();
    if (scene.rightToLeft) c.rect(line.right - shown, line.top, shown, line.bottom - line.top);
    else c.rect(line.left, line.top, shown, line.bottom - line.top);
    c.clip();
    c.drawImage(base, 0, 0);
    c.restore();
  }
}

/** A ripple runs through the words, a thin slice at a time. */
function wave(c: CanvasRenderingContext2D, base: Canvas, t: number, b: Box) {
  const SLICE_PX = 2;
  const HEIGHT_PX = 16;
  const WAVES = 1.5;
  // slices move by whole pixels, so their edges meet without seams; smoothing comes after
  const waved = canvas();
  const s = ctx2d(waved);
  for (let x = 0; x < SIZE; x += SLICE_PX) {
    const dy = Math.round(HEIGHT_PX * sin(2 * PI * ((WAVES * x) / SIZE - t)));
    s.drawImage(base, x, 0, SLICE_PX, SIZE, x, dy, SLICE_PX, SIZE);
  }
  const m = new Post();
  m.scale(ROOM, ROOM, cx(b), cy(b));
  c.setTransform(m.m);
  c.drawImage(waved, 0, 0);
}

/** The lines of words in a picture: bands of rows with something drawn, and how wide each is. */
export function textLines(picture: Canvas): Rect[] {
  const GAP_ROWS = 6;
  const SEEN_ALPHA = 24;
  const w = picture.width;
  const h = picture.height;
  const data = ctx2d(picture).getImageData(0, 0, w, h).data;
  const lines: Rect[] = [];
  let current: Rect | null = null;
  let empty = 0;
  for (let y = 0; y < h; y++) {
    let first = -1;
    let last = -1;
    for (let x = 0; x < w; x++) {
      if (data[(y * w + x) * 4 + 3] > SEEN_ALPHA) {
        if (first < 0) first = x;
        last = x;
      }
    }
    if (first < 0) {
      empty++;
      if (empty > GAP_ROWS) current = null;
      continue;
    }
    empty = 0;
    if (!current) {
      current = { left: first, top: y, right: last + 1, bottom: y + 1 };
      lines.push(current);
    } else {
      current.left = Math.min(current.left, first);
      current.right = Math.max(current.right, last + 1);
      current.bottom = y + 1;
    }
  }
  return lines;
}
