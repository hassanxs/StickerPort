import { useState } from "react";
import { previewUrl, startJob, type Quality, type Source } from "./api";
import { JobProgress, MAX_PACK, MIN_PACK, PackOptions, useJob } from "./Convert";

const MAX_PICK = 120;

/** A Telegram or Signal pack opened from a link: pick stickers, then convert them. */
export default function PackView({ source }: { source: Source }) {
  const count = source.stickers.length;
  const [picked, setPicked] = useState<Set<number>>(
    () => new Set([...Array(Math.min(count, MAX_PICK)).keys()]),
  );
  const [quality, setQuality] = useState<Quality>("best");
  const [title, setTitle] = useState(source.title);
  const [author, setAuthor] = useState(source.author);
  const job = useJob();
  const busy = job.busy;

  function toggle(i: number) {
    if (busy) return;
    setPicked((prev) => {
      const next = new Set(prev);
      if (next.has(i)) next.delete(i);
      else if (next.size < MAX_PICK) next.add(i);
      return next;
    });
  }

  const convert = () =>
    job.start(() =>
      startJob({
        source: source.id,
        indices: [...picked].sort((a, b) => a - b),
        quality,
        title,
        author,
      }),
    );

  const packs = picked.size >= MIN_PACK ? Math.ceil(picked.size / MAX_PACK) : 0;

  return (
    <section className="pack">
      <div className="card rise">
        <h2>{source.title || "Sticker pack"}</h2>
        <p className="meta">
          {source.kind === "telegram" ? "Telegram" : "Signal"} · {count} stickers
          {source.author ? ` · by ${source.author}` : ""}
        </p>

        <div className="tools">
          <button type="button" className="chip" disabled={busy}
            onClick={() => setPicked(new Set([...Array(Math.min(count, MAX_PICK)).keys()]))}>
            Select all
          </button>
          <button type="button" className="chip" disabled={busy}
            onClick={() => setPicked(new Set())}>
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
                <Tick />
              </button>
            </li>
          ))}
        </ul>
      </div>

      <PackOptions title={title} setTitle={setTitle} author={author} setAuthor={setAuthor}
        quality={quality} setQuality={setQuality} />

      <button type="button" className="primary" onClick={convert}
        disabled={busy || picked.size < MIN_PACK}>
        {busy ? "Converting…" : `Convert ${picked.size} stickers`}
      </button>
      {picked.size < MIN_PACK && !busy && (
        <p className="note">Pick at least {MIN_PACK} stickers: WhatsApp needs 3 in a pack.</p>
      )}

      <JobProgress job={job} title={title || source.title} author={author} />
    </section>
  );
}

export function Tick() {
  return (
    <span className="tick" aria-hidden="true">
      <svg viewBox="0 0 24 24" width="24" height="24">
        <circle cx="12" cy="12" r="11" />
        <path d="M7 12.5l3.2 3.2L17 9" />
      </svg>
    </span>
  );
}
