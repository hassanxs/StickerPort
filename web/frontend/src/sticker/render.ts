/**
 * Draws stickers on <canvas>. Port of the app's ui/editor/StickerRenderer.kt (picture, die-cut
 * outline, words that fill the square, Urdu sized by its ink) and FramePainter (StickerFrame.kt).
 * Same constants, same steps, so the same look gives the same sticker.
 */
import { cssFont } from "./fonts";
import { edgeFor, fontOf, frameOf, type Box, type StickerLook } from "./look";

export const SIZE = 512;
const OUTLINE_PX = 12;
const OUTLINE_STEPS = 24;
const MARGIN_PX = 8;
const CAPTION_MAX_PX = 76;
const CAPTION_MIN_PX = 28;
const EDGE_RATIO = 0.16;
const ALPHA_VISIBLE = 16;

export type Canvas = HTMLCanvasElement;
type Ctx = CanvasRenderingContext2D;

/**
 * A canvas to draw on. In the background worker there is no page, so it is an OffscreenCanvas:
 * it draws exactly like a page canvas for everything here (only making a PNG differs; see
 * toPng), so it goes by the same type.
 */
export function canvas(w = SIZE, h = SIZE): Canvas {
  if (typeof document === "undefined") return new OffscreenCanvas(w, h) as unknown as Canvas;
  const c = document.createElement("canvas");
  c.width = w;
  c.height = h;
  return c;
}

/** The canvas as WebP at quality (lossy; the alpha stays exact), or null if the browser can't. */
export async function toWebp(c: Canvas, quality: number): Promise<Blob | null> {
  const off = c as unknown as OffscreenCanvas;
  const blob =
    typeof document === "undefined"
      ? await off.convertToBlob({ type: "image/webp", quality })
      : await new Promise<Blob | null>((resolve) => c.toBlob(resolve, "image/webp", quality));
  // browsers that can't make WebP hand back a PNG instead
  return blob && blob.type === "image/webp" ? blob : null;
}

/** The canvas as a PNG, on the page or in the worker. */
export function toPng(c: Canvas): Promise<Blob> {
  const off = c as unknown as OffscreenCanvas;
  if (typeof off.convertToBlob === "function" && typeof document === "undefined") {
    return off.convertToBlob({ type: "image/png" });
  }
  return new Promise((resolve, reject) =>
    c.toBlob((b) => (b ? resolve(b) : reject(new Error("The sticker couldn't be drawn."))), "image/png"),
  );
}

const ctx2d = (c: Canvas): Ctx => c.getContext("2d", { willReadFrequently: true })!;

export type Rect = { left: number; top: number; right: number; bottom: number };
const width = (r: Rect) => r.right - r.left;
const height = (r: Rect) => r.bottom - r.top;

/** The box around every pixel that can be seen; null when none can. */
export function visibleBounds(picture: Canvas): Rect | null {
  const w = picture.width;
  const h = picture.height;
  const data = ctx2d(picture).getImageData(0, 0, w, h).data;
  let left = w;
  let top = h;
  let right = -1;
  let bottom = -1;
  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      if (data[(y * w + x) * 4 + 3] <= ALPHA_VISIBLE) continue;
      if (x < left) left = x;
      if (x > right) right = x;
      if (y < top) top = y;
      bottom = y;
    }
  }
  return right < 0 ? null : { left, top, right: right + 1, bottom: bottom + 1 };
}

/** picture without its see-through edges, so what is drawn fills the sticker. */
export function trimTransparent(picture: Canvas): Canvas {
  const b = visibleBounds(picture);
  if (!b) return picture;
  const out = canvas(width(b), height(b));
  ctx2d(out).drawImage(picture, b.left, b.top, width(b), height(b), 0, 0, width(b), height(b));
  return out;
}

/** The finished 512 x 512 sticker of a picture, with outline and captions. */
export function render(picture: Canvas, look: StickerLook): Canvas {
  const out = canvas();
  const c = ctx2d(out);
  const pad = MARGIN_PX + (look.outline ? OUTLINE_PX : 0);
  const room = SIZE - 2 * pad;
  const scale = Math.min(room / picture.width, room / picture.height);
  const w = picture.width * scale;
  const h = picture.height * scale;
  const dest = { x: (SIZE - w) / 2, y: (SIZE - h) / 2, w, h };
  c.imageSmoothingQuality = "high";
  if (look.outline) drawOutline(c, picture, dest, look.outlineColor);
  c.drawImage(picture, dest.x, dest.y, dest.w, dest.h);
  if (look.caption.trim()) drawCaption(c, look, look.caption, look.captionOnTop);
  if (look.topCaption.trim()) drawCaption(c, look, look.topCaption, true);
  return out;
}

/** A sticker of words alone, as big as they fit. */
export function renderText(look: StickerLook): Canvas {
  const b = frameOf(look.frame).box;
  const art = drawText(look.caption.trim(), look, SIZE, width(b) / height(b));
  const full = render(trimTransparent(art), { ...look, caption: "", topCaption: "" });
  return look.frame === "NONE" ? full : fitInto(full, b);
}

/** A border that follows the picture's shape: its silhouette stamped in a ring around it. */
function drawOutline(c: Ctx, picture: Canvas, d: { x: number; y: number; w: number; h: number }, color: string) {
  const mask = canvas(picture.width, picture.height);
  const m = ctx2d(mask);
  m.drawImage(picture, 0, 0);
  m.globalCompositeOperation = "source-in";
  m.fillStyle = color;
  m.fillRect(0, 0, mask.width, mask.height);
  for (let i = 0; i < OUTLINE_STEPS; i++) {
    const a = (2 * Math.PI * i) / OUTLINE_STEPS;
    c.drawImage(mask, d.x + OUTLINE_PX * Math.cos(a), d.y + OUTLINE_PX * Math.sin(a), d.w, d.h);
  }
  c.drawImage(mask, d.x, d.y, d.w, d.h);
}

function fillStyle(c: Ctx, look: StickerLook, size: number) {
  c.font = cssFont(look.font, size);
  c.fillStyle = look.textColor;
  c.textAlign = "center";
  c.textBaseline = "alphabetic";
}

function edgeStyle(c: Ctx, look: StickerLook, size: number) {
  c.strokeStyle = edgeFor(look.textColor);
  c.lineWidth = size * EDGE_RATIO;
  c.lineJoin = "round";
}

/** Android's fontMetrics ascent (negative) and descent for the current font. */
function metrics(c: Ctx) {
  const m = c.measureText("Hg");
  const ascent = m.fontBoundingBoxAscent ?? m.actualBoundingBoxAscent;
  const descent = m.fontBoundingBoxDescent ?? m.actualBoundingBoxDescent;
  return { ascent: -ascent, descent };
}

/** One line of words with an edge, shrunk until it fits the width. */
function drawCaption(c: Ctx, look: StickerLook, caption: string, onTop: boolean) {
  const text = caption.trim();
  let size = CAPTION_MAX_PX;
  fillStyle(c, look, size);
  const maxWidth = SIZE - 2 * (MARGIN_PX + OUTLINE_PX);
  while (size > CAPTION_MIN_PX && c.measureText(text).width > maxWidth) {
    size -= 2;
    fillStyle(c, look, size);
  }
  let shown = text;
  if (c.measureText(text).width > maxWidth) {
    const room = maxWidth - c.measureText("…").width;
    const chars = [...text];
    while (chars.length && c.measureText(chars.join("")).width > room) chars.pop();
    shown = chars.join("") + "…";
  }
  edgeStyle(c, look, size);
  const m = metrics(c);
  const y = onTop
    ? MARGIN_PX + c.lineWidth - m.ascent
    : SIZE - MARGIN_PX - c.lineWidth - m.descent;
  c.strokeText(shown, SIZE / 2, y);
  c.fillText(shown, SIZE / 2, y);
}

// --- words that fill a square (StickerRenderer.TextLayout) ---------------------------------

export const MAX_LINES = 5;
const MAX_PX = 220;
const MIN_PX = 36;
const STEP_PX = 4;
const LINE_GAP = 0.08;

/** Words on as few lines as fit width; a word too long for a line keeps a line of its own. */
export function wrap(text: string, measure: (s: string) => number, maxWidth: number): string[] {
  const lines: string[] = [];
  for (const paragraph of text.split(/\r?\n/)) {
    let line = "";
    for (const word of paragraph.split(" ").filter(Boolean)) {
      const joined = line ? `${line} ${word}` : word;
      if (line && measure(joined) > maxWidth) {
        lines.push(line);
        line = word;
      } else {
        line = joined;
      }
    }
    if (line) lines.push(line);
  }
  return lines;
}

/** The letters' bounds as drawn from x = 0 (Android's getTextBounds). */
function inkOf(c: Ctx, line: string): Rect {
  const align = c.textAlign;
  c.textAlign = "left";
  const m = c.measureText(line);
  c.textAlign = align;
  return {
    left: -m.actualBoundingBoxLeft,
    right: m.actualBoundingBoxRight,
    top: -m.actualBoundingBoxAscent,
    bottom: m.actualBoundingBoxDescent,
  };
}

function blockHeight(c: Ctx, lineCount: number) {
  const m = metrics(c);
  return (m.descent - m.ascent) * (lineCount + (lineCount - 1) * LINE_GAP);
}

function inkHeight(c: Ctx, lines: string[], size: number) {
  if (!lines.length) return 0;
  const edge = size * EDGE_RATIO;
  return (
    lines.reduce((sum, l) => sum + height(inkOf(c, l)), 0) +
    lines.length * edge +
    (lines.length - 1) * size * LINE_GAP
  );
}

/** text as big as fits a square of size, laid out for a space wide times as wide as it is tall. */
export function drawText(text: string, look: StickerLook, size: number, wide = 1): Canvas {
  const out = canvas(size, size);
  if (!text) return out;
  const c = ctx2d(out);
  const room = size - 2 * (MARGIN_PX + OUTLINE_PX);
  const roomHigh = room / Math.max(wide, 1);
  const byInk = fontOf(look.font).isUrdu;
  let px = MAX_PX;
  let lines: string[] = [];
  while (px >= MIN_PX) {
    fillStyle(c, look, px);
    lines = wrap(text, (s) => c.measureText(s).width, room);
    const h = byInk ? inkHeight(c, lines, px) : blockHeight(c, lines.length);
    const edge = byInk ? px * EDGE_RATIO : 0;
    const fits =
      lines.length <= MAX_LINES &&
      h <= roomHigh &&
      lines.every((l) => (byInk ? width(inkOf(c, l)) + edge : c.measureText(l).width) <= room);
    if (fits) break;
    px -= STEP_PX;
  }
  // As in the app, when nothing fits the words are drawn one step under the smallest size.
  fillStyle(c, look, px);
  edgeStyle(c, look, px);
  lines = lines.slice(0, MAX_LINES);
  if (byInk) return drawByInk(out, c, lines, px);
  const m = metrics(c);
  const lineHeight = (m.descent - m.ascent) * (1 + LINE_GAP);
  let y = (size - blockHeight(c, lines.length)) / 2 - m.ascent;
  for (const line of lines) {
    c.strokeText(line, size / 2, y);
    c.fillText(line, size / 2, y);
    y += lineHeight;
  }
  return out;
}

/**
 * Urdu fonts keep a lot of empty room above and below their letters for Nastaliq's stacked shapes,
 * so their lines are sized and spaced by the letters actually drawn.
 */
function drawByInk(out: Canvas, c: Ctx, lines: string[], px: number): Canvas {
  const edge = c.lineWidth;
  let top = (out.height - inkHeight(c, lines, px)) / 2 + edge / 2;
  c.textAlign = "left"; // centred on the letters, not their advance: Nastaliq strokes reach past it
  for (const line of lines) {
    const ink = inkOf(c, line);
    const baseline = top - ink.top;
    const x = out.width / 2 - (ink.left + ink.right) / 2;
    c.strokeText(line, x, baseline);
    c.fillText(line, x, baseline);
    top += height(ink) + edge + px * LINE_GAP;
  }
  return out;
}

// --- frames (FramePainter) ------------------------------------------------------------------

const CORNER_PX = 84;
const BORDER_PX = 10;
const MAX_FIT_SCALE = 1.5;

/** The visible part of sticker (or part of it) made as big as fits box, centred there. */
export function fitInto(sticker: Canvas, b: Box, part?: Rect | null): Canvas {
  const bounds = part ?? visibleBounds(sticker);
  if (!bounds) return sticker;
  const scale = Math.min(width(b) / width(bounds), height(b) / height(bounds), MAX_FIT_SCALE);
  const w = width(bounds) * scale;
  const h = height(bounds) * scale;
  const cx = (b.left + b.right) / 2;
  const cy = (b.top + b.bottom) / 2;
  const out = canvas(sticker.width, sticker.height);
  const c = ctx2d(out);
  c.imageSmoothingQuality = "high";
  c.drawImage(sticker, bounds.left, bounds.top, width(bounds), height(bounds), cx - w / 2, cy - h / 2, w, h);
  return out;
}

/** The smallest box holding what can be seen in any of stickers. */
export function unionBounds(stickers: Canvas[]): Rect | null {
  let all: Rect | null = null;
  for (const s of stickers) {
    const b = visibleBounds(s);
    if (!b) continue;
    all = all
      ? { left: Math.min(all.left, b.left), top: Math.min(all.top, b.top),
          right: Math.max(all.right, b.right), bottom: Math.max(all.bottom, b.bottom) }
      : b; // prettier-ignore
  }
  return all;
}

/** An emoji centred on (x, y), turned by angle degrees (DecorationPainter.drawEmoji). */
export function drawEmoji(c: Ctx, emoji: string, x: number, y: number, size: number, angle = 0) {
  c.save();
  c.translate(x, y);
  c.rotate((angle * Math.PI) / 180);
  c.font = `${size}px "Noto Color Emoji", "Apple Color Emoji", "Segoe UI Emoji", sans-serif`;
  c.textAlign = "center";
  c.textBaseline = "alphabetic";
  const m = metrics(c);
  c.fillText(emoji, 0, -(m.ascent + m.descent) / 2);
  c.restore();
}

/** words (a whole 512 px sticker, maybe one frame of moving words) inside look's frame. */
export function compose(words: Canvas, look: StickerLook): Canvas {
  const frame = frameOf(look.frame);
  if (frame.key === "NONE") return words;
  const out = canvas(words.width, words.height);
  const c = ctx2d(out);
  const inset = BORDER_PX;
  c.fillStyle = look.frameColor;
  c.strokeStyle = edgeFor(look.frameColor);
  c.lineWidth = BORDER_PX;
  if (frame.shape === "CARD") {
    c.beginPath();
    c.roundRect(inset, inset, SIZE - 2 * inset, SIZE - 2 * inset, CORNER_PX);
    c.fill();
    c.stroke();
  } else if (frame.shape === "ROUND") {
    c.beginPath();
    c.arc(SIZE / 2, SIZE / 2, SIZE / 2 - inset, 0, Math.PI * 2);
    c.fill();
    c.stroke();
  }
  c.drawImage(words, 0, 0);
  for (const o of frame.ornaments) drawEmoji(c, o.emoji, o.x, o.y, o.size, o.angle);
  return out;
}

/** A finished picture sticker made smaller to sit inside look's frame. */
export function framed(sticker: Canvas, look: StickerLook, bounds?: Rect | null): Canvas {
  if (look.frame === "NONE") return sticker;
  return compose(fitInto(sticker, frameOf(look.frame).box, bounds), look);
}
