import { useEffect, useMemo, useRef, useState } from "react";
import { FRAME_MS } from "./sticker/animate";
import { loadFont } from "./sticker/fonts";
import {
  COLORS,
  DEFAULT_LOOK,
  FONTS,
  FRAMES,
  fontOf,
  frameOf,
  hasUrduLetters,
  MOTIONS,
  NAMES_MAX,
  OCCASION_LABELS,
  OCCASIONS,
  occasionLook,
  parseNames,
  withName,
  type FontKey,
  type StickerLook,
} from "./sticker/look";
import { makeInBackground, previewFrames } from "./sticker/client";
import { stillOf, type Made } from "./sticker/make";
import UrduTools from "./UrduTools";
import { addStyle, applyStyle, loadStyles, MAX_STYLES, removeStyle, styleOf } from "./sticker/styles";

type Tab = "font" | "colour" | "outline" | "frame" | "motion" | "styles" | "occasions";

const TABS: { key: Tab; label: string }[] = [
  { key: "occasions", label: "Occasions" },
  { key: "font", label: "Font" },
  { key: "colour", label: "Colour" },
  { key: "outline", label: "Outline" },
  { key: "frame", label: "Frame" },
  { key: "motion", label: "Motion" },
  { key: "styles", label: "Styles" },
];

const COLOR_NAMES = ["White", "Black", "Yellow", "Gold", "Orange", "Red", "Pink", "Violet", "Blue",
  "Teal", "Green", "Dark green"]; // prettier-ignore

/**
 * Text stickers, as in the app's text editor: words that grow to fill the sticker, the app's 24
 * fonts, colours, outline, frames, 15 motions, occasions, names (one sticker each) and saved styles.
 */
export default function TextStudio(props: {
  onAdd: (made: Made[]) => void;
  onClose: () => void;
  room: number;
  /** Opened from a reminder: these days' occasion stickers first, as in the app. */
  firstDays?: string[];
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  const [look, setLook] = useState<StickerLook>({ ...DEFAULT_LOOK, outline: true });
  const [namesText, setNamesText] = useState("");
  const [tab, setTab] = useState<Tab>(props.firstDays?.length ? "occasions" : "font");
  const [styles, setStyles] = useState(loadStyles);
  const [styleName, setStyleName] = useState("");
  const [message, setMessage] = useState<string | null>(null);
  const [making, setMaking] = useState(false);
  const words = useRef<HTMLTextAreaElement>(null);
  const namesField = useRef<HTMLInputElement>(null);

  const names = parseNames(namesText);
  const set = (change: Partial<StickerLook>) => setLook((l) => ({ ...l, ...change }));

  useEffect(() => {
    const d = dialog.current;
    if (d && typeof d.showModal === "function" && !d.open) d.showModal();
    // Latin fonts load for the chips at once; Urdu ones when they're wanted.
    FONTS.filter((f) => !f.isUrdu).forEach((f) => void loadFont(f.key));
  }, []);

  useEffect(() => {
    if (hasUrduLetters(look.caption)) FONTS.filter((f) => f.isUrdu).forEach((f) => void loadFont(f.key));
  }, [look.caption]);

  function setWords(caption: string) {
    // the app moves to an Urdu font when Urdu is typed, and back when it isn't
    const urdu = hasUrduLetters(caption);
    const font = fontOf(look.font);
    if (urdu && !font.isUrdu) set({ caption, font: "NASTALIQ" });
    else if (!urdu && caption.trim() && font.isUrdu) set({ caption, font: "BOLD" });
    else set({ caption });
  }

  async function add() {
    if (!look.caption.trim()) return;
    setMaking(true);
    try {
      const made = await makeInBackground(look, names.slice(0, Math.max(props.room, 1)));
      props.onAdd(made);
      dialog.current?.close();
    } catch {
      setMessage("The sticker couldn't be drawn. Try again.");
      setMaking(false);
    }
  }

  function saveStyle() {
    const name = styleName.trim() || `Style ${styles.length + 1}`;
    if (!addStyle(styleOf(name, look))) {
      setMessage(`You can keep ${MAX_STYLES} styles. Remove one first.`);
      return;
    }
    setStyles(loadStyles());
    setStyleName("");
    setMessage(`Saved "${name}".`);
  }

  const count = Math.max(names.length, 1);
  const tooMany = names.length > props.room;

  return (
    <dialog ref={dialog} className="studio" onClose={props.onClose} aria-labelledby="studio-title">
      <div className="studio-head">
        <h2 id="studio-title">Text sticker</h2>
        <button type="button" className="chip" onClick={() => dialog.current?.close()}>
          Close
        </button>
      </div>

      <div className="studio-body">
        <div className="studio-preview">
          <Preview look={withName(look, names[0] ?? "")} />
          {!look.caption.trim() && (
            <p className="note studio-empty">Type your words below. They grow to fill the sticker.</p>
          )}
        </div>

        <div className="studio-controls">
          <label className="field">
            Your words
            <textarea
              ref={words}
              rows={2}
              maxLength={120}
              dir="auto"
              value={look.caption}
              placeholder="Your words"
              onChange={(e) => setWords(e.target.value)}
            />
          </label>
          <UrduTools value={look.caption} onChange={setWords} field={words} />
          <label className="field">
            Names under the words <span className="meta">(optional, one sticker each)</span>
            <input
              ref={namesField}
              dir="auto"
              value={namesText}
              placeholder="Name, or several: Ammi, Abbu, Ali"
              onChange={(e) => setNamesText(e.target.value)}
            />
          </label>

          <div className="studio-tabs" role="tablist" aria-label="Style">
            {TABS.map((t) => (
              <button key={t.key} type="button" role="tab" aria-selected={tab === t.key}
                onClick={() => setTab(t.key)}>
                {t.label}
              </button>
            ))}
          </div>

          <div className="studio-panel" role="tabpanel">
            {tab === "font" && <FontChips value={look.font} onPick={(font) => set({ font })} />}

            {tab === "colour" && (
              <ColorRow value={look.textColor} onPick={(c) => set({ textColor: c })} label="Words" />
            )}

            {tab === "outline" && (
              <>
                <label className="toggle">
                  <input type="checkbox" checked={look.outline} onChange={(e) => set({ outline: e.target.checked })} />
                  A die-cut white edge around the words
                </label>
                {look.outline && (
                  <ColorRow value={look.outlineColor} onPick={(c) => set({ outlineColor: c })} label="Outline" />
                )}
              </>
            )}

            {tab === "frame" && (
              <>
                <div className="chips">
                  {FRAMES.map((f) => (
                    <button key={f.key} type="button" className="chip" aria-pressed={look.frame === f.key}
                      onClick={() => set({ frame: f.key })}>
                      {f.label}
                    </button>
                  ))}
                </div>
                {frameOf(look.frame).shape !== "NONE" && (
                  <ColorRow value={look.frameColor} onPick={(c) => set({ frameColor: c })} label="Frame" />
                )}
              </>
            )}

            {tab === "motion" && (
              <div className="chips">
                {MOTIONS.map((m) => (
                  <button key={m.key} type="button" className="chip" aria-pressed={look.motion === m.key}
                    onClick={() => set({ motion: m.key })}>
                    {m.label}
                  </button>
                ))}
              </div>
            )}

            {tab === "styles" && (
              <>
                {styles.length === 0 && (
                  <p className="note">Save the look you made (font, colours, outline, frame, motion) to use it again.</p>
                )}
                <div className="chips">
                  {styles.map((s) => (
                    <span key={s.name} className="style-chip">
                      <button type="button" className="chip" onClick={() => setLook((l) => applyStyle(s, l))}
                        style={{ fontFamily: `"${fontOf(s.font).family}"` }}>
                        <span className="dot" style={{ background: s.textColor }} />
                        {s.name}
                      </button>
                      <button type="button" className="chip-x" aria-label={`Remove ${s.name}`}
                        onClick={() => {
                          removeStyle(s.name);
                          setStyles(loadStyles());
                        }}>
                        ×
                      </button>
                    </span>
                  ))}
                </div>
                <div className="row">
                  <input value={styleName} maxLength={30} placeholder="Name this style"
                    onChange={(e) => setStyleName(e.target.value)} />
                  <button type="button" className="button outlined" onClick={saveStyle}>
                    Save style
                  </button>
                </div>
              </>
            )}

            {tab === "occasions" && (
              <Occasions
                first={props.firstDays ?? []}
                onPick={(l) => {
                  setLook(l);
                  setTab("font");
                  setMessage("Add names if you like, then change anything.");
                  window.setTimeout(() => namesField.current?.focus(), 0);
                }}
              />
            )}
          </div>

          {message && <p className="note" aria-live="polite">{message}</p>}
          {tooMany && (
            <p className="note">
              The pack has room for {props.room} more, so only the first {props.room} names are used.
            </p>
          )}
        </div>
      </div>

      <div className="studio-actions">
        <button type="button" className="button outlined" onClick={() => dialog.current?.close()}>
          Cancel
        </button>
        <button type="button" className="button" disabled={!look.caption.trim() || making || props.room < 1}
          onClick={add}>
          {making ? "Drawing…" : count > 1 ? `Add ${Math.min(count, props.room)} stickers` : "Add to pack"}
        </button>
      </div>
      <p className="meta studio-foot">Up to {NAMES_MAX} names, one sticker each.</p>
    </dialog>
  );
}

/** The 24 fonts, each chip written in its own font. */
export function FontChips(props: { value: FontKey; onPick: (font: FontKey) => void }) {
  useEffect(() => {
    FONTS.forEach((f) => void loadFont(f.key)); // each chip is written in its own font
  }, []);
  return (
    <div className="font-chips">
      {FONTS.map((f) => (
        <button key={f.key} type="button" className="font-chip" aria-pressed={props.value === f.key}
          style={{ fontFamily: `"${f.family}"`, fontWeight: f.weight }}
          onClick={() => {
            void loadFont(f.key);
            props.onPick(f.key);
          }}>
          {f.label}
        </button>
      ))}
    </div>
  );
}

export function ColorRow(props: { value: string; onPick: (c: string) => void; label: string }) {
  // what is being typed in the code box, for as long as the colour hasn't changed elsewhere
  const [draft, setDraft] = useState<{ base: string; text: string } | null>(null);
  const hex = draft && draft.base === props.value ? draft.text : props.value;
  return (
    <div className="color-row" aria-label={`${props.label} colour`}>
      {COLORS.map((c, i) => (
        <button key={c} type="button" className="swatch" aria-label={COLOR_NAMES[i]} aria-pressed={props.value === c}
          style={{ background: c }} onClick={() => props.onPick(c)} />
      ))}
      <label className="swatch any" title="Any colour">
        <input type="color" value={props.value} aria-label="Any colour" onChange={(e) => props.onPick(e.target.value)} />
      </label>
      <input className="hex" value={hex} maxLength={7} aria-label="Colour code"
        onChange={(e) => {
          setDraft({ base: props.value, text: e.target.value });
          if (/^#[0-9a-f]{6}$/i.test(e.target.value)) props.onPick(e.target.value.toLowerCase());
        }} />
    </div>
  );
}

/** The live sticker: still words drawn once, moving ones played on a loop at the app's 50 ms. */
function Preview({ look }: { look: StickerLook }) {
  const screen = useRef<HTMLCanvasElement>(null);
  const shown = useRef<CanvasImageSource[]>([]);

  // Drawn in the background worker: the old frames keep playing until the new ones are ready.
  useEffect(() => {
    let cancelled = false;
    const t = window.setTimeout(async () => {
      if (!look.caption.trim()) {
        shown.current = [];
        return;
      }
      const frames = await previewFrames(look);
      if (cancelled) {
        frames.forEach((f) => f instanceof ImageBitmap && f.close());
        return;
      }
      shown.current.forEach((f) => f instanceof ImageBitmap && f.close());
      shown.current = frames;
    }, 120);
    return () => {
      cancelled = true;
      window.clearTimeout(t);
    };
  }, [look]);

  useEffect(() => {
    let raf = 0;
    const start = performance.now();
    const draw = (now: number) => {
      const c = screen.current?.getContext("2d");
      const all = shown.current;
      if (c) {
        c.clearRect(0, 0, 512, 512);
        if (all.length) c.drawImage(all[Math.floor((now - start) / FRAME_MS) % all.length], 0, 0);
      }
      raf = requestAnimationFrame(draw);
    };
    raf = requestAnimationFrame(draw);
    return () => cancelAnimationFrame(raf);
  }, []);

  return <canvas ref={screen} width={512} height={512} className="preview-canvas" aria-label="Preview" />;
}

/** The ready-made occasion stickers, drawn still, as in the app's sheet. */
function Occasions({ onPick, first }: { onPick: (look: StickerLook) => void; first: string[] }) {
  const [pictures, setPictures] = useState<string[]>([]);
  // the days a reminder was for come first, in its order (the app's OccasionSheet does the same)
  const shown = useMemo(() => {
    const rank = (d: string) => (first.includes(d) ? first.indexOf(d) : first.length);
    return [...OCCASIONS].sort((a, b) => rank(a.day) - rank(b.day));
  }, [first]);
  useEffect(() => {
    let cancelled = false;
    (async () => {
      const out: string[] = [];
      for (const o of shown) {
        await loadFont(o.font);
        if (cancelled) return;
        out.push(stillOf({ ...occasionLook(o), motion: "NONE" }).toDataURL("image/png"));
        setPictures([...out]);
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [shown]);
  return (
    <>
      <p className="note">Pick one, add names if you like, then change anything.</p>
      <div className="occasions">
        {shown.map((o, i) => (
          <button key={i} type="button" className="occasion" aria-label={OCCASION_LABELS[o.day]}
            onClick={() => onPick(occasionLook(o))}>
            {pictures[i] ? <img src={pictures[i]} alt="" /> : <span className="shimmer occasion-wait" />}
          </button>
        ))}
      </div>
    </>
  );
}
