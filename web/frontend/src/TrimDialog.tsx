import { useEffect, useRef, useState } from "react";

/** A part of a video, in ms. */
export type Clip = { start: number; length: number };

export const MAX_CLIP_MS = 10_000;
export const DEFAULT_CLIP_MS = 3_000;
const MIN_CLIP_MS = 500;
const STEP_MS = 100;

/** m:ss, like the app's formatClipTime; under 10 s also shows tenths. */
export function formatTime(ms: number): string {
  const s = ms / 1000;
  if (s < 10) return `${s.toFixed(1)} s`;
  return `${Math.floor(s / 60)}:${String(Math.floor(s % 60)).padStart(2, "0")}`;
}

const clock = (ms: number) => {
  const s = Math.floor(ms / 1000);
  return `${Math.floor(s / 60)}:${String(s % 60).padStart(2, "0")}.${Math.floor((ms % 1000) / 100)}`;
};

const round = (ms: number) => Math.round(ms / STEP_MS) * STEP_MS;

/**
 * The app's VideoTrimDialog: a two-handle slider over the video, at most 10 s apart; moving one
 * handle past that pulls the other along. The chosen part plays on a loop above it.
 */
export default function TrimDialog(props: {
  url: string;
  durationMs: number | null;
  clip: Clip;
  onSave: (clip: Clip) => void;
  /** Keeps the part and opens it in the editor. */
  onEdit?: (clip: Clip) => void;
  onClose: () => void;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  const video = useRef<HTMLVideoElement>(null);
  const [total, setTotal] = useState(props.durationMs ?? MAX_CLIP_MS);
  const [from, setFrom] = useState(props.clip.start);
  const [to, setTo] = useState(props.clip.start + props.clip.length);

  useEffect(() => {
    const d = dialog.current;
    if (d && typeof d.showModal === "function" && !d.open) d.showModal();
  }, []);

  // Play the chosen part over and over.
  useEffect(() => {
    const v = video.current;
    if (!v) return;
    const loop = () => {
      if (v.currentTime * 1000 >= to || v.currentTime * 1000 < from - 50) v.currentTime = from / 1000;
    };
    v.addEventListener("timeupdate", loop);
    v.currentTime = from / 1000;
    v.play().catch(() => {});
    return () => v.removeEventListener("timeupdate", loop);
  }, [from, to]);

  const max = Math.max(total, MIN_CLIP_MS);

  function moveStart(value: number) {
    const start = Math.min(round(value), max - MIN_CLIP_MS);
    let end = Math.max(to, start + MIN_CLIP_MS);
    if (end - start > MAX_CLIP_MS) end = start + MAX_CLIP_MS; // pull the other handle along
    setFrom(start);
    setTo(Math.min(end, max));
  }

  function moveEnd(value: number) {
    const end = Math.max(round(value), MIN_CLIP_MS);
    let start = Math.min(from, end - MIN_CLIP_MS);
    if (end - start > MAX_CLIP_MS) start = end - MAX_CLIP_MS;
    setTo(end);
    setFrom(Math.max(start, 0));
  }

  const pct = (ms: number) => `${(ms / max) * 100}%`;

  return (
    <dialog ref={dialog} className="trim" onClose={props.onClose} aria-labelledby="trim-title">
      <h2 id="trim-title">Choose the part to use</h2>
      <p className="note">
        Up to 10 seconds. Short clips look best, because WhatsApp allows 500 KB per sticker.
      </p>
      <div className="trim-stage">
        <video
          ref={video}
          src={props.url}
          muted
          playsInline
          onLoadedMetadata={(e) => {
            const d = e.currentTarget.duration;
            if (Number.isFinite(d) && d > 0) setTotal(Math.round(d * 1000));
          }}
        />
      </div>
      <div className="range2" style={{ "--a": pct(from), "--b": pct(to) } as React.CSSProperties}>
        <span className="range2-fill" />
        <input type="range" min={0} max={max} step={STEP_MS} value={from}
          aria-label="Start" onChange={(e) => moveStart(Number(e.target.value))} />
        <input type="range" min={0} max={max} step={STEP_MS} value={to}
          aria-label="End" onChange={(e) => moveEnd(Number(e.target.value))} />
      </div>
      <p className="trim-range" aria-live="polite">
        {clock(from)} to {clock(to)} ({((to - from) / 1000).toFixed(1)} s)
      </p>
      <div className="trim-actions">
        <button type="button" className="button outlined" onClick={() => dialog.current?.close()}>
          Cancel
        </button>
        {props.onEdit && (
          <button type="button" className="button outlined"
            onClick={() => props.onEdit?.({ start: from, length: to - from })}>
            Edit
          </button>
        )}
        <button type="button" className="button"
          onClick={() => props.onSave({ start: from, length: to - from })}>
          Save
        </button>
      </div>
    </dialog>
  );
}
