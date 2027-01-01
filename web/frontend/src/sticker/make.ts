/**
 * Finished text stickers, ready to upload: a 512 px PNG for still words, or for moving ones every
 * frame stacked in one tall PNG (the server cuts it up and encodes it like any animation).
 * Port of StickerComposer.composeText: one sticker per name, the name on a line under the words.
 */
import { FRAME_COUNT, FRAME_MS, frames } from "./animate";
import { loadFont } from "./fonts";
import { withName, type StickerLook } from "./look";
import { canvas, compose, renderText, SIZE, toPng, toWebp, type Canvas } from "./render";
import { emojisForWords } from "./urdu";

export type Made = {
  file: File;
  /** The first frame, for the tile. */
  preview: Blob;
  strip?: { durations: number[] };
  name: string;
  /** Emojis from the words, for Telegram and My Packs. */
  emoji?: string;
};

const png = (c: Canvas) => toPng(c);

/** The still picture of look (with its frame), as the preview shows it. */
export const stillOf = (look: StickerLook): Canvas =>
  compose(renderText({ ...look, motion: "NONE" }), look);

/** Every frame of look's motion with its frame drawn around them. */
export const framesOf = (look: StickerLook): Canvas[] => frames(look, (c) => compose(c, look));

/** WebP can't be taller than this, so longer strips go as PNG. */
const WEBP_MAX_SIDE = 16383;
const STRIP_QUALITY = 0.9;

/**
 * Frames ready to upload, as small as they can be: frames the same as the one before are merged
 * into it (their times added, so nothing changes), and the strip goes as high-quality WebP where
 * the browser can make it (the finished sticker is lossy WebP anyway), else as PNG.
 */
export async function packStrip(frames: Canvas[], durations: number[]): Promise<{ blob: Blob; durations: number[] }> {
  const pixels = frames.map((f) => f.getContext("2d", { willReadFrequently: true })!.getImageData(0, 0, SIZE, SIZE).data);
  const same = (a: Uint8ClampedArray, b: Uint8ClampedArray) => {
    for (let i = 0; i < a.length; i++) if (a[i] !== b[i]) return false;
    return true;
  };
  const keep: number[] = [0];
  const times: number[] = [durations[0]];
  for (let i = 1; i < frames.length; i++) {
    if (same(pixels[i], pixels[keep[keep.length - 1]])) times[times.length - 1] += durations[i];
    else {
      keep.push(i);
      times.push(durations[i]);
    }
  }
  if (keep.length === 1) {
    // a moving sticker needs two frames: the one picture, shown twice
    keep.push(keep[0]);
    const half = Math.max(16, Math.round(times[0] / 2));
    times.splice(0, 1, half, Math.max(16, times[0] - half));
  }
  const strip = canvas(SIZE, SIZE * keep.length);
  const c = strip.getContext("2d")!;
  keep.forEach((k, i) => c.drawImage(frames[k], 0, i * SIZE));
  const webp = strip.height <= WEBP_MAX_SIDE ? await toWebp(strip, STRIP_QUALITY) : null;
  return { blob: webp ?? (await toPng(strip)), durations: times };
}

/** Lets the page draw (the "Drawing…" button, the preview) between pieces of heavy work. */
const breathe = () => new Promise<void>((r) => setTimeout(r, 0));

/** One sticker for look, or one for each of names. */
export async function makeStickers(look: StickerLook, names: string[]): Promise<Made[]> {
  await loadFont(look.font);
  const out: Made[] = [];
  for (const name of names.length ? names : [""]) {
    await breathe();
    const l = withName(look, name);
    const label = (l.caption.trim().split("\n")[0] || "words").slice(0, 24);
    if (l.motion === "NONE") {
      const still = await png(stillOf(l));
      out.push({
        file: new File([still], `${label}.png`, { type: "image/png" }),
        preview: still,
        name,
        emoji: emojisForWords(l.caption).join(""),
      });
      continue;
    }
    const all = framesOf(l);
    await breathe();
    const packed = await packStrip(all, Array<number>(FRAME_COUNT).fill(FRAME_MS));
    const preview = await png(all[0]);
    out.push({
      file: new File([packed.blob], `${label}.${packed.blob.type === "image/webp" ? "webp" : "png"}`, {
        type: packed.blob.type,
      }),
      preview,
      strip: { durations: packed.durations },
      name,
      emoji: emojisForWords(l.caption).join(""),
    });
  }
  return out;
}
