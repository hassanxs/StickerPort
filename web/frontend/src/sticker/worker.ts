/// <reference lib="webworker" />
/**
 * Draws text stickers in the background, so the page stays smooth while 24 frames of moving words
 * (and the PNG of all of them) are made. Same code as on the page (render.ts, animate.ts), drawing
 * on OffscreenCanvas with the worker's own copy of the fonts.
 */
import type { StickerLook } from "./look";
import { framesOf, makeStickers, stillOf } from "./make";
import { loadFont } from "./fonts";

type Ask =
  | { id: number; kind: "frames"; look: StickerLook }
  | { id: number; kind: "make"; look: StickerLook; names: string[] };

const scope = self as unknown as DedicatedWorkerGlobalScope & { fonts?: FontFaceSet };

scope.onmessage = async (e: MessageEvent<Ask>) => {
  const ask = e.data;
  try {
    if (!scope.fonts || typeof OffscreenCanvas === "undefined") throw new Error("unsupported");
    if (ask.kind === "frames") {
      await loadFont(ask.look.font);
      const drawn = ask.look.motion === "NONE" ? [stillOf(ask.look)] : framesOf(ask.look);
      const bitmaps = drawn.map((c) => (c as unknown as OffscreenCanvas).transferToImageBitmap());
      scope.postMessage({ id: ask.id, ok: true, frames: bitmaps }, bitmaps);
    } else {
      const made = await makeStickers(ask.look, ask.names);
      scope.postMessage({ id: ask.id, ok: true, made });
    }
  } catch (err) {
    scope.postMessage({ id: ask.id, ok: false, error: err instanceof Error ? err.message : "failed" });
  }
};
