/**
 * Finished text stickers, ready to upload: a 512 px PNG for still words, or for moving ones every
 * frame stacked in one tall PNG (the server cuts it up and encodes it like any animation).
 * Port of StickerComposer.composeText: one sticker per name, the name on a line under the words.
 */
import { FRAME_COUNT, FRAME_MS, frames } from "./animate";
import { loadFont } from "./fonts";
import { withName, type StickerLook } from "./look";
import { canvas, compose, renderText, SIZE, type Canvas } from "./render";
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

const png = (c: Canvas) =>
  new Promise<Blob>((resolve, reject) =>
    c.toBlob((b) => (b ? resolve(b) : reject(new Error("The sticker couldn't be drawn."))), "image/png"),
  );

/** The still picture of look (with its frame), as the preview shows it. */
export const stillOf = (look: StickerLook): Canvas =>
  compose(renderText({ ...look, motion: "NONE" }), look);

/** Every frame of look's motion with its frame drawn around them. */
export const framesOf = (look: StickerLook): Canvas[] => frames(look, (c) => compose(c, look));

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
    const strip = canvas(SIZE, SIZE * all.length);
    const c = strip.getContext("2d")!;
    all.forEach((f, i) => c.drawImage(f, 0, i * SIZE));
    const [blob, preview] = await Promise.all([png(strip), png(all[0])]);
    out.push({
      file: new File([blob], `${label}.png`, { type: "image/png" }),
      preview,
      strip: { durations: Array<number>(FRAME_COUNT).fill(FRAME_MS) },
      name,
      emoji: emojisForWords(l.caption).join(""),
    });
  }
  return out;
}
