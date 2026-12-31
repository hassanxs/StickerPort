import { useEffect, useMemo, useRef, useState } from "react";
import Mascot from "./Mascot";
import {
  allPacks,
  deletePack,
  newId,
  onPacksChanged,
  packsChanged,
  putPack,
  type SavedPack,
  type SavedSticker,
} from "./packs/db";
import { MAX_PACK, packFiles, readWastickers } from "./packs/wastickers";
import { Tick } from "./PackView";
import TelegramSend from "./TelegramSend";

const TELEGRAM_MAX = 120;

/** Object URLs for blobs, let go when the blobs change or the view goes. */
function useUrls(blobs: Blob[]): string[] {
  const [urls, setUrls] = useState<string[]>([]);
  useEffect(() => {
    const made = blobs.map((b) => URL.createObjectURL(b));
    // object URLs are made and let go with the blobs they point at, outside React
    // eslint-disable-next-line react-hooks/set-state-in-effect
    setUrls(made);
    return () => made.forEach((u) => URL.revokeObjectURL(u));
  }, [blobs]);
  return urls;
}

function download(name: string, blob: Blob) {
  const a = document.createElement("a");
  a.href = URL.createObjectURL(blob);
  a.download = name;
  document.body.append(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(a.href), 30_000);
}

/** An undo bar for a few seconds after something is deleted, as in the app. */
type Undo = { message: string; undo: () => void };

/**
 * My Packs (the app's storage and pack screens): packs kept in this browser, to rename, give a tray
 * icon and emojis, reorder, merge, move or copy stickers between, delete with undo, download as
 * .wastickers, open from a .wastickers file, and send to Telegram.
 */
export default function MyPacks() {
  const [packs, setPacks] = useState<SavedPack[] | null>(null);
  const [openId, setOpenId] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [undo, setUndo] = useState<Undo | null>(null);
  const undoTimer = useRef<number | undefined>(undefined);
  const picker = useRef<HTMLInputElement>(null);

  const reload = () => allPacks().then(setPacks).catch(() => setPacks([]));
  useEffect(() => {
    reload();
    return onPacksChanged(reload);
  }, []);

  function offerUndo(u: Undo) {
    window.clearTimeout(undoTimer.current);
    setUndo(u);
    undoTimer.current = window.setTimeout(() => setUndo(null), 7000);
  }

  async function save(pack: SavedPack) {
    await putPack(pack);
    packsChanged();
  }

  async function removePack(pack: SavedPack) {
    await deletePack(pack.id);
    packsChanged();
    setOpenId(null);
    offerUndo({ message: `Deleted "${pack.title}".`, undo: () => void save(pack) });
  }

  async function openFiles(files: FileList | File[]) {
    setError(null);
    for (const f of files) {
      try {
        const pack = await readWastickers(f, f.name.replace(/\.(wastickers|zip)$/i, ""));
        await save(pack);
        setOpenId(pack.id);
      } catch (e) {
        setError(`${f.name}: ${e instanceof Error ? e.message : "This file can't be opened."}`);
      }
    }
  }

  const open = packs?.find((p) => p.id === openId) ?? null;

  return (
    <section
      className="pack mypacks"
      onDragOver={(e) => {
        if (e.dataTransfer.types.includes("Files")) e.preventDefault();
      }}
      onDrop={(e) => {
        if (e.dataTransfer.files.length) {
          e.preventDefault();
          void openFiles(e.dataTransfer.files);
        }
      }}
    >
      <input ref={picker} type="file" accept=".wastickers,.zip,application/zip" multiple hidden
        aria-label="Open a .wastickers file"
        onChange={(e) => {
          if (e.target.files) void openFiles(e.target.files);
          e.target.value = "";
        }} />

      {error && <p className="banner error" role="alert">{error}</p>}

      {open && packs ? (
        <PackDetail
          key={open.id}
          pack={open}
          others={packs.filter((p) => p.id !== open.id && p.animated === open.animated)}
          onBack={() => setOpenId(null)}
          onSave={save}
          onDelete={() => removePack(open)}
          offerUndo={offerUndo}
        />
      ) : packs === null ? (
        <div className="card skeleton"><div className="shimmer line wide" /><div className="shimmer line" /></div>
      ) : packs.length === 0 ? (
        <div className="card drop-empty rise">
          <Mascot art="mascot_empty" className="drop-mascot" />
          <h2>No packs yet</h2>
          <p className="note">
            Packs you convert or make are kept here, in this browser, to change and download again. You can
            also open a .wastickers file.
          </p>
          <button type="button" className="button outlined" onClick={() => picker.current?.click()}>
            Open a .wastickers file
          </button>
        </div>
      ) : (
        <div className="card rise">
          <div className="tools">
            <h2>My packs</h2>
            <button type="button" className="chip" onClick={() => picker.current?.click()}>
              Open .wastickers
            </button>
          </div>
          <ul className="pack-list">
            {packs.map((p) => (
              <li key={p.id}>
                <PackRow pack={p} onOpen={() => setOpenId(p.id)} />
              </li>
            ))}
          </ul>
          <p className="note">Kept in this browser only. Clearing the browser's data removes them.</p>
        </div>
      )}

      {undo && (
        <div className="undo-bar" role="status">
          <span>{undo.message}</span>
          <button type="button" className="link-button" onClick={() => {
            undo.undo();
            setUndo(null);
          }}>
            Undo
          </button>
        </div>
      )}
    </section>
  );
}

function PackRow({ pack, onOpen }: { pack: SavedPack; onOpen: () => void }) {
  const tray = pack.stickers.find((s) => s.id === pack.trayId) ?? pack.stickers[0];
  const blobs = useMemo(() => (tray ? [tray.webp] : []), [tray]);
  const [url] = useUrls(blobs);
  return (
    <button type="button" className="pack-row" onClick={onOpen}>
      {url ? <img src={url} alt="" width={56} height={56} /> : <span className="pack-row-empty" />}
      <span className="pack-row-text">
        <strong>{pack.title || "Stickers"}</strong>
        <span className="meta">
          {pack.stickers.length} sticker{pack.stickers.length === 1 ? "" : "s"} · {pack.animated ? "moving" : "still"}
          {pack.telegram ? " · on Telegram" : ""}
        </span>
      </span>
      <span aria-hidden="true">›</span>
    </button>
  );
}

function PackDetail(props: {
  pack: SavedPack;
  others: SavedPack[];
  onBack: () => void;
  onSave: (p: SavedPack) => Promise<void>;
  onDelete: () => void;
  offerUndo: (u: Undo) => void;
}) {
  const { pack } = props;
  const [title, setTitle] = useState(pack.title);
  const [author, setAuthor] = useState(pack.author);
  const [selected, setSelected] = useState<Set<string>>(new Set());
  const [focus, setFocus] = useState<string | null>(null);
  const [target, setTarget] = useState("");
  const [busy, setBusy] = useState(false);
  const dragFrom = useRef<number | null>(null);
  const blobs = useMemo(() => pack.stickers.map((s) => s.webp), [pack.stickers]);
  const urls = useUrls(blobs);
  const trayId = pack.trayId ?? pack.stickers[0]?.id;

  const save = (change: Partial<SavedPack>) => props.onSave({ ...pack, ...change });
  const focused = pack.stickers.find((s) => s.id === focus) ?? null;

  function move(from: number, to: number) {
    if (from === to) return;
    const list = [...pack.stickers];
    const [s] = list.splice(from, 1);
    list.splice(to, 0, s);
    void save({ stickers: list });
  }

  function toggle(id: string) {
    setSelected((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  }

  async function deleteSelected() {
    const before = pack;
    const keep = pack.stickers.filter((s) => !selected.has(s.id));
    await save({ stickers: keep });
    props.offerUndo({ message: `Deleted ${selected.size} sticker${selected.size === 1 ? "" : "s"}.`, undo: () => void props.onSave(before) });
    setSelected(new Set());
    setFocus(null);
  }

  /** Moves or copies the selected stickers into another pack (or a new one). */
  async function sendTo(copy: boolean) {
    const chosen = pack.stickers.filter((s) => selected.has(s.id));
    if (!chosen.length) return;
    const copies: SavedSticker[] = chosen.map((s) => ({ ...s, id: newId() }));
    const other = props.others.find((p) => p.id === target);
    if (other) await props.onSave({ ...other, stickers: [...other.stickers, ...copies] });
    else
      await props.onSave({
        id: newId(), title: `${pack.title} (part)`, author: pack.author, animated: pack.animated,
        stickers: copies, created: Date.now(),
      }); // prettier-ignore
    if (!copy) await save({ stickers: pack.stickers.filter((s) => !selected.has(s.id)) });
    setSelected(new Set());
  }

  async function mergeInto() {
    const other = props.others.find((p) => p.id === target);
    if (!other) return;
    await props.onSave({ ...other, stickers: [...other.stickers, ...pack.stickers.map((s) => ({ ...s, id: newId() }))] });
    props.onDelete();
  }

  async function downloadAll() {
    setBusy(true);
    try {
      for (const f of await packFiles({ ...pack, title: title || pack.title, author })) download(f.name, f.blob);
    } finally {
      setBusy(false);
    }
  }

  const count = pack.stickers.length;
  const parts = count >= 3 ? Math.ceil(count / MAX_PACK) : 0;

  return (
    <>
      <div className="card rise">
        <div className="tools">
          <button type="button" className="chip" onClick={props.onBack}>‹ My packs</button>
          <span className="picked">{count} sticker{count === 1 ? "" : "s"} · {pack.animated ? "moving" : "still"}</span>
        </div>
        <div className="options flat">
          <label>
            Pack name
            <input value={title} maxLength={128} onChange={(e) => setTitle(e.target.value)}
              onBlur={() => title.trim() && title !== pack.title && void save({ title: title.trim() })} />
          </label>
          <label>
            Author
            <input value={author} maxLength={128} placeholder="StickerPort" onChange={(e) => setAuthor(e.target.value)}
              onBlur={() => author !== pack.author && void save({ author })} />
          </label>
        </div>

        <p className="note">Tap a sticker to pick it. Drag to change the order.</p>
        <ul className="grid">
          {pack.stickers.map((s, i) => (
            <li key={s.id} draggable
              onDragStart={() => (dragFrom.current = i)}
              onDragOver={(e) => dragFrom.current !== null && e.preventDefault()}
              onDrop={(e) => {
                e.preventDefault();
                if (dragFrom.current !== null) move(dragFrom.current, i);
                dragFrom.current = null;
              }}>
              <button type="button" className="sticker" aria-pressed={selected.has(s.id)}
                aria-label={`Sticker ${i + 1}`}
                onClick={() => {
                  toggle(s.id);
                  setFocus(s.id);
                }}>
                <img src={urls[i]} alt="" loading="lazy" />
                {s.id === trayId && <span className="badge">Tray</span>}
                {s.emojis.length > 0 && <span className="sticker-emoji">{s.emojis.join("")}</span>}
                <Tick />
              </button>
            </li>
          ))}
        </ul>

        {focused && (
          <div className="sticker-tools">
            <label className="field">
              Emojis for this sticker
              <input value={focused.emojis.join("")} maxLength={12} placeholder="😀"
                onChange={(e) => {
                  const emojis = [...e.target.value.matchAll(/\p{Extended_Pictographic}(?:\uFE0F|\u200D\p{Extended_Pictographic})*/gu)]
                    .map((m) => m[0]).slice(0, 3);
                  void save({ stickers: pack.stickers.map((x) => (x.id === focused.id ? { ...x, emojis } : x)) });
                }} />
            </label>
            <button type="button" className="chip" disabled={focused.id === trayId} onClick={() => void save({ trayId: focused.id })}>
              Use as tray icon
            </button>
          </div>
        )}

        {selected.size > 0 && (
          <div className="selection-bar">
            <span>{selected.size} picked</span>
            <button type="button" className="chip" onClick={deleteSelected}>Delete</button>
            <select value={target} onChange={(e) => setTarget(e.target.value)} aria-label="Pack to move or copy to">
              <option value="">A new pack</option>
              {props.others.map((p) => <option key={p.id} value={p.id}>{p.title}</option>)}
            </select>
            <button type="button" className="chip" onClick={() => sendTo(false)}>Move</button>
            <button type="button" className="chip" onClick={() => sendTo(true)}>Copy</button>
          </div>
        )}
      </div>

      <div className="card rise pack-actions">
        <button type="button" className="button" disabled={busy || count < 3} onClick={downloadAll}>
          {parts > 1 ? `Download ${parts} .wastickers files` : "Download .wastickers"}
        </button>
        {count < 3 && <p className="note">WhatsApp needs at least 3 stickers in a pack.</p>}
        {props.others.length > 0 && (
          <div className="row">
            <select value={target} onChange={(e) => setTarget(e.target.value)} aria-label="Pack to merge into">
              <option value="">Merge into…</option>
              {props.others.map((p) => <option key={p.id} value={p.id}>{p.title}</option>)}
            </select>
            <button type="button" className="chip" disabled={!target} onClick={mergeInto}>Merge</button>
          </div>
        )}
        <button type="button" className="chip danger" onClick={props.onDelete}>Delete pack</button>
      </div>

      {count > 0 && count <= TELEGRAM_MAX && (
        <TelegramSend pack={pack} onSent={(link) => void save({ telegram: { link } })} />
      )}
    </>
  );
}
