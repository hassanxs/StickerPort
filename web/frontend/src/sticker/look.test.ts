import { expect, test } from "vitest";
import { beat, bounceOut, easeOutBack, slideX } from "./animate";
import {
  DEFAULT_LOOK,
  edgeFor,
  hasUrduLetters,
  OCCASIONS,
  occasionLook,
  parseNames,
  withName,
} from "./look";
import { wrap } from "./render";
import { applyStyle, styleOf } from "./styles";

test("names split at commas (English or Urdu), semicolons and new lines, like the app", () => {
  expect(parseNames("Ammi, Abbu،Ali; Sara\n  Ali ,, ")).toEqual(["Ammi", "Abbu", "Ali", "Sara"]);
  expect(parseNames("x".repeat(40))[0]).toHaveLength(24);
  expect(parseNames(Array.from({ length: 40 }, (_, i) => `n${i}`).join(","))).toHaveLength(30);
});

test("a name goes on its own line under the words", () => {
  expect(withName({ ...DEFAULT_LOOK, caption: "Eid Mubarak  " }, " Ali ").caption).toBe("Eid Mubarak\nAli");
  expect(withName({ ...DEFAULT_LOOK, caption: "Hi" }, "  ").caption).toBe("Hi");
});

test("edges are dark around light words and white around dark ones", () => {
  expect(edgeFor("#ffffff")).toBe("#231a4a");
  expect(edgeFor("#ffd60a")).toBe("#231a4a");
  expect(edgeFor("#000000")).toBe("#ffffff");
  expect(edgeFor("#01411c")).toBe("#ffffff");
});

test("Urdu letters are found", () => {
  expect(hasUrduLetters("عید مبارک")).toBe(true);
  expect(hasUrduLetters("Eid Mubarak")).toBe(false);
});

test("words wrap onto as few lines as fit; a long word keeps a line of its own", () => {
  const measure = (s: string) => s.length * 10;
  expect(wrap("one two three four", measure, 100)).toEqual(["one two", "three four"]);
  expect(wrap("supercalifragilistic is long", measure, 100)).toEqual(["supercalifragilistic", "is long"]);
  expect(wrap("first\nsecond line", measure, 200)).toEqual(["first", "second line"]);
});

test("a saved style keeps the words and only changes font when it suits their script", () => {
  const urdu = styleOf("u", { ...DEFAULT_LOOK, font: "NASTALIQ", textColor: "#f5c518", motion: "POP" });
  const english = applyStyle(urdu, { ...DEFAULT_LOOK, caption: "Hello" });
  expect(english.font).toBe("BOLD");
  expect(english.textColor).toBe("#f5c518");
  expect(english.motion).toBe("POP");
  expect(english.caption).toBe("Hello");
  expect(applyStyle(urdu, { ...DEFAULT_LOOK, caption: "سلام" }).font).toBe("NASTALIQ");
});

test("occasion stickers have an outline only when they have no card or round frame", () => {
  const eid = occasionLook(OCCASIONS[0]);
  expect(eid.caption).toBe("عید مبارک");
  expect(eid.outline).toBe(true); // moon frame: ornaments, no shape
  const adha = occasionLook(OCCASIONS[2]);
  expect(adha.frame).toBe("CARD");
  expect(adha.outline).toBe(false);
});

test("motion curves match the app's", () => {
  expect(easeOutBack(0)).toBeCloseTo(0);
  expect(easeOutBack(1)).toBeCloseTo(1);
  expect(Math.max(...[0.5, 0.6, 0.7, 0.8].map(easeOutBack))).toBeGreaterThan(1); // overshoots
  expect(bounceOut(1)).toBeCloseTo(1);
  expect(slideX(0)).toBeCloseTo(512);
  expect(slideX(0.5)).toBe(0);
  expect(slideX(1)).toBeCloseTo(-512);
  expect(beat(0.075)).toBeCloseTo(1);
  expect(beat(0.2)).toBe(0);
  expect(beat(0.6)).toBe(0);
});

import { emojisForWords, looksRomanUrdu, romanToUrdu, spell } from "./urdu";

test("Roman Urdu becomes Urdu script, like the app", () => {
  expect(looksRomanUrdu("yaar kamal ho gaya")).toBe(true);
  expect(looksRomanUrdu("the main thing")).toBe(false); // English words alone don't count
  expect(romanToUrdu("tum kaise ho?")).toMatch(/^تم .+ ہو؟$/);
  expect(spell("yeh")).toBe("یہ");
});

test("emojis come from typed emojis first, then from words", () => {
  expect(emojisForWords("love you 😎")).toEqual(["😎", "❤️"]);
  expect(emojisForWords("Eid Mubarak")).toEqual(["🌙", "🎉"]);
  expect(emojisForWords("xyz")).toEqual([]);
});
