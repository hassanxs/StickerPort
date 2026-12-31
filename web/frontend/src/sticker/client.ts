/**
 * The page's side of the drawing worker. Previews and finished stickers are drawn there; if the
 * browser can't (no OffscreenCanvas or fonts in workers, or the worker fails), the same code runs
 * on the page instead, as before.
 */
import { loadFont } from "./fonts";
import type { StickerLook } from "./look";
import { framesOf, makeStickers, stillOf, type Made } from "./make";

type Reply = { id: number; ok: boolean; frames?: ImageBitmap[]; made?: Made[]; error?: string };

let worker: Worker | null | undefined;
let next = 1;
const waiting = new Map<number, (r: Reply) => void>();

function theWorker(): Worker | null {
  if (worker !== undefined) return worker;
  try {
    worker =
      typeof Worker !== "undefined" && typeof OffscreenCanvas !== "undefined"
        ? new Worker(new URL("./worker.ts", import.meta.url), { type: "module" })
        : null;
  } catch {
    worker = null;
  }
  worker?.addEventListener("message", (e: MessageEvent<Reply>) => {
    waiting.get(e.data.id)?.(e.data);
    waiting.delete(e.data.id);
  });
  worker?.addEventListener("error", () => {
    // a worker that can't start: everything from now on is drawn on the page
    worker = null;
    waiting.forEach((done, id) => done({ id, ok: false, error: "worker" }));
    waiting.clear();
  });
  return worker;
}

function ask(message: Record<string, unknown>): Promise<Reply> | null {
  const w = theWorker();
  if (!w) return null;
  const id = next++;
  return new Promise((resolve) => {
    waiting.set(id, resolve);
    w.postMessage({ ...message, id });
  });
}

/** The frames of look to show (one for still words), drawn in the background. */
export async function previewFrames(look: StickerLook): Promise<CanvasImageSource[]> {
  const reply = await ask({ kind: "frames", look });
  if (reply?.ok && reply.frames) return reply.frames;
  await loadFont(look.font);
  return look.motion === "NONE" ? [stillOf(look)] : framesOf(look);
}

/** The finished stickers for look (one per name), drawn in the background. */
export async function makeInBackground(look: StickerLook, names: string[]): Promise<Made[]> {
  const reply = await ask({ kind: "make", look, names });
  if (reply?.ok && reply.made) return reply.made;
  return makeStickers(look, names);
}
