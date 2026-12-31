/**
 * Roman Urdu to Urdu script, and emojis from words. Ports of the app's data/urdu/RomanUrdu.kt and
 * data/emoji/EmojiWords.kt, with the same word lists (src/wordlists, made by scripts/port_data.py).
 */
import { WORDS as EMOJI_WORDS } from "../wordlists/emojiWords";
import { ENGLISH_TOO, LIST } from "../wordlists/romanUrduWords";

const words = new Map<string, string>();
for (const line of LIST) {
  const [urdu, ...romans] = line.split(" ");
  for (const r of romans) if (!words.has(r.toLowerCase())) words.set(r.toLowerCase(), urdu.replace(/_/g, " "));
}

const LATIN_WORD = /[A-Za-z]+/g;
const PUNCTUATION: Record<string, string> = { "?": "؟", ",": "،", ";": "؛" };

/** True when most Latin words are Roman Urdu, and at least one could not be English. */
export function looksRomanUrdu(text: string): boolean {
  const found = (text.match(LATIN_WORD) ?? []).map((w) => w.toLowerCase());
  if (!found.length) return false;
  const known = found.filter((w) => words.has(w));
  const telling = known.filter((w) => !ENGLISH_TOO.has(w)).length;
  return telling >= 1 && known.length * 2 >= found.length;
}

/** text with every Latin word in Urdu script, and ? , ; as ؟ ، ؛. Everything else stays. */
export function romanToUrdu(text: string): string {
  const urdu = text.replace(LATIN_WORD, (m) => words.get(m.toLowerCase()) ?? spell(m.toLowerCase()));
  return [...urdu].map((c) => PUNCTUATION[c] ?? c).join("");
}

type Spelling = { start: string; middle: string; end: string };
const sp = (start: string, middle: string, end: string): Spelling => ({ start, middle, end });

const VOWELS: Record<string, Spelling> = {
  aa: sp("آ", "ا", "ا"), ai: sp("اے", "ی", "ے"), ay: sp("اے", "ی", "ے"), au: sp("او", "و", "و"),
  aw: sp("او", "و", "و"), ee: sp("ای", "ی", "ی"), ii: sp("ای", "ی", "ی"), ei: sp("ای", "ی", "ی"),
  oo: sp("او", "و", "و"), uu: sp("او", "و", "و"), a: sp("ا", "", "ا"), i: sp("ا", "", "ی"),
  u: sp("ا", "", "و"), e: sp("ا", "ی", "ے"), o: sp("او", "و", "و"),
}; // prettier-ignore

const LONG_VOWELS = new Set(["ا", "ی", "و", "ے"]);

const DIGRAPHS: Record<string, string> = {
  kh: "خ", gh: "غ", sh: "ش", ch: "چ", zh: "ژ", th: "تھ", ph: "پھ", bh: "بھ", dh: "دھ", jh: "جھ",
};

const CONSONANTS: Record<string, string> = {
  b: "ب", p: "پ", t: "ت", j: "ج", d: "د", r: "ر", z: "ز", s: "س", f: "ف", q: "ق", k: "ک", g: "گ",
  l: "ل", m: "م", n: "ن", h: "ہ", w: "و", v: "و", y: "ی", c: "ک", x: "ک",
}; // prettier-ignore

function vowel(key: string, atStart: boolean, atEnd: boolean, out: string): string {
  const s = VOWELS[key];
  const letters = atStart ? s.start : atEnd ? s.end : s.middle;
  // "yeh" is یہ, not ییہ: a vowel the letter before already sounds is not written again
  return letters.length === 1 && out.endsWith(letters) ? "" : letters;
}

/** Spells a Latin word in Urdu letters by rule: long vowels are written, short ones mostly left out. */
export function spell(word: string): string {
  let out = "";
  let i = 0;
  while (i < word.length) {
    const pair = word.slice(i, i + 2);
    if (pair.length === 2 && VOWELS[pair]) {
      out += vowel(pair, i === 0, i + 2 >= word.length, out);
      i += 2;
    } else if (pair.length === 2 && DIGRAPHS[pair]) {
      out += DIGRAPHS[pair];
      i += 2;
    } else if (pair.length === 2 && pair[0] === pair[1] && CONSONANTS[pair[0]]) {
      out += CONSONANTS[pair[0]];
      i += 2;
    } else {
      const c = word[i];
      const atEnd = i + 1 >= word.length;
      if (VOWELS[c]) out += vowel(c, i === 0, atEnd, out);
      else if (c === "n" && atEnd && out && LONG_VOWELS.has(out[out.length - 1])) out += "ں";
      else out += CONSONANTS[c] ?? c;
      i += 1;
    }
  }
  return out;
}

const EMOJI_MAX = 3;
const TYPED_EMOJI = /\p{Extended_Pictographic}(?:\uFE0F|\u200D\p{Extended_Pictographic})*/gu;

/** Up to three emojis for a sticker's words: emojis typed in them first, then words' emojis. */
export function emojisForWords(text: string): string[] {
  const typed = text.match(TYPED_EMOJI) ?? [];
  const found = text
    .toLowerCase()
    .split(/[^\p{L}\p{N}]+/u)
    .filter(Boolean)
    .map((w) => EMOJI_WORDS[w])
    .filter((e): e is string => !!e);
  return [...new Set([...typed, ...found])].slice(0, EMOJI_MAX);
}

/** The app's Urdu keys: letters, and numbers with marks. */
export const LETTER_ROWS = [
  "ا آ ب پ ت ٹ ث ج چ",
  "ح خ د ڈ ذ ر ڑ ز ژ",
  "س ش ص ض ط ظ ع غ ف",
  "ق ک گ ل م ن ں و ہ",
  "ھ ء ی ے ئ ؤ ۔ ، ؟",
];
export const NUMBER_ROWS = [
  "۱ ۲ ۳ ۴ ۵ ۶ ۷ ۸ ۹",
  '۰ ! ٪ ( ) - : ؛ "',
  "\u064E \u0650 \u064F \u0651 \u064B \u0654 \u0670 ' ﷺ",
  "1 2 3 4 5 6 7 8 9",
  "0 . , ? @ # & + =",
];
