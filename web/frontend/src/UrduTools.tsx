import { useState } from "react";
import { LETTER_ROWS, looksRomanUrdu, NUMBER_ROWS, romanToUrdu } from "./sticker/urdu";

type Field = HTMLInputElement | HTMLTextAreaElement;

/**
 * The app's Urdu typing for a words box: an "اردو" chip that opens on-screen Urdu keys, and, when
 * the words look like Roman Urdu, a chip that turns them into Urdu script.
 */
export default function UrduTools(props: {
  value: string;
  onChange: (v: string) => void;
  field: React.RefObject<Field | null>;
}) {
  const [open, setOpen] = useState(false);
  const [numbers, setNumbers] = useState(false);
  const roman = looksRomanUrdu(props.value);

  /** Puts text where the caret is (or replaces the selection) and keeps the caret after it. */
  function type(text: string) {
    const el = props.field.current;
    const start = el?.selectionStart ?? props.value.length;
    const end = el?.selectionEnd ?? props.value.length;
    const next = props.value.slice(0, start) + text + props.value.slice(end);
    props.onChange(next);
    requestAnimationFrame(() => {
      el?.focus();
      el?.setSelectionRange(start + text.length, start + text.length);
    });
  }

  function back() {
    const el = props.field.current;
    const start = el?.selectionStart ?? props.value.length;
    const end = el?.selectionEnd ?? props.value.length;
    if (start !== end) {
      props.onChange(props.value.slice(0, start) + props.value.slice(end));
      requestAnimationFrame(() => el?.setSelectionRange(start, start));
      return;
    }
    if (start === 0) return;
    const before = [...props.value.slice(0, start)];
    const removed = before.pop()!.length;
    props.onChange(before.join("") + props.value.slice(start));
    requestAnimationFrame(() => {
      el?.focus();
      el?.setSelectionRange(start - removed, start - removed);
    });
  }

  // a combining mark is shown on a dotted circle, as on the app's keys
  const label = (k: string) => (/\p{Mn}/u.test(k) ? `\u25CC${k}` : k);

  return (
    <div className="urdu-tools">
      <div className="chips">
        <button type="button" className="chip urdu-chip" aria-pressed={open} onClick={() => setOpen(!open)}
          aria-label="Urdu keys">
          اردو
        </button>
        {roman && (
          <button type="button" className="chip roman-chip" onClick={() => props.onChange(romanToUrdu(props.value))}
            aria-label={`Change to Urdu script: ${romanToUrdu(props.value)}`}>
            اردو میں: {romanToUrdu(props.value)}
          </button>
        )}
      </div>
      {open && (
        <div className="urdu-keys" dir="rtl">
          {(numbers ? NUMBER_ROWS : LETTER_ROWS).map((row) => (
            <div key={row} className="key-row">
              {row.split(" ").map((k) => (
                <button key={k} type="button" className="key" onMouseDown={(e) => e.preventDefault()}
                  onClick={() => type(k)}>
                  {label(k)}
                </button>
              ))}
            </div>
          ))}
          <div className="key-row">
            <button type="button" className="key wide" onClick={() => setOpen(false)}>بند</button>
            <button type="button" className="key wide" onMouseDown={(e) => e.preventDefault()}
              onClick={() => setNumbers(!numbers)}>
              {numbers ? "اب" : "۱۲۳"}
            </button>
            <button type="button" className="key space" onMouseDown={(e) => e.preventDefault()}
              onClick={() => type(" ")}>
              خالی جگہ
            </button>
            <button type="button" className="key wide" aria-label="Delete" onMouseDown={(e) => e.preventDefault()}
              onClick={back}>
              ⌫
            </button>
          </div>
        </div>
      )}
    </div>
  );
}
