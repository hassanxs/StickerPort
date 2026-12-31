/**
 * What a text sticker looks like. Port of the app's ui/editor/StickerLook.kt, StickerFrame.kt and
 * Occasions.kt: the same fonts, colours, motions, frames and occasion stickers, by the same names,
 * so a style saved in one can be read by the other.
 */

export type FontKey =
  | "BOLD" | "MEME" | "COMIC" | "CARTOON" | "ROUNDED" | "TALL" | "SIGN" | "MARKER" | "BRUSH"
  | "RETRO" | "CLASSIC" | "NARROW" | "TYPEWRITER" | "PLAYFUL" | "SCRIPT"
  | "NASTALIQ" | "GULZAR" | "NASKH" | "RUQAA" | "KUFI" | "HEAVY" | "LIVELY" | "HEADLINE" | "PLAIN";

export type StickerFont = {
  key: FontKey;
  label: string;
  /** The CSS family the font is registered under (see fonts.ts). */
  family: string;
  weight: number;
  isUrdu: boolean;
};

const f = (key: FontKey, label: string, family: string, weight = 400, isUrdu = false): StickerFont => ({
  key, label, family, weight, isUrdu,
});

/** In the app's order: Android's own families first (here the same fonts, bundled), then the rest. */
export const FONTS: StickerFont[] = [
  f("BOLD", "Bold", "sp-roboto-black", 900),
  f("MEME", "Meme", "sp-anton"),
  f("COMIC", "Comic", "sp-bangers"),
  f("CARTOON", "Cartoon", "sp-luckiest"),
  f("ROUNDED", "Rounded", "sp-fredoka", 700),
  f("TALL", "Tall", "sp-bebas"),
  f("SIGN", "Sign", "sp-bungee"),
  f("MARKER", "Marker", "sp-marker"),
  f("BRUSH", "Brush", "sp-pacifico"),
  f("RETRO", "Retro", "sp-lobster"),
  f("CLASSIC", "Classic", "sp-noto-serif", 700),
  f("NARROW", "Narrow", "sp-roboto-condensed", 700),
  f("TYPEWRITER", "Typewriter", "sp-mono", 700),
  f("PLAYFUL", "Playful", "sp-coming-soon", 700),
  f("SCRIPT", "Script", "sp-dancing", 700),
  f("NASTALIQ", "نستعلیق", "sp-nastaliq", 700, true),
  f("GULZAR", "گلزار", "sp-gulzar", 400, true),
  f("NASKH", "نسخ", "sp-lateef", 400, true),
  f("RUQAA", "رقعہ", "sp-ruqaa", 400, true),
  f("KUFI", "کوفی", "sp-kufi", 700, true),
  f("HEAVY", "موٹا", "sp-lalezar", 400, true),
  f("LIVELY", "شوخ", "sp-marhey", 700, true),
  f("HEADLINE", "سرخی", "sp-rakkas", 400, true),
  f("PLAIN", "سادہ", "sp-vazirmatn", 800, true),
]; // prettier-ignore

export const fontOf = (key: FontKey): StickerFont => FONTS.find((x) => x.key === key) ?? FONTS[0];

/** Urdu, Arabic or Persian letters: the editor then moves to an Urdu font. */
export const hasUrduLetters = (text: string) => /\p{Script=Arabic}/u.test(text);

export type Motion =
  | "NONE" | "BOUNCE" | "WIGGLE" | "POP" | "TYPING" | "SLIDE" | "DROP" | "HEARTBEAT" | "SWING"
  | "JELLY" | "WAVE" | "SHAKE" | "FLIP" | "NEON" | "COLOURS"; // prettier-ignore

export const MOTIONS: { key: Motion; label: string }[] = [
  { key: "NONE", label: "Still" },
  { key: "BOUNCE", label: "Bounce" },
  { key: "WIGGLE", label: "Wiggle" },
  { key: "POP", label: "Pop in" },
  { key: "TYPING", label: "Typing" },
  { key: "SLIDE", label: "Slide in" },
  { key: "DROP", label: "Drop" },
  { key: "HEARTBEAT", label: "Heartbeat" },
  { key: "SWING", label: "Swing" },
  { key: "JELLY", label: "Jelly" },
  { key: "WAVE", label: "Wave" },
  { key: "SHAKE", label: "Shake" },
  { key: "FLIP", label: "Flip" },
  { key: "NEON", label: "Neon" },
  { key: "COLOURS", label: "Colours" },
];

/** Colours are ARGB numbers in the app; here they are "#rrggbb" strings. */
export const GOLD = "#f5c518";
export const PAKISTAN_GREEN = "#01411c";
export const PINK = "#ff5fa2";
export const WHITE = "#ffffff";

export const COLORS = [
  WHITE, "#000000", "#ffd60a", GOLD, "#ff8a00", "#ff3b30", PINK, "#8b5cf6", "#2f80ed", "#00bfa5",
  "#34c759", PAKISTAN_GREEN,
]; // prettier-ignore

/** The colours the Colours motion runs through. */
export const RAINBOW = [COLORS[5], COLORS[4], COLORS[2], COLORS[10], COLORS[9], COLORS[8], COLORS[7], COLORS[6]];

const DARK_EDGE = "#231a4a";

/** Android's Color.luminance: relative luminance of sRGB. */
export function luminance(hex: string): number {
  const n = parseInt(hex.slice(1), 16);
  const lin = (c: number) => {
    const v = c / 255;
    return v <= 0.04045 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4;
  };
  return 0.2126 * lin((n >> 16) & 255) + 0.7152 * lin((n >> 8) & 255) + 0.0722 * lin(n & 255);
}

/** The edge drawn around words: dark around light colours, white around dark ones. */
export const edgeFor = (color: string) => (luminance(color) > 0.5 ? DARK_EDGE : WHITE);

export type Box = { left: number; top: number; right: number; bottom: number };
export type Ornament = { emoji: string; x: number; y: number; size: number; angle?: number };
export type FrameKey =
  | "NONE" | "CARD" | "ROUND" | "MOON" | "MOSQUE" | "STARS" | "HEARTS" | "FLOWERS" | "FLAG" | "PARTY";

export type StickerFrame = {
  key: FrameKey;
  label: string;
  box: Box;
  shape: "NONE" | "CARD" | "ROUND";
  ornaments: Ornament[];
};

const box = (left: number, top: number, right: number, bottom: number): Box => ({ left, top, right, bottom });
const o = (emoji: string, x: number, y: number, size: number, angle = 0): Ornament => ({ emoji, x, y, size, angle });

export const FRAMES: StickerFrame[] = [
  { key: "NONE", label: "No frame", box: box(0, 0, 512, 512), shape: "NONE", ornaments: [] },
  { key: "CARD", label: "Card", box: box(44, 44, 468, 468), shape: "CARD", ornaments: [] },
  { key: "ROUND", label: "Round", box: box(70, 120, 442, 392), shape: "ROUND", ornaments: [] },
  { key: "MOON", label: "🌙 Moon", box: box(36, 156, 476, 492), shape: "NONE",
    ornaments: [o("🌙", 92, 90, 124, -20), o("⭐", 420, 66, 56), o("✨", 454, 146, 46)] },
  { key: "MOSQUE", label: "🕌 Mosque", box: box(36, 176, 476, 492), shape: "NONE",
    ornaments: [o("🕌", 256, 92, 140), o("✨", 102, 66, 46), o("✨", 410, 66, 46)] },
  { key: "STARS", label: "✨ Stars", box: box(48, 104, 464, 408), shape: "NONE",
    ornaments: [o("⭐", 58, 56, 58, -15), o("✨", 454, 58, 58), o("✨", 58, 456, 58), o("⭐", 454, 456, 58, 15)] },
  { key: "HEARTS", label: "❤️ Hearts", box: box(40, 112, 472, 400), shape: "NONE",
    ornaments: [o("❤️", 64, 64, 70, -20), o("💕", 446, 66, 66, 15), o("💍", 70, 448, 64, -10), o("❤️", 448, 450, 56, 15)] },
  { key: "FLOWERS", label: "🌹 Flowers", box: box(40, 112, 472, 400), shape: "NONE",
    ornaments: [o("🌸", 62, 62, 64), o("🌹", 448, 64, 70, 20), o("🌹", 64, 448, 70, -20), o("🌸", 450, 450, 64)] },
  { key: "FLAG", label: "🇵🇰 Flag", box: box(36, 156, 476, 492), shape: "NONE",
    ornaments: [o("🇵🇰", 100, 84, 100, -12), o("🇵🇰", 412, 84, 100, 12)] },
  { key: "PARTY", label: "🎉 Party", box: box(36, 156, 476, 492), shape: "NONE",
    ornaments: [o("🎉", 86, 84, 100, -15), o("🎊", 426, 84, 100, 15)] },
]; // prettier-ignore

export const frameOf = (key: FrameKey): StickerFrame => FRAMES.find((x) => x.key === key) ?? FRAMES[0];

/** What the editor puts on a sticker besides the picture (the app's StickerLook). */
export type StickerLook = {
  outline: boolean;
  outlineColor: string;
  caption: string;
  captionOnTop: boolean;
  /** The top line of meme text on a picture; caption is then the bottom line. */
  topCaption: string;
  font: FontKey;
  textColor: string;
  motion: Motion;
  frame: FrameKey;
  frameColor: string;
};

export const DEFAULT_LOOK: StickerLook = {
  outline: false,
  outlineColor: WHITE,
  caption: "",
  captionOnTop: false,
  topCaption: "",
  font: "BOLD",
  textColor: WHITE,
  motion: "NONE",
  frame: "NONE",
  frameColor: PAKISTAN_GREEN,
};

/** look with name on a line of its own under the words. */
export const withName = (look: StickerLook, name: string): StickerLook =>
  name.trim() ? { ...look, caption: `${look.caption.trimEnd()}\n${name.trim()}` } : look;

/** Names typed for a text sticker: each gets its own copy of the sticker (the app's StickerNames). */
export const NAMES_MAX = 30;
const NAME_MAX_LENGTH = 24;

export function parseNames(typed: string): string[] {
  const seen = new Set<string>();
  const out: string[] = [];
  for (const raw of typed.split(/[,،\n;]/)) {
    const name = [...raw.trim()].slice(0, NAME_MAX_LENGTH).join("").trim();
    if (name && !seen.has(name)) {
      seen.add(name);
      out.push(name);
    }
    if (out.length >= NAMES_MAX) break;
  }
  return out;
}

export type OccasionDay =
  | "EID" | "EID_ADHA" | "CHAAND_RAAT" | "JUMMA" | "RAMADAN" | "SHAADI" | "PAKISTAN" | "AZADI" | "BIRTHDAY";

export const OCCASION_LABELS: Record<OccasionDay, string> = {
  EID: "Eid Mubarak", EID_ADHA: "Eid ul Adha Mubarak", CHAAND_RAAT: "Chaand Raat Mubarak",
  JUMMA: "Jumma Mubarak", RAMADAN: "Ramadan Kareem", SHAADI: "Shaadi Mubarak",
  PAKISTAN: "Pakistan Zindabad", AZADI: "Jashn-e-Azadi Mubarak", BIRTHDAY: "Happy Birthday",
}; // prettier-ignore

export type Occasion = {
  day: OccasionDay;
  words: string;
  font: FontKey;
  color: string;
  frame: FrameKey;
  motion: Motion;
  frameColor: string;
};

const oc = (day: OccasionDay, words: string, font: FontKey, color: string, frame: FrameKey,
  motion: Motion = "NONE"): Occasion => ({ day, words, font, color, frame, motion, frameColor: PAKISTAN_GREEN });

export const OCCASIONS: Occasion[] = [
  oc("EID", "عید مبارک", "NASTALIQ", GOLD, "MOON", "POP"),
  oc("EID", "Eid Mubarak", "RETRO", GOLD, "MOON", "SWING"),
  oc("EID_ADHA", "عید الاضحیٰ مبارک", "NASTALIQ", WHITE, "CARD", "POP"),
  oc("CHAAND_RAAT", "چاند رات مبارک", "NASTALIQ", GOLD, "STARS", "NEON"),
  oc("JUMMA", "جمعہ مبارک", "NASTALIQ", COLORS[10], "MOSQUE"),
  oc("JUMMA", "Jumma Mubarak", "BRUSH", COLORS[9], "MOSQUE", "WAVE"),
  oc("RAMADAN", "رمضان کریم", "RUQAA", GOLD, "MOON", "NEON"),
  oc("RAMADAN", "Ramadan Kareem", "RETRO", GOLD, "STARS", "TYPING"),
  oc("SHAADI", "شادی مبارک", "NASTALIQ", PINK, "HEARTS", "HEARTBEAT"),
  oc("SHAADI", "Shaadi Mubarak", "BRUSH", PINK, "FLOWERS", "HEARTBEAT"),
  oc("PAKISTAN", "پاکستان زندہ باد", "NASTALIQ", WHITE, "ROUND", "WAVE"),
  oc("PAKISTAN", "Happy Pakistan Day", "CARTOON", PAKISTAN_GREEN, "FLAG", "BOUNCE"),
  oc("AZADI", "جشنِ آزادی مبارک", "NASTALIQ", PAKISTAN_GREEN, "FLAG", "FLIP"),
  oc("BIRTHDAY", "سالگرہ مبارک", "LIVELY", COLORS[4], "PARTY", "BOUNCE"),
  oc("BIRTHDAY", "Happy Birthday", "CARTOON", COLORS[4], "PARTY", "JELLY"),
]; // prettier-ignore

/** The occasion's look; names go under the words separately (see withName). */
export const occasionLook = (x: Occasion): StickerLook => ({
  ...DEFAULT_LOOK,
  outline: frameOf(x.frame).shape === "NONE",
  outlineColor: WHITE,
  caption: x.words,
  font: x.font,
  textColor: x.color,
  motion: x.motion,
  frame: x.frame,
  frameColor: x.frameColor,
});
