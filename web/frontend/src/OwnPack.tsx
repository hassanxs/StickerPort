import { useEffect, useRef, useState } from "react";
import { ApiError, startOwnJob, uploadFile, type Quality, type Uploaded } from "./api";
import { JobProgress, MAX_PACK, MIN_PACK, PackOptions, useJob } from "./Convert";
import Mascot from "./Mascot";
import type { Made } from "./sticker/make";
import Editor from "./Editor";
import TextStudio from "./TextStudio";
import TrimDialog, { DEFAULT_CLIP_MS, formatTime, type Clip } from "./TrimDialog";

const UPLOADS_AT_ONCE = 3;
const ACCEPT = "image/*,video/*,.tgs,.webp,.gif";

type Item = {
  key: number;
  file: File;
  url: string;
  video: boolean;
  state: "waiting" | "uploading" | "ready" | "error";
  progress: number;
  upload?: Uploaded;
  error?: string;
  clip?: Clip;
  /** A moving text sticker drawn here: its frames stacked in one PNG. */
  strip?: { durations: number[] };
  /** Words drawn here rather than a file picked. */
  words?: boolean;
  /** Emojis for the sticker, from its words. */
  emoji?: string;
  /** Made in the editor from a picture, GIF or video. */
  edited?: boolean;
};

let nextKey = 1;

/** Make your own (the app's ManualUploadFragment): photos, GIFs and videos into one pack. */
export default function OwnPack() {
  const [items, setItems] = useState<Item[]>([]);
  const [quality, setQuality] = useState<Quality>("best");
  const [title, setTitle] = useState("");
  const [author, setAuthor] = useState("");
  const [trimming, setTrimming] = useState<Item | null>(null);
  const [dragOver, setDragOver] = useState(false);
  const [full, setFull] = useState(false);
  // Opened from an occasion reminder (?occasion=EID,CHAAND_RAAT): the text studio, those first.
  const [reminderDays] = useState<string[]>(() => {
    const days = new URLSearchParams(window.location.search).get("occasion");
    return days ? days.split(",").filter((d) => /^[A-Z_]{3,20}$/.test(d)).slice(0, 4) : [];
  });
  const [writing, setWriting] = useState(reminderDays.length > 0);
  useEffect(() => {
    if (reminderDays.length) window.history.replaceState(null, "", `${window.location.pathname}#make`);
  }, [reminderDays]);
  const [editing, setEditing] = useState<Item | null>(null);
  const dragFrom = useRef<number | null>(null);
  const picker = useRef<HTMLInputElement>(null);
  const job = useJob();
  const busy = job.busy;

  const update = (key: number, change: Partial<Item>) =>
    setItems((list) => list.map((it) => (it.key === key ? { ...it, ...change } : it)));

  // Uploads run a few at a time, in the order the files were added.
  const queue = useRef<Item[]>([]);
  const active = useRef(0);

  function pump() {
    while (active.current < UPLOADS_AT_ONCE && queue.current.length) {
      const it = queue.current.shift()!;
      active.current += 1;
      update(it.key, { state: "uploading" });
      uploadFile(it.file, (p) => update(it.key, { progress: p }), it.strip)
        .then((up) => {
          const clip =
            up.kind === "video"
              ? { start: 0, length: Math.min(up.duration_ms ?? DEFAULT_CLIP_MS, DEFAULT_CLIP_MS) }
              : undefined;
          update(it.key, { state: "ready", upload: up, progress: 1, clip });
        })
        .catch((err) =>
          update(it.key, {
            state: "error",
            error: err instanceof ApiError ? err.message : "This file couldn't be added.",
          }),
        )
        .finally(() => {
          active.current -= 1;
          pump();
        });
    }
  }

  // Object URLs are let go when their tiles go.
  const urls = useRef(new Set<string>());
  useEffect(() => {
    const live = new Set(items.map((it) => it.url));
    for (const u of urls.current) if (!live.has(u)) URL.revokeObjectURL(u);
    urls.current = live;
  }, [items]);
  useEffect(() => () => urls.current.forEach((u) => URL.revokeObjectURL(u)), []);

  function add(files: Iterable<File>) {
    const room = MAX_PACK - items.length;
    const chosen = [...files].filter((f) => f.size > 0);
    setFull(chosen.length > room);
    const added = chosen.slice(0, Math.max(room, 0)).map<Item>((file) => ({
      key: nextKey++,
      file,
      url: URL.createObjectURL(file),
      video: file.type.startsWith("video/"),
      state: "waiting",
      progress: 0,
    }));
    if (!added.length) return;
    setItems((list) => [...list, ...added]);
    queue.current.push(...added);
    pump();
  }

  function addMade(made: Made[]) {
    const added = made.slice(0, Math.max(MAX_PACK - items.length, 0)).map<Item>((m) => ({
      key: nextKey++,
      file: m.file,
      url: URL.createObjectURL(m.preview),
      video: false,
      state: "waiting",
      progress: 0,
      strip: m.strip,
      words: true,
      emoji: m.emoji,
    }));
    if (!added.length) return;
    setItems((list) => [...list, ...added]);
    queue.current.push(...added);
    pump();
  }

  /** The edited sticker takes the picture's place in the pack. */
  function replaceWith(key: number, made: Made) {
    const it: Item = {
      key: nextKey++,
      file: made.file,
      url: URL.createObjectURL(made.preview),
      video: false,
      state: "waiting",
      progress: 0,
      words: false,
      strip: made.strip,
      edited: true,
    };
    setItems((list) => list.map((x) => (x.key === key ? it : x)));
    queue.current.push(it);
    pump();
  }

  // Pictures pasted anywhere on the page are added too.
  useEffect(() => {
    const onPaste = (e: ClipboardEvent) => {
      const files = [...(e.clipboardData?.files ?? [])];
      if (files.length) add(files);
    };
    if (writing || editing) return; // typing in the text studio or editor
    window.addEventListener("paste", onPaste);
    return () => window.removeEventListener("paste", onPaste);
  });

  function remove(key: number) {
    setFull(false);
    queue.current = queue.current.filter((it) => it.key !== key);
    setItems((list) => list.filter((it) => it.key !== key));
  }

  function move(from: number, to: number) {
    if (from === to) return;
    setItems((list) => {
      const next = [...list];
      const [it] = next.splice(from, 1);
      next.splice(to, 0, it);
      return next;
    });
  }

  const ready = items.filter((it) => it.state === "ready");
  const uploading = items.some((it) => it.state === "waiting" || it.state === "uploading");

  const convert = () =>
    job.start(() =>
      startOwnJob({
        items: ready.map((it) => ({
          upload: it.upload!.id,
          ...(it.emoji ? { emoji: it.emoji } : {}),
          ...(it.clip ? { start_ms: it.clip.start, length_ms: it.clip.length } : {}),
        })),
        quality,
        title: title || "My stickers",
        author,
      }),
    );

  return (
    <section className="pack own">
      <div
        className={`card dropzone rise${dragOver ? " over" : ""}`}
        onDragOver={(e) => {
          if (e.dataTransfer.types.includes("Files")) {
            e.preventDefault();
            setDragOver(true);
          }
        }}
        onDragLeave={() => setDragOver(false)}
        onDrop={(e) => {
          setDragOver(false);
          if (e.dataTransfer.files.length) {
            e.preventDefault();
            add(e.dataTransfer.files);
          }
        }}
      >
        <input
          ref={picker}
          type="file"
          accept={ACCEPT}
          multiple
          hidden
          aria-label="Choose photos, GIFs or videos"
          onChange={(e) => {
            if (e.target.files) add(e.target.files);
            e.target.value = "";
          }}
        />

        {items.length === 0 ? (
          <div className="drop-empty">
            <Mascot art="mascot_empty" className="drop-mascot" />
            <h2>Your own stickers</h2>
            <p className="note">
              Photos, GIFs and videos. Drop them here, paste them, or choose them. Up to {MAX_PACK}{" "}
              in a pack; videos are cut to 10 seconds or less.
            </p>
            <div className="drop-actions">
              <button type="button" className="button" onClick={() => picker.current?.click()}>
                Choose files
              </button>
              <button type="button" className="button outlined" onClick={() => setWriting(true)}>
                Write a text sticker
              </button>
            </div>
          </div>
        ) : (
          <>
            <div className="tools">
              <h2>Your stickers</h2>
              <span className="picked" aria-live="polite">
                {ready.length} of {items.length} ready · up to {MAX_PACK}
              </span>
            </div>
            <ul className="grid own-grid">
              {items.map((it, i) => (
                <li
                  key={it.key}
                  draggable={!busy}
                  onDragStart={() => (dragFrom.current = i)}
                  onDragOver={(e) => {
                    if (dragFrom.current !== null) e.preventDefault();
                  }}
                  onDrop={(e) => {
                    if (dragFrom.current === null) return;
                    e.preventDefault();
                    e.stopPropagation();
                    move(dragFrom.current, i);
                    dragFrom.current = null;
                  }}
                  onDragEnd={() => (dragFrom.current = null)}
                >
                  <div className={`own-tile ${it.state}`}>
                    {it.video ? (
                      <video src={it.url} muted playsInline preload="metadata" />
                    ) : (
                      <img src={it.url} alt="" />
                    )}
                    {it.state === "uploading" || it.state === "waiting" ? (
                      <span className="tile-progress" aria-label="Uploading">
                        <span style={{ width: `${Math.round(it.progress * 100)}%` }} />
                      </span>
                    ) : null}
                    {it.upload?.kind === "animated" && (
                      <span className="badge" title={it.strip ? "Moving, made here" : "Moving picture"}>
                        {it.strip ? (it.words ? "▶ Aa" : "▶ ✎") : "GIF"}
                      </span>
                    )}
                    {it.clip && <span className="badge">{formatTime(it.clip.length)}</span>}
                    {it.words && !it.strip && <span className="badge">Aa</span>}
                    {it.state === "error" && (
                      <span className="tile-error" title={it.error}>
                        !
                      </span>
                    )}
                    <button type="button" className="tile-remove" disabled={busy}
                      aria-label={`Remove ${it.file.name}`} onClick={() => remove(it.key)}>
                      ×
                    </button>
                    {it.state === "ready" && !it.words && !it.edited &&
                      (it.upload?.kind === "still" || (it.upload?.kind === "animated" && !it.strip)) && (
                      <button type="button" className="tile-trim" disabled={busy} onClick={() => setEditing(it)}>
                        Edit
                      </button>
                    )}
                    {it.clip && it.state === "ready" && (
                      <button type="button" className="tile-trim" disabled={busy}
                        onClick={() => setTrimming(it)}>
                        Trim
                      </button>
                    )}
                  </div>
                </li>
              ))}
              {items.length < MAX_PACK && (
                <>
                  <li>
                    <button type="button" className="own-add" disabled={busy}
                      aria-label="Add more files" onClick={() => picker.current?.click()}>
                      +
                    </button>
                  </li>
                  <li>
                    <button type="button" className="own-add own-words" disabled={busy}
                      aria-label="Write a text sticker" onClick={() => setWriting(true)}>
                      Aa
                    </button>
                  </li>
                </>
              )}
            </ul>
            {items.some((it) => it.state === "error") && (
              <p className="note">
                {items.filter((it) => it.state === "error").map((it) => `${it.file.name}: ${it.error}`).join(" ")}
              </p>
            )}
          </>
        )}
        {full && <p className="note">A pack holds {MAX_PACK} stickers, so some files weren't added.</p>}
      </div>

      {items.length > 0 && (
        <>
          <PackOptions title={title} setTitle={setTitle} author={author} setAuthor={setAuthor}
            quality={quality} setQuality={setQuality} />

          <button type="button" className="primary" onClick={convert}
            disabled={busy || uploading || ready.length < MIN_PACK}>
            {busy
              ? "Converting…"
              : uploading
                ? "Uploading…"
                : `Make ${ready.length} sticker${ready.length === 1 ? "" : "s"}`}
          </button>
          {ready.length < MIN_PACK && !uploading && !busy && (
            <p className="note">Add at least {MIN_PACK}: WhatsApp needs 3 stickers in a pack.</p>
          )}
        </>
      )}

      <JobProgress job={job} title={title || "My stickers"} author={author} />

      {editing && (
        <Editor file={editing.file} onClose={() => setEditing(null)}
          moving={
            editing.upload && editing.upload.kind !== "still"
              ? { uploadId: editing.upload.id, clip: editing.clip }
              : undefined
          }
          onDone={(made) => replaceWith(editing.key, made)} />
      )}

      {writing && (
        <TextStudio room={MAX_PACK - items.length} onAdd={addMade} onClose={() => setWriting(false)}
          firstDays={reminderDays} />
      )}

      {trimming?.clip && (
        <TrimDialog
          url={trimming.url}
          durationMs={trimming.upload?.duration_ms ?? null}
          clip={trimming.clip}
          onClose={() => setTrimming(null)}
          onSave={(clip) => {
            update(trimming.key, { clip });
            setTrimming(null);
          }}
          onEdit={(clip) => {
            // keep the part chosen, then edit it frame by frame (the app's "Edit" in its trim dialog)
            update(trimming.key, { clip });
            setEditing({ ...trimming, clip });
            setTrimming(null);
          }}
        />
      )}
    </section>
  );
}
