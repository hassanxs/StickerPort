/**
 * My Packs: packs kept in this browser (IndexedDB), like the app's saved packs. Stickers are the
 * finished WebP files, so a pack can be downloaded again or sent to Telegram at any time.
 */

export type SavedSticker = {
  id: string;
  webp: Blob;
  emojis: string[];
};

export type SavedPack = {
  id: string;
  title: string;
  author: string;
  animated: boolean;
  stickers: SavedSticker[];
  /** The sticker whose first frame is the tray icon; the first sticker when unset. */
  trayId?: string;
  created: number;
  /** The Telegram pack it became, once sent. */
  telegram?: { link: string };
};

const DB = "stickerport";
const STORE = "packs";

export const newId = () =>
  typeof crypto !== "undefined" && "randomUUID" in crypto
    ? crypto.randomUUID()
    : `${Date.now().toString(36)}-${Math.random().toString(36).slice(2)}`;

function open(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const req = indexedDB.open(DB, 1);
    req.onupgradeneeded = () => req.result.createObjectStore(STORE, { keyPath: "id" });
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });
}

async function run<T>(mode: IDBTransactionMode, work: (s: IDBObjectStore) => IDBRequest<T>): Promise<T> {
  const db = await open();
  return new Promise<T>((resolve, reject) => {
    const tx = db.transaction(STORE, mode);
    const req = work(tx.objectStore(STORE));
    tx.oncomplete = () => {
      db.close();
      resolve(req.result);
    };
    tx.onerror = () => {
      db.close();
      reject(tx.error);
    };
  });
}

export const allPacks = async (): Promise<SavedPack[]> =>
  ((await run("readonly", (s) => s.getAll())) as SavedPack[]).sort((a, b) => b.created - a.created);

export const putPack = (pack: SavedPack) => run("readwrite", (s) => s.put(pack));

export const deletePack = (id: string) => run("readwrite", (s) => s.delete(id));

/** Tells open pages the packs changed (another tab, or a save from the converter). */
const channel = typeof BroadcastChannel !== "undefined" ? new BroadcastChannel("stickerport-packs") : null;
const listeners = new Set<() => void>();
channel?.addEventListener("message", () => listeners.forEach((l) => l()));

export function packsChanged() {
  listeners.forEach((l) => l());
  channel?.postMessage("changed");
}

export function onPacksChanged(listener: () => void): () => void {
  listeners.add(listener);
  return () => listeners.delete(listener);
}
