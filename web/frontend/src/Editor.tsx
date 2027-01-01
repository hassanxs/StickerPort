import { useEffect, useMemo, useRef, useState } from "react";
import { cutout, editorFrames } from "./api";
import Mascot from "./Mascot";
import {
  applyDecorations,
  bubbleLayout,
  composePicture,
  drawDecorations,
  renderEdited,
  type BubbleStyle,
  type Crop,
  type Decoration,
  type Placeable,
  type Point,
} from "./sticker/edit";
import { loadFont } from "./sticker/fonts";
import {
  COLORS,
  DEFAULT_LOOK,
  FRAMES,
  frameOf,
  hasUrduLetters,
  type StickerLook,
} from "./sticker/look";
import { packStrip, type Made } from "./sticker/make";
import { canvas, framed, SIZE, unionBounds, visibleBounds, type Canvas } from "./sticker/render";
import { ColorRow, FontChips } from "./TextStudio";
import UrduTools from "./UrduTools";

type Tool = "crop" | "background" | "text" | "outline" | "draw";
const TOOLS: { key: Tool; label: string }[] = [
  { key: "crop", label: "Crop" },
  { key: "background", label: "Background" },
  { key: "text", label: "Text" },
  { key: "outline", label: "Outline" },
  { key: "draw", label: "Draw" },
];

const MAX_PICTURE_SIDE = 1600;
const MIN_SIDE_PX = 48;
const HANDLE_TOUCH = 28;
const MAX_UNDO = 12;
const GHOST_ALPHA = 60 / 255;
const STAGE = 640; // the stage canvas's own pixels
const EMOJI_SIZE = 140;
const BUBBLE_SIZE = 260;
const MIN_EMOJI = 40;
const MAX_EMOJI = 480;

/** The app's 36 emojis for the Draw tab. */
const EMOJIS = [
  "❤️", "😂", "😍", "😎", "🥳", "😭", "🔥", "✨", "⭐", "💯", "👍", "🙏",
  "👑", "🎉", "💬", "💭", "💥", "💤", "😡", "🤣", "😘", "🤔", "🙄", "😱",
  "💀", "👀", "🌸", "🌈", "☀️", "🌙", "🍕", "☕", "🎂", "🎁", "🐱", "🐶",
]; // prettier-ignore

const ctx2d = (c: Canvas) => c.getContext("2d", { willReadFrequently: true })!;

async function loadPicture(file: File): Promise<Canvas> {
  const bitmap = await createImageBitmap(file);
  const scale = Math.min(1, MAX_PICTURE_SIDE / Math.max(bitmap.width, bitmap.height));
  const c = canvas(Math.max(1, Math.round(bitmap.width * scale)), Math.max(1, Math.round(bitmap.height * scale)));
  ctx2d(c).drawImage(bitmap, 0, 0, c.width, c.height);
  bitmap.close();
  return c;
}

const opaqueMask = (w: number, h: number) => {
  const m = canvas(w, h);
  const c = ctx2d(m);
  c.fillStyle = "#000";
  c.fillRect(0, 0, w, h);
  return m;
};

const copyCanvas = (from: Canvas) => {
  const c = canvas(from.width, from.height);
  ctx2d(c).drawImage(from, 0, 0);
  return c;
};

const png = (c: Canvas) =>
  new Promise<Blob>((ok, no) => c.toBlob((b) => (b ? ok(b) : no(new Error("draw"))), "image/png"));

/**
 * The app's sticker editor for a picture: crop, rotate and flip; remove the background and fix it
 * with a brush; words at the top and bottom; outline and frame; pen lines, emojis and bubbles.
 */
/** The frames of a GIF or video being edited, each with how long it shows. */
type Moving = { frames: Canvas[]; durations: number[] };

/** Cuts a strip of 512 px frames (as the server sends them) into one canvas per frame. */
async function framesOf(strip: Blob, count: number): Promise<Canvas[]> {
  const img = await createImageBitmap(strip);
  const out = Array.from({ length: count }, (_, i) => {
    const c = canvas(SIZE, SIZE);
    ctx2d(c).drawImage(img, 0, i * SIZE, SIZE, SIZE, 0, 0, SIZE, SIZE);
    return c;
  });
  img.close();
  return out;
}

type Composed = { base: Canvas; preview: Canvas; frames?: Canvas[] };

/**
 * Every frame cropped, with words, outline, frame and decorations, keeping its own timing; one
 * size and place for every frame, so the picture doesn't jump inside the frame (composeMoving).
 */
function composeMoving(m: Moving, crop: Crop, look: StickerLook, decorations: Decoration[]): Composed | null {
  const plain = m.frames.map((f) => renderEdited(f, crop, null, look));
  if (plain.some((p) => !p)) return null;
  const bounds = look.frame === "NONE" ? null : unionBounds(plain as Canvas[]);
  const done = (plain as Canvas[]).map((p) => framed(p, look, bounds));
  const frames = done.map((f) => applyDecorations(f, decorations));
  return { base: done[0], preview: frames[0], frames };
}

export default function Editor(props: {
  file: File;
  /** A GIF or video upload to edit frame by frame, with the part of a video to use. */
  moving?: { uploadId: string; clip?: { start: number; length: number } };
  onDone: (made: Made) => void;
  onClose: () => void;
}) {
  const [moving, setMoving] = useState<Moving | null>(null);
  const dialog = useRef<HTMLDialogElement>(null);
  const [source, setSource] = useState<Canvas | null>(null);
  const [failed, setFailed] = useState(false);
  const [crop, setCrop] = useState<Crop | null>(null);
  const [maskCanvas, setMaskCanvas] = useState<Canvas | null>(null);
  const mask = useRef<Canvas | null>(null);
  const undo = useRef<{ mask: Canvas; touched: boolean }[]>([]);
  const [undoCount, setUndoCount] = useState(0);
  const [touched, setTouched] = useState(false);
  const [maskVersion, setMaskVersion] = useState(0);
  const [look, setLook] = useState<StickerLook>(DEFAULT_LOOK);
  const [decorations, setDecorations] = useState<Decoration[]>([]);
  const [tool, setTool] = useState<Tool>("crop");
  const [erasing, setErasing] = useState(true);
  const [brush, setBrush] = useState(28);
  const [cutting, setCutting] = useState(false);
  const [message, setMessage] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const topField = useRef<HTMLInputElement>(null);
  const bottomField = useRef<HTMLInputElement>(null);
  const [typingTop, setTypingTop] = useState(false);

  useEffect(() => {
    const d = dialog.current;
    if (d && typeof d.showModal === "function" && !d.open) d.showModal();
    setDraw({ selected: -1, mode: "pen" });
    if (props.moving) {
      // a moving picture: its frames from the server, the crop around what can be seen in any
      editorFrames(props.moving.uploadId, props.moving.clip)
        .then(async ({ strip, durations }) => {
          const frames = await framesOf(strip, durations.length);
          const seen = unionBounds(frames) ?? visibleBounds(frames[0]);
          setMoving({ frames, durations });
          mask.current = opaqueMask(SIZE, SIZE);
          setMaskCanvas(mask.current);
          setSource(frames[0]);
          setCrop(seen ?? { left: 0, top: 0, right: SIZE, bottom: SIZE });
        })
        .catch(() => setFailed(true));
      return;
    }
    loadPicture(props.file)
      .then((c) => {
        mask.current = opaqueMask(c.width, c.height);
        setMaskCanvas(mask.current);
        setSource(c);
        setCrop({ left: 0, top: 0, right: c.width, bottom: c.height });
      })
      .catch(() => setFailed(true));
  }, [props.file, props.moving]);

  const set = (change: Partial<StickerLook>) => setLook((l) => ({ ...l, ...change }));

  // The finished sticker, drawn again a moment after the last change.
  const [composed, setComposed] = useState<Composed | null>(null);
  useEffect(() => {
    if (!source || !crop) return;
    // every frame is drawn again for a moving picture, so it waits a little longer (as the app does)
    const t = window.setTimeout(async () => {
      await loadFont(look.font);
      if (hasUrduLetters(look.caption + look.topCaption)) await loadFont("NASKH");
      setComposed(
        moving
          ? composeMoving(moving, crop, look, decorations)
          : composePicture(source, crop, touched ? maskCanvas : null, look, decorations),
      );
    }, moving ? 300 : 80);
    return () => window.clearTimeout(t);
  }, [source, crop, look, decorations, touched, maskVersion, maskCanvas, moving]);

  function keepUndo() {
    if (!mask.current) return;
    undo.current.push({ mask: copyCanvas(mask.current), touched });
    if (undo.current.length > MAX_UNDO) undo.current.shift();
    setUndoCount(undo.current.length);
  }

  function undoMask() {
    const last = undo.current.pop();
    setUndoCount(undo.current.length);
    if (!last || !mask.current) return;
    const c = ctx2d(mask.current);
    c.globalCompositeOperation = "copy";
    c.drawImage(last.mask, 0, 0);
    c.globalCompositeOperation = "source-over";
    setTouched(last.touched);
    setMaskVersion((v) => v + 1);
  }

  function startOver() {
    if (!mask.current) return;
    keepUndo();
    const c = ctx2d(mask.current);
    c.globalCompositeOperation = "source-over";
    c.fillStyle = "#000";
    c.fillRect(0, 0, mask.current.width, mask.current.height);
    setTouched(false);
    setMaskVersion((v) => v + 1);
  }

  /** Turns (a quarter to the right) or mirrors the picture, its mask and the crop box with it. */
  function turn(kind: "rotate" | "flip") {
    if (!source || !crop || !mask.current || cutting) return;
    const transform = (from: Canvas) => {
      const to = kind === "rotate" ? canvas(from.height, from.width) : canvas(from.width, from.height);
      const c = ctx2d(to);
      if (kind === "rotate") {
        c.translate(from.height, 0);
        c.rotate(Math.PI / 2);
      } else {
        c.translate(from.width, 0);
        c.scale(-1, 1);
      }
      c.drawImage(from, 0, 0);
      return to;
    };
    const w = source.width;
    const h = source.height;
    const next =
      kind === "rotate"
        ? { left: h - crop.bottom, top: crop.left, right: h - crop.top, bottom: crop.right }
        : { left: w - crop.right, top: crop.top, right: w - crop.left, bottom: crop.bottom };
    mask.current = transform(mask.current);
    setMaskCanvas(mask.current);
    if (moving) {
      const frames = moving.frames.map(transform);
      setMoving({ ...moving, frames });
      setSource(frames[0]);
      setCrop(next);
      return;
    }
    undo.current = []; // undo copies no longer fit
    setUndoCount(0);
    setSource(transform(source));
    setCrop(next);
    setMaskVersion((v) => v + 1);
  }

  /** Cuts the main subject out on the server; the brush can fix the result. */
  async function removeBackground() {
    if (!source || !mask.current || cutting) return;
    setCutting(true);
    setMessage(null);
    try {
      const alpha = await cutout(await png(source));
      const img = await createImageBitmap(alpha);
      keepUndo();
      const c = ctx2d(mask.current);
      c.globalCompositeOperation = "copy";
      c.drawImage(img, 0, 0, mask.current.width, mask.current.height);
      c.globalCompositeOperation = "source-over";
      img.close();
      setTouched(true);
      setMaskVersion((v) => v + 1);
    } catch (e) {
      setMessage(e instanceof Error ? e.message : "Background removal didn't work. Use the brush instead.");
    } finally {
      setCutting(false);
    }
  }

  async function done() {
    if (!composed || saving) return;
    setSaving(true);
    try {
      const name = (props.file.name.replace(/\.[^.]+$/, "") || "edited").slice(0, 40);
      if (moving && composed.frames) {
        // the edited frames stacked in one strip, each keeping its time, as small as can be
        const packed = await packStrip(composed.frames, moving.durations);
        const first = await png(composed.frames[0]);
        props.onDone({
          file: new File([packed.blob], `${name}.${packed.blob.type === "image/webp" ? "webp" : "png"}`, {
            type: packed.blob.type,
          }),
          preview: first,
          name: "",
          strip: { durations: packed.durations },
        });
        dialog.current?.close();
        return;
      }
      const finished = applyDecorations(composed.base, decorations);
      const blob = await png(finished);
      props.onDone({ file: new File([blob], `${name}.png`, { type: "image/png" }), preview: blob, name: "" });
      dialog.current?.close();
    } catch {
      setMessage("The sticker couldn't be drawn. Try again.");
      setSaving(false);
    }
  }

  const nothingLeft = touched && source && crop && !composed;

  return (
    <dialog ref={dialog} className="studio editor" onClose={props.onClose} aria-labelledby="editor-title">
      <div className="studio-head">
        <h2 id="editor-title">Edit sticker</h2>
        <button type="button" className="chip" onClick={() => dialog.current?.close()}>
          Close
        </button>
      </div>

      {failed ? (
        <div className="drop-empty">
          <Mascot art="mascot_empty" className="drop-mascot" />
          <p className="note">Couldn't open this picture.</p>
        </div>
      ) : !source || !crop ? (
        <div className="shimmer editor-wait" />
      ) : (
        <div className="studio-body">
          <div className="studio-preview">
            {tool === "crop" && <CropStage source={source} crop={crop} onCrop={setCrop} />}
            {tool === "background" && maskCanvas && (
              <BrushStage
                source={source}
                mask={maskCanvas}
                version={maskVersion}
                erasing={erasing}
                brush={brush}
                onStart={keepUndo}
                onEnd={() => {
                  setTouched(true);
                  setMaskVersion((v) => v + 1);
                }}
              />
            )}
            {(tool === "text" || tool === "outline") && (
              <StickerStage sticker={composed?.preview ?? null} frames={composed?.frames}
                durations={moving?.durations} />
            )}
            {tool === "draw" && (
              <DrawStage base={composed?.base ?? null} items={decorations} onChange={setDecorations} />
            )}
            {nothingLeft && <p className="note">Everything is erased. Tap Undo or Start over.</p>}
          </div>

          <div className="studio-controls">
            <div className="studio-tabs" role="tablist" aria-label="Edit">
              {TOOLS.filter((t) => !moving || t.key !== "background").map((t) => (
                <button key={t.key} type="button" role="tab" aria-selected={tool === t.key}
                  onClick={() => setTool(t.key)}>
                  {t.label}
                </button>
              ))}
            </div>

            <div className="studio-panel" role="tabpanel">
              {tool === "crop" && (
                <>
                  <p className="note">Drag the box or its corners to crop.</p>
                  <div className="chips">
                    <button type="button" className="chip" onClick={() => turn("rotate")}>↻ Rotate</button>
                    <button type="button" className="chip" onClick={() => turn("flip")}>⇋ Flip</button>
                    <button type="button" className="chip"
                      onClick={() => setCrop({ left: 0, top: 0, right: source.width, bottom: source.height })}>
                      Whole picture
                    </button>
                  </div>
                </>
              )}

              {tool === "background" && (
                <>
                  <button type="button" className="button" disabled={cutting} onClick={removeBackground}>
                    {cutting ? <span className="spinner" aria-hidden="true" /> : null}
                    {cutting ? "Removing…" : "Remove background automatically"}
                  </button>
                  <p className="note">
                    Paint with the brush to erase or bring back parts.
                  </p>
                  <div className="chips">
                    <button type="button" className="chip" aria-pressed={erasing} onClick={() => setErasing(true)}>
                      Erase
                    </button>
                    <button type="button" className="chip" aria-pressed={!erasing} onClick={() => setErasing(false)}>
                      Bring back
                    </button>
                    <button type="button" className="chip" disabled={!undoCount} onClick={undoMask}>
                      Undo
                    </button>
                    <button type="button" className="chip" disabled={!touched} onClick={startOver}>
                      Start over
                    </button>
                  </div>
                  <label className="field">
                    Brush
                    <input type="range" min={8} max={96} step={2} value={brush}
                      onChange={(e) => setBrush(Number(e.target.value))} />
                  </label>
                </>
              )}

              {tool === "text" && (
                <>
                  <label className="field">
                    Top text
                    <input ref={topField} dir="auto" value={look.topCaption} maxLength={80}
                      onFocus={() => setTypingTop(true)}
                      onChange={(e) => set({ topCaption: e.target.value })} />
                  </label>
                  <label className="field">
                    Bottom text
                    <input ref={bottomField} dir="auto" value={look.caption} maxLength={80}
                      onFocus={() => setTypingTop(false)}
                      onChange={(e) => set({ caption: e.target.value })} />
                  </label>
                  <UrduTools
                    value={typingTop ? look.topCaption : look.caption}
                    onChange={(v) => set(typingTop ? { topCaption: v } : { caption: v })}
                    field={typingTop ? topField : bottomField}
                  />
                  <FontChips value={look.font} onPick={(font) => set({ font })} />
                  <ColorRow value={look.textColor} onPick={(c) => set({ textColor: c })} label="Words" />
                </>
              )}

              {tool === "outline" && (
                <>
                  <label className="toggle">
                    <input type="checkbox" checked={look.outline} onChange={(e) => set({ outline: e.target.checked })} />
                    A border that follows the shape, like a cut-out sticker.
                  </label>
                  {look.outline && (
                    <ColorRow value={look.outlineColor} onPick={(c) => set({ outlineColor: c })} label="Outline" />
                  )}
                  <div className="chips">
                    {FRAMES.map((f) => (
                      <button key={f.key} type="button" className="chip" aria-pressed={look.frame === f.key}
                        onClick={() => set({ frame: f.key })}>
                        {f.label}
                      </button>
                    ))}
                  </div>
                  {frameOf(look.frame).shape !== "NONE" && (
                    <ColorRow value={look.frameColor} onPick={(c) => set({ frameColor: c })} label="Frame" />
                  )}
                </>
              )}

              {tool === "draw" && <DrawControls items={decorations} onChange={setDecorations} />}
            </div>
            {message && <p className="note" role="alert">{message}</p>}
          </div>
        </div>
      )}

      <div className="studio-actions">
        <button type="button" className="button outlined" onClick={() => dialog.current?.close()}>
          Cancel
        </button>
        <button type="button" className="button" disabled={!composed || saving} onClick={done}>
          {saving ? "Saving…" : "Done"}
        </button>
      </div>
    </dialog>
  );
}

/** Where the picture sits on the stage: scale and offset. */
function fitOf(w: number, h: number) {
  const scale = Math.min(STAGE / w, STAGE / h);
  return { scale, x: (STAGE - w * scale) / 2, y: (STAGE - h * scale) / 2 };
}

/** Pointer position in the stage canvas's own pixels. */
function stagePoint(e: React.PointerEvent<HTMLCanvasElement>, size = STAGE): Point {
  const r = e.currentTarget.getBoundingClientRect();
  return { x: ((e.clientX - r.left) / r.width) * size, y: ((e.clientY - r.top) / r.height) * size };
}

function checker(c: CanvasRenderingContext2D, size: number) {
  const dark = getComputedStyle(document.documentElement).getPropertyValue("--surface-variant") || "#e9e6f3";
  const light = getComputedStyle(document.documentElement).getPropertyValue("--surface") || "#fff";
  const cell = size / 40;
  for (let y = 0; y < 40; y++)
    for (let x = 0; x < 40; x++) {
      c.fillStyle = (x + y) % 2 ? dark : light;
      c.fillRect(x * cell, y * cell, cell, cell);
    }
}

/** The app's CropView: the box over the picture, moved by its middle and sized by its corners. */
function CropStage(props: { source: Canvas; crop: Crop; onCrop: (c: Crop) => void }) {
  const ref = useRef<HTMLCanvasElement>(null);
  const drag = useRef<{ corner: string | null; start: Point; crop: Crop } | null>(null);
  const { source, crop } = props;
  const fit = useMemo(() => fitOf(source.width, source.height), [source]);

  useEffect(() => {
    const c = ref.current?.getContext("2d");
    if (!c) return;
    c.clearRect(0, 0, STAGE, STAGE);
    checker(c, STAGE);
    c.drawImage(source, fit.x, fit.y, source.width * fit.scale, source.height * fit.scale);
    const x = fit.x + crop.left * fit.scale;
    const y = fit.y + crop.top * fit.scale;
    const w = (crop.right - crop.left) * fit.scale;
    const h = (crop.bottom - crop.top) * fit.scale;
    c.fillStyle = "rgba(0,0,0,0.55)";
    c.beginPath();
    c.rect(0, 0, STAGE, STAGE);
    c.rect(x, y, w, h);
    c.fill("evenodd");
    c.strokeStyle = "#fff";
    c.lineWidth = 3;
    c.strokeRect(x, y, w, h);
    c.fillStyle = "#fff";
    for (const [hx, hy] of [[x, y], [x + w, y], [x, y + h], [x + w, y + h]]) {
      c.beginPath();
      c.arc(hx, hy, 10, 0, Math.PI * 2);
      c.fill();
    }
  }, [source, crop, fit]);

  function down(e: React.PointerEvent<HTMLCanvasElement>) {
    const p = stagePoint(e);
    const x = fit.x + crop.left * fit.scale;
    const y = fit.y + crop.top * fit.scale;
    const r = fit.x + crop.right * fit.scale;
    const b = fit.y + crop.bottom * fit.scale;
    const near = (ax: number, ay: number) => Math.hypot(p.x - ax, p.y - ay) < HANDLE_TOUCH * 1.4;
    const corner = near(x, y) ? "tl" : near(r, y) ? "tr" : near(x, b) ? "bl" : near(r, b) ? "br" : null;
    if (!corner && !(p.x > x && p.x < r && p.y > y && p.y < b)) return;
    e.currentTarget.setPointerCapture(e.pointerId);
    drag.current = { corner, start: p, crop };
  }

  function move(e: React.PointerEvent<HTMLCanvasElement>) {
    const d = drag.current;
    if (!d) return;
    const p = stagePoint(e);
    const dx = (p.x - d.start.x) / fit.scale;
    const dy = (p.y - d.start.y) / fit.scale;
    const W = source.width;
    const H = source.height;
    const s = d.crop;
    let next: Crop;
    if (!d.corner) {
      const w = s.right - s.left;
      const h = s.bottom - s.top;
      const left = Math.min(Math.max(s.left + dx, 0), W - w);
      const top = Math.min(Math.max(s.top + dy, 0), H - h);
      next = { left, top, right: left + w, bottom: top + h };
    } else {
      next = { ...s };
      if (d.corner.includes("l")) next.left = Math.min(Math.max(s.left + dx, 0), s.right - MIN_SIDE_PX);
      if (d.corner.includes("r")) next.right = Math.max(Math.min(s.right + dx, W), s.left + MIN_SIDE_PX);
      if (d.corner.includes("t")) next.top = Math.min(Math.max(s.top + dy, 0), s.bottom - MIN_SIDE_PX);
      if (d.corner.includes("b")) next.bottom = Math.max(Math.min(s.bottom + dy, H), s.top + MIN_SIDE_PX);
    }
    props.onCrop(next);
  }

  return (
    <canvas ref={ref} width={STAGE} height={STAGE} className="preview-canvas stage-canvas"
      aria-label="Crop the picture" onPointerDown={down} onPointerMove={move}
      onPointerUp={() => (drag.current = null)} onPointerCancel={() => (drag.current = null)} />
  );
}

/** The app's BrushView: paint to erase or bring back parts; erased parts show faintly. */
function BrushStage(props: {
  source: Canvas;
  mask: Canvas;
  version: number;
  erasing: boolean;
  brush: number;
  onStart: () => void;
  onEnd: () => void;
}) {
  const ref = useRef<HTMLCanvasElement>(null);
  const last = useRef<Point | null>(null);
  const [tick, setTick] = useState(0);
  const { source, mask } = props;
  const fit = useMemo(() => fitOf(source.width, source.height), [source]);

  useEffect(() => {
    const c = ref.current?.getContext("2d");
    if (!c) return;
    c.clearRect(0, 0, STAGE, STAGE);
    checker(c, STAGE);
    const w = source.width * fit.scale;
    const h = source.height * fit.scale;
    c.globalAlpha = GHOST_ALPHA;
    c.drawImage(source, fit.x, fit.y, w, h);
    c.globalAlpha = 1;
    const shown = canvas(source.width, source.height);
    const s = ctx2d(shown);
    s.drawImage(source, 0, 0);
    s.globalCompositeOperation = "destination-in";
    s.drawImage(mask, 0, 0);
    c.drawImage(shown, fit.x, fit.y, w, h);
  }, [source, mask, fit, props.version, tick]);

  function paint(from: Point, to: Point) {
    const m = ctx2d(mask);
    const width = (props.brush * (STAGE / 400)) / fit.scale;
    m.globalCompositeOperation = props.erasing ? "destination-out" : "source-over";
    m.strokeStyle = "#000";
    m.fillStyle = "#000";
    m.lineWidth = width;
    m.lineCap = "round";
    m.beginPath();
    m.moveTo((from.x - fit.x) / fit.scale, (from.y - fit.y) / fit.scale);
    m.lineTo((to.x - fit.x) / fit.scale, (to.y - fit.y) / fit.scale);
    m.stroke();
    m.globalCompositeOperation = "source-over";
    setTick((t) => t + 1);
  }

  return (
    <canvas ref={ref} width={STAGE} height={STAGE} className="preview-canvas stage-canvas brush"
      aria-label="Erase or bring back parts"
      onPointerDown={(e) => {
        e.currentTarget.setPointerCapture(e.pointerId);
        props.onStart();
        const p = stagePoint(e);
        last.current = p;
        paint(p, p);
      }}
      onPointerMove={(e) => {
        if (!last.current) return;
        const p = stagePoint(e);
        paint(last.current, p);
        last.current = p;
      }}
      onPointerUp={() => {
        if (last.current) props.onEnd();
        last.current = null;
      }}
      onPointerCancel={() => {
        if (last.current) props.onEnd();
        last.current = null;
      }} />
  );
}

/** The finished sticker; a moving one plays each frame for its own time. */
function StickerStage(props: { sticker: Canvas | null; frames?: Canvas[]; durations?: number[] }) {
  const { sticker, frames, durations } = props;
  const ref = useRef<HTMLCanvasElement>(null);
  useEffect(() => {
    const c = ref.current?.getContext("2d");
    if (!c) return;
    if (!frames?.length || !durations?.length) {
      c.clearRect(0, 0, SIZE, SIZE);
      if (sticker) c.drawImage(sticker, 0, 0);
      return;
    }
    let i = 0;
    let timer = 0;
    const show = () => {
      c.clearRect(0, 0, SIZE, SIZE);
      c.drawImage(frames[i], 0, 0);
      timer = window.setTimeout(show, durations[i] ?? 66);
      i = (i + 1) % frames.length;
    };
    show();
    return () => window.clearTimeout(timer);
  }, [sticker, frames, durations]);
  return <canvas ref={ref} width={SIZE} height={SIZE} className="preview-canvas" aria-label="Preview" />;
}

// --- Draw tab: pen lines, emojis and bubbles (DrawPanel, DecorateView) ----------------------

type DrawMode = "pen" | "place";
const drawState = { penColor: COLORS[5], penWidth: 14, mode: "pen" as DrawMode, selected: -1 };
const listeners = new Set<() => void>();
const setDraw = (change: Partial<typeof drawState>) => {
  Object.assign(drawState, change);
  listeners.forEach((l) => l());
};
function useDraw() {
  const [, force] = useState(0);
  useEffect(() => {
    const l = () => force((n) => n + 1);
    listeners.add(l);
    return () => void listeners.delete(l);
  }, []);
  return drawState;
}

const isPlaceable = (d: Decoration): d is Placeable => d.kind !== "stroke";

/** How near p is to item: inside its box, scaled like the app's hit test. */
function hits(item: Placeable, p: Point, c: CanvasRenderingContext2D): boolean {
  const half =
    item.kind === "emoji"
      ? item.size * 0.7
      : Math.max(item.size, bubbleLayout(c, item).h) * 0.6;
  return Math.abs(p.x - item.x) < half && Math.abs(p.y - item.y) < half;
}

function DrawStage(props: { base: Canvas | null; items: Decoration[]; onChange: (d: Decoration[]) => void }) {
  const ref = useRef<HTMLCanvasElement>(null);
  const draw = useDraw();
  const pointers = useRef(new Map<number, Point>());
  const gesture = useRef<
    | { kind: "pen"; points: Point[] }
    | { kind: "move"; index: number; start: Point; item: Placeable }
    | { kind: "pinch"; index: number; dist: number; angle: number; item: Placeable }
    | { kind: "handle"; index: number; item: Placeable }
    | null
  >(null);
  const [live, setLive] = useState<Decoration[] | null>(null);
  const items = live ?? props.items;

  useEffect(() => {
    const c = ref.current?.getContext("2d");
    if (!c) return;
    c.clearRect(0, 0, SIZE, SIZE);
    if (props.base) c.drawImage(props.base, 0, 0);
    drawDecorations(c, items);
    const sel = items[draw.selected];
    if (sel && isPlaceable(sel)) {
      const half = sel.kind === "emoji" ? sel.size * 0.62 : Math.max(sel.size, bubbleLayout(c, sel).h) * 0.6;
      c.save();
      c.translate(sel.x, sel.y);
      c.rotate((sel.angle * Math.PI) / 180);
      c.setLineDash([10, 8]);
      c.strokeStyle = "#5b3cc4";
      c.lineWidth = 3;
      c.strokeRect(-half, -half, half * 2, half * 2);
      c.setLineDash([]);
      c.fillStyle = "#5b3cc4";
      c.beginPath();
      c.arc(half, half, 14, 0, Math.PI * 2);
      c.fill();
      c.restore();
    }
  }, [props.base, items, draw.selected]);

  const handleOf = (sel: Placeable, c: CanvasRenderingContext2D): Point => {
    const half = sel.kind === "emoji" ? sel.size * 0.62 : Math.max(sel.size, bubbleLayout(c, sel).h) * 0.6;
    const a = (sel.angle * Math.PI) / 180;
    return { x: sel.x + half * Math.cos(a) - half * Math.sin(a), y: sel.y + half * Math.sin(a) + half * Math.cos(a) };
  };

  function down(e: React.PointerEvent<HTMLCanvasElement>) {
    const c = ref.current!.getContext("2d")!;
    e.currentTarget.setPointerCapture(e.pointerId);
    const p = stagePoint(e, SIZE);
    pointers.current.set(e.pointerId, p);
    const list = props.items;
    if (pointers.current.size === 2 && draw.selected >= 0 && isPlaceable(list[draw.selected])) {
      const [a, b] = [...pointers.current.values()];
      gesture.current = {
        kind: "pinch", index: draw.selected, item: list[draw.selected] as Placeable,
        dist: Math.hypot(b.x - a.x, b.y - a.y), angle: (Math.atan2(b.y - a.y, b.x - a.x) * 180) / Math.PI,
      }; // prettier-ignore
      return;
    }
    const sel = list[draw.selected];
    if (sel && isPlaceable(sel)) {
      const h = handleOf(sel, c);
      if (Math.hypot(p.x - h.x, p.y - h.y) < 30) {
        gesture.current = { kind: "handle", index: draw.selected, item: sel };
        return;
      }
    }
    for (let i = list.length - 1; i >= 0; i--) {
      const it = list[i];
      if (isPlaceable(it) && hits(it, p, c)) {
        setDraw({ selected: i });
        gesture.current = { kind: "move", index: i, start: p, item: it };
        return;
      }
    }
    if (draw.mode === "pen") {
      setDraw({ selected: -1 });
      gesture.current = { kind: "pen", points: [p] };
      setLive([...list, { kind: "stroke", points: [p], color: draw.penColor, width: draw.penWidth }]);
    } else {
      setDraw({ selected: -1 });
    }
  }

  function move(e: React.PointerEvent<HTMLCanvasElement>) {
    if (!pointers.current.has(e.pointerId)) return;
    const p = stagePoint(e, SIZE);
    pointers.current.set(e.pointerId, p);
    const g = gesture.current;
    if (!g) return;
    const list = props.items;
    const replace = (index: number, item: Decoration) => setLive(list.map((d, i) => (i === index ? item : d)));
    if (g.kind === "pen") {
      g.points.push(p);
      setLive([...list, { kind: "stroke", points: [...g.points], color: draw.penColor, width: draw.penWidth }]);
    } else if (g.kind === "move") {
      replace(g.index, { ...g.item, x: g.item.x + p.x - g.start.x, y: g.item.y + p.y - g.start.y });
    } else if (g.kind === "handle") {
      // the corner handle resizes and turns, for a mouse; fingers pinch and twist instead
      const dx = p.x - g.item.x;
      const dy = p.y - g.item.y;
      const dist = Math.hypot(dx, dy);
      const base = g.item.kind === "emoji" ? 0.62 * Math.SQRT2 : 0.6 * Math.SQRT2;
      const size = Math.min(Math.max(dist / base, MIN_EMOJI), MAX_EMOJI);
      const angle = (Math.atan2(dy, dx) * 180) / Math.PI - 45;
      replace(g.index, { ...g.item, size, angle });
    } else if (g.kind === "pinch" && pointers.current.size >= 2) {
      const [a, b] = [...pointers.current.values()];
      const dist = Math.hypot(b.x - a.x, b.y - a.y);
      const angle = (Math.atan2(b.y - a.y, b.x - a.x) * 180) / Math.PI;
      const size = Math.min(Math.max((g.item.size * dist) / g.dist, MIN_EMOJI), MAX_EMOJI);
      replace(g.index, { ...g.item, size, angle: g.item.angle + angle - g.angle });
    }
  }

  function up(e: React.PointerEvent<HTMLCanvasElement>) {
    pointers.current.delete(e.pointerId);
    if (pointers.current.size > 0) return;
    if (live) props.onChange(live);
    setLive(null);
    gesture.current = null;
  }

  return (
    <canvas ref={ref} width={SIZE} height={SIZE} className="preview-canvas stage-canvas draw"
      aria-label="Draw on the sticker" onPointerDown={down} onPointerMove={move}
      onPointerUp={up} onPointerCancel={up} />
  );
}

function DrawControls(props: { items: Decoration[]; onChange: (d: Decoration[]) => void }) {
  const draw = useDraw();
  const [bubbleStyle, setBubbleStyle] = useState<BubbleStyle>("SPEECH");
  const [words, setWords] = useState("");
  const sel = props.items[draw.selected];

  const place = (item: Placeable) => {
    props.onChange([...props.items, item]);
    setDraw({ selected: props.items.length, mode: "place" });
  };

  return (
    <>
      <div className="chips">
        <button type="button" className="chip" aria-pressed={draw.mode === "pen"}
          onClick={() => setDraw({ mode: "pen", selected: -1 })}>
          Pen
        </button>
        <button type="button" className="chip" aria-pressed={draw.mode === "place"}
          onClick={() => setDraw({ mode: "place" })}>
          Emoji and bubbles
        </button>
        <button type="button" className="chip" disabled={!props.items.length}
          onClick={() => {
            props.onChange(props.items.slice(0, -1));
            setDraw({ selected: -1 });
          }}>
          Undo
        </button>
        {sel && sel.kind !== "stroke" && (
          <button type="button" className="chip"
            onClick={() => {
              props.onChange(props.items.filter((_, i) => i !== draw.selected));
              setDraw({ selected: -1 });
            }}>
            Delete
          </button>
        )}
      </div>

      {draw.mode === "pen" ? (
        <>
          <p className="note">Draw on the sticker.</p>
          <ColorRow value={draw.penColor} onPick={(c) => setDraw({ penColor: c })} label="Pen" />
          <label className="field">
            Size
            <input type="range" min={4} max={48} step={2} value={draw.penWidth}
              onChange={(e) => setDraw({ penWidth: Number(e.target.value) })} />
          </label>
        </>
      ) : (
        <>
          <p className="note">Drag to move. Drag the round handle, or pinch and twist, to resize and turn.</p>
          <div className="emoji-grid">
            {EMOJIS.map((em) => (
              <button key={em} type="button" className="emoji-cell" aria-label={`Add ${em}`}
                onClick={() => place({ kind: "emoji", text: em, x: SIZE / 2, y: SIZE / 2, size: EMOJI_SIZE, angle: 0 })}>
                {em}
              </button>
            ))}
          </div>
          <div className="chips">
            {(["SPEECH", "THOUGHT", "SHOUT"] as BubbleStyle[]).map((s) => (
              <button key={s} type="button" className="chip" aria-pressed={bubbleStyle === s}
                onClick={() => {
                  setBubbleStyle(s);
                  if (sel?.kind === "bubble")
                    props.onChange(props.items.map((d, i) => (i === draw.selected ? { ...sel, style: s } : d)));
                }}>
                {s === "SPEECH" ? "Speech" : s === "THOUGHT" ? "Thought" : "Shout"}
              </button>
            ))}
          </div>
          <div className="row">
            <input dir="auto" value={sel?.kind === "bubble" ? sel.text : words} maxLength={60}
              placeholder="Words in the bubble"
              onChange={(e) => {
                if (sel?.kind === "bubble")
                  props.onChange(props.items.map((d, i) => (i === draw.selected ? { ...sel, text: e.target.value } : d)));
                else setWords(e.target.value);
              }} />
            <button type="button" className="button outlined"
              onClick={() => {
                place({ kind: "bubble", text: words || "Hi!", style: bubbleStyle, x: SIZE / 2, y: SIZE / 3,
                  size: BUBBLE_SIZE, angle: 0 }); // prettier-ignore
                setWords("");
              }}>
              Add bubble
            </button>
          </div>
        </>
      )}
    </>
  );
}
