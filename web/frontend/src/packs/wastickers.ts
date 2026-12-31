/**
 * .wastickers files, read and written in the browser, in the layout the app's WastickersArchive and
 * the server use: title.txt, author.txt, cover.png (96 px tray) and sticker_NN.webp.
 */
import { newId, type SavedPack, type SavedSticker } from "./db";
import { readZip, writeZip, type ZipEntry } from "./zip";

export const MIN_PACK = 3;
export const MAX_PACK = 30;
const TRAY = 96;
const TRAY_MAX = 50 * 1024;

/** Packs of 3..30; a last pack of 1 or 2 borrows from the one before (31 -> 28+3), as in the app. */
export function partition<T>(items: T[]): T[][] {
  if (items.length < MIN_PACK) return [];
  const chunks: T[][] = [];
  for (let i = 0; i < items.length; i += MAX_PACK) chunks.push(items.slice(i, i + MAX_PACK));
  const last = chunks[chunks.length - 1];
  if (chunks.length > 1 && last.length < MIN_PACK) {
    const borrow = MIN_PACK - last.length;
    const before = chunks[chunks.length - 2];
    chunks[chunks.length - 1] = [...before.slice(-borrow), ...last];
    chunks[chunks.length - 2] = before.slice(0, -borrow);
  }
  return chunks;
}

/** The tray icon: the sticker's first frame at 96 px, a PNG under 50 KB. */
export async function trayOf(webp: Blob): Promise<Blob> {
  const img = await createImageBitmap(webp);
  const c = document.createElement("canvas");
  c.width = TRAY;
  c.height = TRAY;
  const ctx = c.getContext("2d")!;
  ctx.imageSmoothingQuality = "high";
  ctx.drawImage(img, 0, 0, TRAY, TRAY);
  img.close();
  let size = TRAY;
  for (;;) {
    const blob = await new Promise<Blob>((ok) => c.toBlob((b) => ok(b!), "image/png"));
    if (blob.size <= TRAY_MAX || size <= 48) return blob;
    // very busy pictures: draw smaller and scale up, which leaves fewer colours to store
    size -= 16;
    const small = document.createElement("canvas");
    small.width = size;
    small.height = size;
    small.getContext("2d")!.drawImage(c, 0, 0, size, size);
    ctx.clearRect(0, 0, TRAY, TRAY);
    ctx.drawImage(small, 0, 0, TRAY, TRAY);
  }
}

const bytes = async (b: Blob) => new Uint8Array(await b.arrayBuffer());
/** A download name that works on every system (no path or control characters). */
const safeName = (t: string) =>
  [...t].filter((c) => c.charCodeAt(0) >= 32 && !'\\/:*?"<>|'.includes(c)).join("").trim().slice(0, 60) ||
  "stickers";

/** One .wastickers file per pack of up to 30, named like the server's. */
export async function packFiles(pack: SavedPack): Promise<{ name: string; blob: Blob }[]> {
  const parts = partition(pack.stickers);
  const tray = pack.stickers.find((s) => s.id === pack.trayId) ?? pack.stickers[0];
  const cover = await bytes(await trayOf(tray.webp));
  const out: { name: string; blob: Blob }[] = [];
  for (let n = 0; n < parts.length; n++) {
    const part = parts[n];
    const title = parts.length > 1 ? `${pack.title} (${n + 1}/${parts.length})` : pack.title;
    const width = Math.max(String(part.length).length, 2);
    const enc = new TextEncoder();
    const entries: ZipEntry[] = [
      { name: "title.txt", data: enc.encode(title.slice(0, 128)) },
      { name: "author.txt", data: enc.encode((pack.author || "StickerPort").slice(0, 128)) },
      { name: "cover.png", data: cover },
    ];
    for (let i = 0; i < part.length; i++) {
      entries.push({ name: `sticker_${String(i + 1).padStart(width, "0")}.webp`, data: await bytes(part[i].webp) });
    }
    const suffix = parts.length > 1 ? ` ${n + 1}` : "";
    out.push({ name: `${safeName(pack.title)}${suffix}.wastickers`, blob: writeZip(entries) });
  }
  return out;
}

/** Whether a WebP moves: an animated WebP has the ANIM flag in its VP8X header. */
export async function isAnimatedWebp(b: Blob): Promise<boolean> {
  const head = new Uint8Array(await b.slice(0, 21).arrayBuffer());
  const tag = String.fromCharCode(...head.slice(12, 16));
  return tag === "VP8X" && (head[20] & 0x02) !== 0;
}

/** A pack from a .wastickers file (or a ZIP of WebP stickers). */
export async function readWastickers(file: Blob, fallbackTitle: string): Promise<SavedPack> {
  const entries = await readZip(file);
  const text = (n: string) => {
    const e = entries.find((x) => x.name.split("/").pop()?.toLowerCase() === n);
    return e ? new TextDecoder().decode(e.data).trim() : "";
  };
  const webps = entries
    .filter((e) => /\.webp$/i.test(e.name))
    .sort((a, b) => a.name.localeCompare(b.name, undefined, { numeric: true }));
  if (!webps.length) throw new Error("There are no stickers in this file.");
  const stickers: SavedSticker[] = webps.slice(0, 120).map((e) => ({
    id: newId(),
    webp: new Blob([e.data as BlobPart], { type: "image/webp" }),
    emojis: [],
  }));
  const animated = await isAnimatedWebp(stickers[0].webp);
  return {
    id: newId(),
    title: text("title.txt").slice(0, 128) || fallbackTitle,
    author: text("author.txt").slice(0, 128),
    animated,
    stickers,
    created: Date.now(),
  };
}
