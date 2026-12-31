/**
 * Edited picture stickers: masked, cropped, trimmed, with outline, captions, a frame and
 * decorations (pen lines, emojis, bubbles). Port of StickerRenderer.renderEdited, applyMask,
 * StickerComposer.composePicture, DecorationPainter and BubblePainter from the app.
 */
import { cssFont } from "./fonts";
import { hasUrduLetters, type StickerLook } from "./look";
import {
  canvas,
  drawEmoji,
  framed,
  render,
  trimTransparent,
  visibleBounds,
  wrap,
  type Canvas,
} from "./render";

export type Crop = { left: number; top: number; right: number; bottom: number };
export type BubbleStyle = "SPEECH" | "THOUGHT" | "SHOUT";
export type Point = { x: number; y: number };

/** Something drawn or placed on top of a sticker, in the sticker's own 512 px space. */
export type Decoration =
  | { kind: "stroke"; points: Point[]; color: string; width: number }
  | { kind: "emoji"; text: string; x: number; y: number; size: number; angle: number }
  | { kind: "bubble"; text: string; style: BubbleStyle; x: number; y: number; size: number; angle: number };

export type Placeable = Exclude<Decoration, { kind: "stroke" }>;

const ctx2d = (c: Canvas) => c.getContext("2d", { willReadFrequently: true })!;

/** source made see-through wherever mask (same size, alpha) is not. */
export function applyMask(source: Canvas, mask: Canvas): Canvas {
  const out = canvas(source.width, source.height);
  const c = ctx2d(out);
  c.drawImage(source, 0, 0);
  c.globalCompositeOperation = "destination-in";
  c.drawImage(mask, 0, 0, out.width, out.height);
  return out;
}

export function cropOf(source: Canvas, r: Crop): Canvas {
  const left = Math.max(0, Math.round(r.left));
  const top = Math.max(0, Math.round(r.top));
  const w = Math.max(1, Math.min(source.width, Math.round(r.right)) - left);
  const h = Math.max(1, Math.min(source.height, Math.round(r.bottom)) - top);
  const out = canvas(w, h);
  ctx2d(out).drawImage(source, left, top, w, h, 0, 0, w, h);
  return out;
}

/** An edited picture as a finished sticker; null when everything was erased. */
export function renderEdited(source: Canvas, crop: Crop, mask: Canvas | null, look: StickerLook): Canvas | null {
  const base = mask ? applyMask(source, mask) : source;
  const cropped = cropOf(base, crop);
  let picture = cropped;
  if (mask) {
    if (!visibleBounds(cropped)) return null;
    picture = trimTransparent(cropped);
  }
  return render(picture, look);
}

/** The finished still sticker: edited picture in its frame, decorations on top. */
export function composePicture(
  source: Canvas, crop: Crop, mask: Canvas | null, look: StickerLook, decorations: Decoration[],
): { base: Canvas; preview: Canvas } | null {
  const plain = renderEdited(source, crop, mask, look);
  if (!plain) return null;
  const base = framed(plain, look);
  return { base, preview: applyDecorations(base, decorations) };
}

export function applyDecorations(sticker: Canvas, items: Decoration[]): Canvas {
  if (!items.length) return sticker;
  const out = canvas(sticker.width, sticker.height);
  const c = ctx2d(out);
  c.drawImage(sticker, 0, 0);
  drawDecorations(c, items);
  return out;
}

export function drawDecorations(c: CanvasRenderingContext2D, items: Decoration[]) {
  for (const item of items) {
    if (item.kind === "stroke") drawStroke(c, item);
    else if (item.kind === "emoji") drawEmoji(c, item.text, item.x, item.y, item.size, item.angle);
    else drawBubble(c, item);
  }
}

function drawStroke(c: CanvasRenderingContext2D, s: Extract<Decoration, { kind: "stroke" }>) {
  const first = s.points[0];
  if (!first) return;
  c.save();
  c.fillStyle = s.color;
  c.strokeStyle = s.color;
  c.lineWidth = s.width;
  c.lineCap = "round";
  c.lineJoin = "round";
  c.beginPath();
  if (s.points.length === 1) {
    c.arc(first.x, first.y, s.width / 2, 0, Math.PI * 2);
    c.fill();
  } else {
    c.moveTo(first.x, first.y);
    for (const p of s.points.slice(1)) c.lineTo(p.x, p.y);
    c.stroke();
  }
  c.restore();
}

// --- bubbles (BubblePainter) ----------------------------------------------------------------

const PAD_RATIO = 0.14;
const TEXT_RATIO = 0.16;
const MIN_TEXT_PX = 14;
const EDGE_PX = 5;
const CORNER_RATIO = 0.3;
const TAIL_RATIO = 0.22;
const SPIKES = 14;
const SPIKE_DEPTH = 0.16;
const LINE_GAP = 1.1;
const TAIL_POSITION = 0.28;
const TAIL_WIDTH = 0.55;
const URDU_SCALE = 1.5;

/** The bubble's body box around (0, 0), and its lines, for drawing and hit tests. */
export function bubbleLayout(c: CanvasRenderingContext2D, b: Extract<Decoration, { kind: "bubble" }>) {
  // Urdu words get the Naskh font, a little larger: Nastaliq's tall shapes would spill out.
  const urdu = hasUrduLetters(b.text);
  const px = Math.max(b.size * TEXT_RATIO * (urdu ? URDU_SCALE : 1), MIN_TEXT_PX);
  c.font = cssFont(urdu ? "NASKH" : "BOLD", px);
  c.textAlign = "center";
  c.textBaseline = "alphabetic";
  const lines = wrap(b.text.trim() || " ", (s) => c.measureText(s).width, b.size * (1 - 2 * PAD_RATIO));
  const m = c.measureText("Hg");
  const ascent = m.fontBoundingBoxAscent ?? px * 0.93;
  const descent = m.fontBoundingBoxDescent ?? px * 0.24;
  const lineHeight = (ascent + descent) * LINE_GAP;
  const bodyHeight = lines.length * lineHeight + 2 * b.size * PAD_RATIO;
  return { lines, lineHeight, ascent, w: b.size, h: bodyHeight };
}

function drawBubble(c: CanvasRenderingContext2D, b: Extract<Decoration, { kind: "bubble" }>) {
  c.save();
  const { lines, lineHeight, ascent, w, h } = bubbleLayout(c, b);
  const left = -w / 2;
  const top = -h / 2;
  c.translate(b.x, b.y);
  c.rotate((b.angle * Math.PI) / 180);
  c.fillStyle = "#ffffff";
  c.strokeStyle = "#000000";
  c.lineWidth = EDGE_PX;
  c.lineJoin = "round";
  const path = new Path2D();
  if (b.style === "SPEECH") {
    const corner = Math.min(h, w) * CORNER_RATIO;
    const tail = b.size * TAIL_RATIO;
    const baseX = left + w * TAIL_POSITION;
    // the body with its tail as one outline, so the edge runs round both
    const r = corner;
    const right = left + w;
    const bottom = top + h;
    path.moveTo(left + r, top);
    path.lineTo(right - r, top);
    path.arcTo(right, top, right, top + r, r);
    path.lineTo(right, bottom - r);
    path.arcTo(right, bottom, right - r, bottom, r);
    path.lineTo(baseX + tail * TAIL_WIDTH, bottom);
    path.lineTo(baseX - tail * TAIL_WIDTH, bottom + tail);
    path.lineTo(baseX - tail * TAIL_WIDTH, bottom);
    path.lineTo(left + r, bottom);
    path.arcTo(left, bottom, left, bottom - r, r);
    path.lineTo(left, top + r);
    path.arcTo(left, top, left + r, top, r);
    path.closePath();
  } else if (b.style === "THOUGHT") {
    const grow = b.size * 0.06;
    path.ellipse(0, 0, w / 2 + grow, h / 2 + grow, 0, 0, Math.PI * 2);
  } else {
    const rx = (w / 2) * 1.12;
    const ry = (h / 2) * 1.25;
    for (let i = 0; i < SPIKES * 2; i++) {
      const a = (2 * Math.PI * i) / (SPIKES * 2);
      const depth = i % 2 === 0 ? 1 : 1 - SPIKE_DEPTH * 2;
      const x = rx * depth * Math.cos(a);
      const y = ry * depth * Math.sin(a);
      if (i === 0) path.moveTo(x, y);
      else path.lineTo(x, y);
    }
    path.closePath();
  }
  c.fill(path);
  c.stroke(path);
  if (b.style === "THOUGHT") {
    const x = left + w * 0.2;
    for (const [cx, cy, r] of [
      [x, top + h + b.size * 0.1, b.size * 0.06],
      [x - b.size * 0.09, top + h + b.size * 0.2, b.size * 0.035],
    ]) {
      c.beginPath();
      c.arc(cx, cy, r, 0, Math.PI * 2);
      c.fill();
      c.stroke();
    }
  }
  c.fillStyle = "#000000";
  const urdu = hasUrduLetters(b.text);
  c.font = cssFont(urdu ? "NASKH" : "BOLD", Math.max(b.size * TEXT_RATIO * (urdu ? URDU_SCALE : 1), MIN_TEXT_PX));
  let y = (-lines.length * lineHeight) / 2 + ascent;
  for (const line of lines) {
    c.fillText(line, 0, y);
    y += lineHeight;
  }
  c.restore();
}
