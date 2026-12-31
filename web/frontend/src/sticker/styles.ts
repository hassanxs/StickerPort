/**
 * Saved styles: a sticker's look without its words, kept to use again. Port of the app's
 * ui/editor/SavedStyles.kt, kept in this browser (localStorage), at most 12, same JSON fields.
 */
import {
  fontOf,
  FONTS,
  FRAMES,
  hasUrduLetters,
  MOTIONS,
  type FontKey,
  type FrameKey,
  type Motion,
  type StickerLook,
} from "./look";

export type SavedStyle = {
  name: string;
  font: FontKey;
  textColor: string;
  outline: boolean;
  outlineColor: string;
  motion: Motion;
  frame: FrameKey;
  frameColor: string;
};

export const MAX_STYLES = 12;
const KEY = "stickerport.styles";

export const styleOf = (name: string, look: StickerLook): SavedStyle => ({
  name,
  font: look.font,
  textColor: look.textColor,
  outline: look.outline,
  outlineColor: look.outlineColor,
  motion: look.motion,
  frame: look.frame,
  frameColor: look.frameColor,
});

/**
 * look in this style, keeping its words. The font changes only when it suits the words' script,
 * so an Urdu style keeps English words readable and the other way round.
 */
export function applyStyle(style: SavedStyle, look: StickerLook): StickerLook {
  const words = look.caption + look.topCaption;
  const fits = !words.trim() || fontOf(style.font).isUrdu === hasUrduLetters(words);
  return {
    ...look,
    font: fits ? style.font : look.font,
    textColor: style.textColor,
    outline: style.outline,
    outlineColor: style.outlineColor,
    motion: style.motion,
    frame: style.frame,
    frameColor: style.frameColor,
  };
}

const isColor = (v: unknown): v is string => typeof v === "string" && /^#[0-9a-f]{6}$/i.test(v);

/** Null when json is not a style this version knows (a font or frame that went away, say). */
function fromJson(j: Record<string, unknown>): SavedStyle | null {
  const ok =
    typeof j.name === "string" &&
    FONTS.some((f) => f.key === j.font) &&
    MOTIONS.some((m) => m.key === j.motion) &&
    FRAMES.some((f) => f.key === j.frame) &&
    isColor(j.textColor) && isColor(j.outlineColor) && isColor(j.frameColor) &&
    typeof j.outline === "boolean"; // prettier-ignore
  return ok ? (j as unknown as SavedStyle) : null;
}

export function loadStyles(): SavedStyle[] {
  try {
    const raw = JSON.parse(localStorage.getItem(KEY) ?? "[]");
    return Array.isArray(raw) ? raw.map(fromJson).filter((s): s is SavedStyle => s !== null) : [];
  } catch {
    return [];
  }
}

function write(styles: SavedStyle[]) {
  try {
    localStorage.setItem(KEY, JSON.stringify(styles));
  } catch {
    // private mode or full storage: styles just aren't kept
  }
}

/** Keeps style, newest last; one with the same name is replaced. False when there is no room. */
export function addStyle(style: SavedStyle): boolean {
  const others = loadStyles().filter((s) => s.name !== style.name);
  if (others.length >= MAX_STYLES) return false;
  write([...others, style]);
  return true;
}

export const removeStyle = (name: string) => write(loadStyles().filter((s) => s.name !== name));
