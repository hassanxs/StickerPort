import { useEffect, useRef, useState } from "react";
import {
  ApiError,
  fileUrl,
  jobStatus,
  previewUrl,
  startJob,
  type JobStatus,
  type Quality,
  type Source,
} from "./api";

const MIN_PACK = 3;
const MAX_PACK = 30;
const MAX_PICK = 120;
const POLL_MS = 1000;

const QUALITIES: { value: Quality; label: string; hint: string }[] = [
  { value: "best", label: "Best", hint: "Sharpest, up to WhatsApp's limits" },
  { value: "balanced", label: "Balanced", hint: "Smaller files, still sharp" },
  { value: "small", label: "Small", hint: "Smallest files, fastest to send" },
];

export default function PackView({ source }: { source: Source }) {
  const count = source.stickers.length;
  const [picked, setPicked] = useState<Set<number>>(
    () => new Set([...Array(Math.min(count, MAX_PICK)).keys()]),
  );
  const [quality, setQuality] = useState<Quality>("best");
  const [title, setTitle] = useState(source.title);
  const [author, setAuthor] = useState(source.author);
  const [jobId, setJobId] = useState<string | null>(null);
  const [status, setStatus] = useState<JobStatus | null>(null);
  const [error, setError] = useState<string | null>(null);
  const timer = useRef<number | undefined>(undefined);

  useEffect(() => {
    if (!jobId) return;
    let stopped = false;
    const poll = async () => {
      try {
        const s = await jobStatus(jobId);
        if (stopped) return;
        setStatus(s);
        if (s.status === "queued" || s.status === "running") {
          timer.current = window.setTimeout(poll, POLL_MS);
        }
      } catch (err) {
        if (!stopped) setError(err instanceof ApiError ? err.message : "Lost track of the job.");
      }
    };
    poll();
    return () => {
      stopped = true;
      window.clearTimeout(timer.current);
    };
  }, [jobId]);

  const busy = status?.status === "queued" || status?.status === "running" || (jobId && !status);

  function toggle(i: number) {
    if (busy) return;
    setPicked((prev) => {
      const next = new Set(prev);
      if (next.has(i)) next.delete(i);
      else if (next.size < MAX_PICK) next.add(i);
      return next;
    });
  }

  async function convert() {
    setError(null);
    setStatus(null);
    try {
      const { id } = await startJob({
        source: source.id,
        indices: [...picked].sort((a, b) => a - b),
        quality,
        title,
        author,
      });
      setJobId(id);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "Something went wrong. Try again.");
    }
  }

  const packs = picked.size >= MIN_PACK ? Math.ceil(picked.size / MAX_PACK) : 0;
  const processed = status ? status.done + status.failed : 0;

  return (
    <section className="pack">
      <div className="card">
      <h2>{source.title || "Sticker pack"}</h2>
      <p className="meta">
        {source.kind === "telegram" ? "Telegram" : "Signal"} · {count} stickers
        {source.author ? ` · by ${source.author}` : ""}
      </p>

      <div className="tools">
        <button type="button" className="chip" disabled={!!busy}
          onClick={() => setPicked(new Set([...Array(Math.min(count, MAX_PICK)).keys()]))}>
          Select all
        </button>
        <button type="button" className="chip" disabled={!!busy} onClick={() => setPicked(new Set())}>
          Select none
        </button>
        <span className="picked" aria-live="polite">
          {picked.size} picked
          {packs > 1 ? ` · makes ${packs} packs (WhatsApp allows ${MAX_PACK} per pack)` : ""}
        </span>
      </div>

      <ul className="grid">
        {source.stickers.map((s, i) => (
          <li key={i}>
            <button
              type="button"
              className="sticker"
              aria-pressed={picked.has(i)}
              aria-label={`Sticker ${i + 1} ${s.emoji}`}
              onClick={() => toggle(i)}
            >
              {s.preview ? (
                <img src={previewUrl(source.id, i)} alt="" loading="lazy" width={96} height={96} />
              ) : (
                <span className="emoji">{s.emoji || "🙂"}</span>
              )}
              <span className="tick" aria-hidden="true">
                <svg viewBox="0 0 24 24" width="24" height="24">
                  <circle cx="12" cy="12" r="11" />
                  <path d="M7 12.5l3.2 3.2L17 9" />
                </svg>
              </span>
            </button>
          </li>
        ))}
      </ul>
      </div>

      <div className="card options">
        <label>
          Pack name
          <input value={title} maxLength={128} onChange={(e) => setTitle(e.target.value)} />
        </label>
        <label>
          Author
          <input value={author} maxLength={128} placeholder="StickerPort"
            onChange={(e) => setAuthor(e.target.value)} />
        </label>
        <fieldset className="quality">
          <legend>Quality</legend>
          <div className="segments">
            {QUALITIES.map((q) => (
              <label key={q.value} className="segment">
                <input type="radio" name="quality" value={q.value} checked={quality === q.value}
                  aria-label={q.label} aria-describedby={`q-${q.value}`}
                  onChange={() => setQuality(q.value)} />
                <span className="segment-label" aria-hidden="true">{q.label}</span>
                <span className="segment-hint" id={`q-${q.value}`}>{q.hint}</span>
              </label>
            ))}
          </div>
        </fieldset>
      </div>

      <button type="button" className="primary" onClick={convert}
        disabled={!!busy || picked.size < MIN_PACK}>
        {busy ? "Converting…" : `Convert ${picked.size} stickers`}
      </button>
      {picked.size < MIN_PACK && !busy && (
        <p className="note">Pick at least {MIN_PACK} stickers: WhatsApp needs 3 in a pack.</p>
      )}

      {error && (
        <p className="banner error" role="alert">
          {error}
        </p>
      )}

      {status && (status.status === "queued" || status.status === "running") && (
        <div className="progress" aria-live="polite">
          <progress max={status.total} value={processed} />
          <span>
            {status.status === "queued"
              ? "Waiting for the converter…"
              : `${processed} of ${status.total} done`}
          </span>
        </div>
      )}

      {status?.status === "failed" && (
        <p className="banner error" role="alert">
          {status.error ?? "The conversion failed."}
        </p>
      )}

      {status?.status === "done" && jobId && status.files && (
        <div className="card result">
          <h3>Ready</h3>
          {status.failed > 0 && (
            <p className="note">
              {status.failed} sticker{status.failed > 1 ? "s" : ""} couldn't be converted and{" "}
              {status.failed > 1 ? "were" : "was"} left out.
            </p>
          )}
          <ul className="files">
            {status.files.map((f) => (
              <li key={f.name}>
                <a className={f.kind === "zip" ? "button outlined" : "button"} href={fileUrl(jobId, f.name)} download={f.name}>
                  {f.kind === "zip" ? "Download ZIP" : `Download ${f.name}`}
                </a>
                <span className="meta"> {f.count} stickers</span>
              </li>
            ))}
          </ul>
          <p className="note">
            Open the .wastickers file in StickerPort on Android, or in a sticker app on iPhone, to
            add it to WhatsApp. The files are deleted an hour after you download them.
          </p>
        </div>
      )}
    </section>
  );
}
