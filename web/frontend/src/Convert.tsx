import { useEffect, useRef, useState } from "react";
import { ApiError, fileUrl, jobSticker, jobStickers, jobStatus, type JobStatus, type Quality } from "./api";
import { newId, packsChanged, putPack } from "./packs/db";
import Mascot from "./Mascot";

export const MIN_PACK = 3;
export const MAX_PACK = 30;
const POLL_MS = 1000;

const QUALITIES: { value: Quality; label: string; hint: string }[] = [
  { value: "best", label: "Best", hint: "Sharpest, up to WhatsApp's limits" },
  { value: "balanced", label: "Balanced", hint: "Smaller files, still sharp" },
  { value: "small", label: "Small", hint: "Smallest files, fastest to send" },
];

/** A conversion job: start it, then follow it until its files are ready. */
export function useJob() {
  const [jobId, setJobId] = useState<string | null>(null);
  const [status, setStatus] = useState<JobStatus | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [cheer, setCheer] = useState(false);
  const timer = useRef<number | undefined>(undefined);

  useEffect(() => {
    if (!jobId) return;
    let stopped = false;
    const poll = async () => {
      try {
        const s = await jobStatus(jobId);
        if (stopped) return;
        setStatus(s);
        if (s.status === "done") setCheer(true);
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

  const busy = status?.status === "queued" || status?.status === "running" || (!!jobId && !status);

  async function start(begin: () => Promise<{ id: string }>) {
    setError(null);
    setStatus(null);
    try {
      const { id } = await begin();
      setJobId(id);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "Something went wrong. Try again.");
    }
  }

  return { jobId, status, error, busy, cheer, endCheer: () => setCheer(false), start };
}

export type Job = ReturnType<typeof useJob>;

/** Pack name, author and quality, as in the app's export screen. */
export function PackOptions(props: {
  title: string;
  setTitle: (v: string) => void;
  author: string;
  setAuthor: (v: string) => void;
  quality: Quality;
  setQuality: (q: Quality) => void;
}) {
  return (
    <div className="card options rise" style={{ animationDelay: "60ms" }}>
      <label>
        Pack name
        <input value={props.title} maxLength={128} placeholder="My stickers"
          onChange={(e) => props.setTitle(e.target.value)} />
      </label>
      <label>
        Author
        <input value={props.author} maxLength={128} placeholder="StickerPort"
          onChange={(e) => props.setAuthor(e.target.value)} />
      </label>
      <fieldset className="quality">
        <legend>Quality</legend>
        <div className="segments">
          {QUALITIES.map((q) => (
            <label key={q.value} className="segment">
              <input type="radio" name="quality" value={q.value} checked={props.quality === q.value}
                aria-label={q.label} aria-describedby={`q-${q.value}`}
                onChange={() => props.setQuality(q.value)} />
              <span className="segment-label" aria-hidden="true">{q.label}</span>
              <span className="segment-hint" id={`q-${q.value}`}>{q.hint}</span>
            </label>
          ))}
        </div>
      </fieldset>
    </div>
  );
}

/** A finished job's stickers kept in My Packs, as the app keeps every pack it makes. */
async function saveToMyPacks(jobId: string, title: string, author: string, animated: boolean) {
  const list = await jobStickers(jobId);
  const stickers = [];
  for (const s of list) {
    stickers.push({ id: newId(), webp: await jobSticker(jobId, s.n), emojis: s.emoji ? [s.emoji] : [] });
  }
  if (!stickers.length) return;
  await putPack({ id: newId(), title: title || "Stickers", author, animated, stickers, created: Date.now() });
  packsChanged();
}

/** Where a job is: Porty running while it converts, then the downloads and his cheer. */
export function JobProgress({ job, title, author = "" }: { job: Job; title: string; author?: string }) {
  const { status, jobId, error } = job;
  const [kept, setKept] = useState<"saving" | "saved" | "failed" | null>(null);
  const keptFor = useRef<string | null>(null);

  useEffect(() => {
    if (status?.status !== "done" || !jobId || keptFor.current === jobId) return;
    keptFor.current = jobId;
    let cancelled = false;
    saveToMyPacks(jobId, title, author, !!status.animated).then(
      () => !cancelled && setKept("saved"),
      () => !cancelled && setKept("failed"),
    );
    return () => {
      cancelled = true;
    };
  }, [status, jobId, title, author]);
  const processed = status ? status.done + status.failed : 0;
  return (
    <>
      {error && (
        <p className="banner error" role="alert">
          {error}
        </p>
      )}

      {status && (status.status === "queued" || status.status === "running") && (
        <Runner
          fraction={status.total ? processed / status.total : 0}
          label={
            status.status === "queued"
              ? "Waiting for the converter…"
              : `${processed} of ${status.total} done`
          }
          percent={status.total ? Math.round((processed * 100) / status.total) : 0}
          title={title || "Sticker pack"}
        />
      )}

      {status?.status === "failed" && (
        <p className="banner error" role="alert">
          {status.error ?? "The conversion failed."}
        </p>
      )}

      {status?.status === "done" && jobId && status.files && (
        <div className="card result rise"
          ref={(el) => el?.scrollIntoView?.({ behavior: "smooth", block: "nearest" })}>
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
                <a className={f.kind === "zip" ? "button outlined" : "button"}
                  href={fileUrl(jobId, f.name)} download={f.name}>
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
          {kept === "saved" && (
            <p className="note">
              Kept in <a href="#packs">My packs</a>, to change, download again or send to Telegram.
            </p>
          )}
          {kept === "failed" && <p className="note">It couldn't be kept in My packs, but the downloads work.</p>}
        </div>
      )}

      {job.cheer && (
        <div className="cheer">
          <Mascot art="mascot_added" once onDone={job.endCheer} className="cheer-art" />
        </div>
      )}
    </>
  );
}

/**
 * The app's running-conversion card (fragment_home.xml cardActiveConversion): clouds drifting on
 * Porty's sky, and Porty running along the progress bar to where the conversion is.
 */
function Runner(props: { fraction: number; label: string; percent: number; title: string }) {
  const track = useRef<HTMLDivElement>(null);
  const [width, setWidth] = useState(0);

  useEffect(() => {
    const el = track.current;
    if (!el) return;
    setWidth(el.clientWidth);
    if (typeof ResizeObserver === "undefined") return;
    const ro = new ResizeObserver(() => setWidth(el.clientWidth));
    ro.observe(el);
    return () => ro.disconnect();
  }, []);

  const runner = 112;
  const x = Math.min(Math.max(width * props.fraction - runner / 2, 0), Math.max(width - runner, 0));

  return (
    <div className="card running rise" aria-live="polite">
      <div className="sky" ref={track}>
        <Mascot art="clouds" fit="cover" className="clouds" />
        <div className="runner" style={{ transform: `translateX(${x}px)` }}>
          <Mascot art="mascot_run" className="runner-art" />
        </div>
        <progress max={100} value={props.percent} />
      </div>
      <div className="running-text">
        <div>
          <h3>Converting {props.title}</h3>
          <p className="note">{props.label}</p>
        </div>
        <span className="percent">{props.percent}%</span>
      </div>
    </div>
  );
}
