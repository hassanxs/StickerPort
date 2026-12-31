/**
 * The sticker fonts, loaded on first use. The app's own fonts come from its res/font (served from
 * /fonts/sticker); Android's built-in families are the same fonts from Fontsource. Variable fonts
 * are declared with their weight range so the app's weights (700, 800) draw for real.
 */
import comingSoon from "@fontsource/coming-soon/files/coming-soon-latin-400-normal.woff2?url";
import dancing from "@fontsource/dancing-script/files/dancing-script-latin-700-normal.woff2?url";
import notoSerif from "@fontsource/noto-serif/files/noto-serif-latin-700-normal.woff2?url";
import mono from "@fontsource/noto-sans-mono/files/noto-sans-mono-latin-700-normal.woff2?url";
import robotoBlack from "@fontsource/roboto/files/roboto-latin-900-normal.woff2?url";
import condensed from "@fontsource/roboto-condensed/files/roboto-condensed-latin-700-normal.woff2?url";
import { fontOf, type FontKey } from "./look";

const app = (file: string) => `/fonts/sticker/${file}.ttf`;

/** family -> [url, weight descriptor] */
const SOURCES: Record<string, [string, string]> = {
  "sp-roboto-black": [robotoBlack, "900"],
  "sp-anton": [app("latin_anton"), "400"],
  "sp-bangers": [app("latin_bangers"), "400"],
  "sp-luckiest": [app("latin_luckiest"), "400"],
  "sp-fredoka": [app("latin_fredoka"), "300 700"],
  "sp-bebas": [app("latin_bebas"), "400"],
  "sp-bungee": [app("latin_bungee"), "400"],
  "sp-marker": [app("latin_marker"), "400"],
  "sp-pacifico": [app("latin_pacifico"), "400"],
  "sp-lobster": [app("latin_lobster"), "400"],
  "sp-noto-serif": [notoSerif, "700"],
  "sp-roboto-condensed": [condensed, "700"],
  "sp-mono": [mono, "700"],
  // Coming Soon has one weight; Android draws "casual" bold by thickening it, as browsers do.
  "sp-coming-soon": [comingSoon, "400"],
  "sp-dancing": [dancing, "700"],
  "sp-nastaliq": [app("urdu_nastaliq"), "400 700"],
  "sp-gulzar": [app("urdu_gulzar"), "400"],
  "sp-lateef": [app("urdu_lateef"), "400"],
  "sp-ruqaa": [app("urdu_ruqaa"), "400"],
  "sp-kufi": [app("urdu_kufi"), "400 700"],
  "sp-lalezar": [app("urdu_lalezar"), "400"],
  "sp-marhey": [app("urdu_marhey"), "300 700"],
  "sp-rakkas": [app("urdu_rakkas"), "400"],
  "sp-vazirmatn": [app("urdu_vazirmatn"), "100 900"],
};

const loading = new Map<string, Promise<void>>();

/** Loads key's font (once); resolves when canvas can draw with it. */
export function loadFont(key: FontKey): Promise<void> {
  const family = fontOf(key).family;
  let p = loading.get(family);
  if (!p) {
    const [url, weight] = SOURCES[family];
    p =
      typeof FontFace === "undefined"
        ? Promise.resolve()
        : new FontFace(family, `url(${url})`, { weight })
            .load()
            .then((face) => {
              // the page's fonts, or the worker's own (each draws with the fonts it loaded)
              (typeof document !== "undefined" ? document.fonts : (self as unknown as { fonts: FontFaceSet }).fonts).add(face);
            })
            .catch(() => {
              loading.delete(family); // try again next time
            });
    loading.set(family, p);
  }
  return p;
}

/** The canvas font string for key at size px. */
export function cssFont(key: FontKey, size: number): string {
  const font = fontOf(key);
  return `${font.weight} ${size}px "${font.family}", sans-serif`;
}
