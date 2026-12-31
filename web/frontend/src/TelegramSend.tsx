import { useEffect, useRef, useState } from "react";
import {
  ApiError,
  telegramBot,
  telegramCode,
  telegramCodeAvailable,
  telegramLogin,
  telegramSend,
  telegramSendStatus,
  uploadFile,
  type SendStatus,
} from "./api";
import type { SavedPack } from "./packs/db";

const KEY = "stickerport.telegram";
type Login = { session: string; name: string };

const saved = (): Login | null => {
  try {
    return JSON.parse(localStorage.getItem(KEY) ?? "null");
  } catch {
    return null;
  }
};

declare global {
  interface Window {
    onStickerPortTelegramAuth?: (user: Record<string, unknown>) => void;
  }
}

/**
 * Send to Telegram: log in with Telegram once (its Login Widget), then the pack becomes the
 * visitor's own Telegram sticker pack, made by our bot. Moving stickers go as video stickers.
 */
export default function TelegramSend(props: { pack: SavedPack; onSent: (link: string) => void }) {
  const [login, setLogin] = useState<Login | null>(saved);
  const [bot, setBot] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [status, setStatus] = useState<SendStatus | null>(null);
  const [uploading, setUploading] = useState<number | null>(null);
  const widget = useRef<HTMLDivElement>(null);
  const [codes, setCodes] = useState(false);
  const [code, setCode] = useState("");
  /** Telegram's script couldn't load: telegram.org is blocked on this network. */
  const [blocked, setBlocked] = useState(false);

  useEffect(() => {
    if (login) return;
    telegramBot()
      .then((b) => setBot(b.username))
      .catch((e) => setError(e instanceof ApiError ? e.message : "Telegram isn't available right now."));
    telegramCodeAvailable()
      .then((a) => setCodes(a.available))
      .catch(() => setCodes(false));
  }, [login]);

  async function useCode() {
    setError(null);
    try {
      const l = await telegramCode(code);
      localStorage.setItem(KEY, JSON.stringify(l));
      setLogin(l);
    } catch (e) {
      setError(e instanceof ApiError ? e.message : "That code didn't work.");
    }
  }

  // Telegram's own Login Widget, drawn by its script into the box.
  useEffect(() => {
    const box = widget.current;
    if (!box || !bot || login) return;
    window.onStickerPortTelegramAuth = async (user) => {
      try {
        const l = await telegramLogin(user);
        localStorage.setItem(KEY, JSON.stringify(l));
        setLogin(l);
      } catch (e) {
        setError(e instanceof ApiError ? e.message : "Telegram login didn't work.");
      }
    };
    const s = document.createElement("script");
    s.src = "https://telegram.org/js/telegram-widget.js?22";
    s.async = true;
    s.dataset.telegramLogin = bot;
    s.dataset.size = "large";
    s.dataset.radius = "14";
    s.dataset.onauth = "onStickerPortTelegramAuth(user)";
    s.dataset.requestAccess = "write";
    s.onerror = () => setBlocked(true);
    box.replaceChildren(s);
    return () => box.replaceChildren();
  }, [bot, login]);

  async function send() {
    if (!login) return;
    setError(null);
    setStatus(null);
    try {
      const items = [];
      for (let i = 0; i < props.pack.stickers.length; i++) {
        setUploading(i);
        const s = props.pack.stickers[i];
        const up = await uploadFile(new File([s.webp], `sticker${i}.webp`, { type: "image/webp" }), () => {});
        items.push({ upload: up.id, emojis: s.emojis });
      }
      setUploading(null);
      const { id } = await telegramSend({ session: login.session, title: props.pack.title.slice(0, 64) || "Stickers", items });
      for (;;) {
        const st = await telegramSendStatus(id);
        setStatus(st);
        if (st.status === "done" && st.link) {
          props.onSent(st.link);
          return;
        }
        if (st.status === "failed") return;
        await new Promise((r) => setTimeout(r, 1500));
      }
    } catch (e) {
      setUploading(null);
      if (e instanceof ApiError && /log in/i.test(e.message)) {
        localStorage.removeItem(KEY);
        setLogin(null);
      }
      setError(e instanceof ApiError ? e.message : "Sending to Telegram didn't work. Try again.");
    }
  }

  const busy = uploading !== null || status?.status === "queued" || status?.status === "running";
  const total = props.pack.stickers.length;

  return (
    <div className="card tg rise">
      <h3>Send to Telegram</h3>
      {props.pack.telegram && status?.status !== "done" && (
        <p className="note">
          Sent before: <a href={props.pack.telegram.link} target="_blank" rel="noreferrer">{props.pack.telegram.link}</a>
        </p>
      )}
      {!login ? (
        <>
          <p className="note">
            Log in with Telegram, and this pack becomes your own Telegram sticker pack. Moving stickers go
            as video stickers.
          </p>
          <div ref={widget} className={blocked ? "tg-widget gone" : "tg-widget"} />
          {blocked && (
            <p className="banner tg-blocked">
              Telegram's login button can't load on this network (telegram.org is blocked here).
              {codes ? " Use the code from the bot below instead." : " Try with a VPN, or on another network."}
            </p>
          )}
          {codes && bot && (
            <div className="tg-code">
              <p className="note">
                {blocked ? "Open" : "No button above, or Telegram blocked on this network? Open"}{" "}
                <a href={`https://t.me/${bot}`} target="_blank" rel="noreferrer">@{bot}</a> in the
                Telegram app, send it any message, and paste the code it replies with.
              </p>
              <div className="row">
                <input value={code} placeholder="SP-…" maxLength={64} aria-label="Code from the bot"
                  onChange={(e) => setCode(e.target.value)} />
                <button type="button" className="button outlined" disabled={!code.trim()} onClick={useCode}>
                  Use code
                </button>
              </div>
            </div>
          )}
        </>
      ) : (
        <>
          <p className="note">
            Logged in as {login.name || "you"}.{" "}
            <button type="button" className="link-button" onClick={() => {
              localStorage.removeItem(KEY);
              setLogin(null);
            }}>
              Log out
            </button>
          </p>
          <button type="button" className={props.pack.telegram ? "button outlined" : "button"}
            disabled={busy || total > 120} onClick={send}>
            {busy
              ? "Sending…"
              : props.pack.telegram
                ? "Send again as a new pack"
                : `Send ${total} sticker${total === 1 ? "" : "s"} to Telegram`}
          </button>
          {total > 120 && <p className="note">Telegram packs hold 120 stickers.</p>}
        </>
      )}
      {uploading !== null && <p className="note">Getting sticker {uploading + 1} of {total} ready…</p>}
      {status && (status.status === "queued" || status.status === "running") && (
        <p className="note" aria-live="polite">Sending {status.done} of {status.total}…</p>
      )}
      {status?.status === "done" && status.link && (
        <a className="button" href={status.link} target="_blank" rel="noreferrer">
          Open in Telegram
        </a>
      )}
      {(error || status?.status === "failed") && (
        <p className="banner error" role="alert">{error ?? status?.error}</p>
      )}
    </div>
  );
}
