import { useEffect, useState } from "react";
import { ApiError, openPack, type Source } from "./api";
import Backdrop from "./Backdrop";
import Mascot, { type MascotArt } from "./Mascot";
import Legal, { type LegalPage } from "./Legal";
import MyPacks from "./MyPacks";
import OwnPack from "./OwnPack";
import Reminders from "./Reminders";
import PackView from "./PackView";

// The app's onboarding pages (OnboardingPageFragment): Porty's art on its stage colour.
const STEPS: { art: MascotArt; idleFrom?: number; stage: string; title: string; body: string }[] = [
  {
    art: "mascot_fly",
    stage: "stage-import",
    title: "Bring your stickers over",
    body: "Paste a Telegram or Signal sticker pack link. Porty does the carrying.",
  },
  {
    art: "mascot_guard",
    stage: "stage-private",
    title: "No account, nothing kept",
    body: "No sign-up. The stickers you convert are deleted from our server within a day.",
  },
  {
    art: "mascot_sent",
    idleFrom: 78, // the sticker has landed in the chat
    stage: "stage-ready",
    title: "Straight into WhatsApp",
    body: "Open the .wastickers file in StickerPort on Android to add it. Big packs are split into WhatsApp-sized ones for you.",
  },
];

type Mode = "link" | "own" | "packs";

const APP_PAGE = "https://hassanxs.github.io/StickerPort/";

/** The Android robot's head (the Android robot is shared by Google under CC BY 3.0). */
function AndroidRobot() {
  return (
    <svg className="android-robot" viewBox="0 0 24 24" width="22" height="22" aria-hidden="true">
      <path
        fill="#3ddc84"
        d="M17.6 9.48l1.84-3.18a.38.38 0 0 0-.66-.38l-1.86 3.22a11.5 11.5 0 0 0-9.84 0L5.22 5.92a.38.38 0 0 0-.66.38L6.4 9.48A10.8 10.8 0 0 0 1 18h22a10.8 10.8 0 0 0-5.4-8.52zM7 15.25a1.25 1.25 0 1 1 0-2.5 1.25 1.25 0 0 1 0 2.5zm10 0a1.25 1.25 0 1 1 0-2.5 1.25 1.25 0 0 1 0 2.5z"
      />
    </svg>
  );
}

const modeFromHash = (): Mode =>
  window.location.hash === "#make" ? "own" : window.location.hash === "#packs" ? "packs" : "link";

export default function App() {
  const [mode, setModeState] = useState<Mode>(modeFromHash);
  const [link, setLink] = useState("");
  const [source, setSource] = useState<Source | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [offline, setOffline] = useState(false);
  const [loading, setLoading] = useState(false);

  function setMode(next: Mode) {
    setModeState(next);
    setError(null);
    const hash = next === "own" ? "#make" : next === "packs" ? "#packs" : "";
    window.history.replaceState(null, "", hash || window.location.pathname);
  }

  const legalFromHash = (): LegalPage | null => {
    const h = window.location.hash.slice(1);
    return h === "privacy" || h === "terms" || h === "licences" ? h : null;
  };
  const [legal, setLegal] = useState<LegalPage | null>(legalFromHash);

  // links such as "My packs" in a finished conversion switch the tab
  useEffect(() => {
    const onHash = () => {
      setLegal(legalFromHash());
      if (!legalFromHash()) setModeState(modeFromHash());
      window.scrollTo({ top: 0 });
    };
    window.addEventListener("hashchange", onHash);
    return () => window.removeEventListener("hashchange", onHash);
  }, []);

  async function open(e: React.FormEvent) {
    e.preventDefault();
    if (!link.trim()) return;
    setLoading(true);
    setError(null);
    setOffline(false);
    try {
      setSource(await openPack(link.trim()));
    } catch (err) {
      setSource(null);
      setError(err instanceof ApiError ? err.message : "Something went wrong. Try again.");
      setOffline(err instanceof ApiError && err.offline);
    } finally {
      setLoading(false);
    }
  }

  return (
    <>
      <Backdrop />
      <header className="topbar">
        <div className="topbar-inner">
          <img src="/logo.svg" alt="" width={36} height={36} />
          <span className="brand">StickerPort</span>
          <a className="get-app" href={APP_PAGE} target="_blank" rel="noreferrer">
            <AndroidRobot />
            <span>
              Get the <span className="get-app-long">Android </span>app
            </span>
          </a>
        </div>
      </header>

      <main>
        {legal ? (
          <Legal page={legal} />
        ) : (
          <>
        <aside className="whatsapp-note rise" aria-label="How packs get into WhatsApp">
          <span className="whatsapp-note-icon" aria-hidden="true">i</span>
          <p>
            <strong>A website can't add stickers to WhatsApp by itself.</strong> WhatsApp only takes
            packs from an app on your phone, so you get a <strong>.wastickers</strong> file: open it
            in the <a href={APP_PAGE} target="_blank" rel="noreferrer">StickerPort Android app</a>, or
            in a sticker app on iPhone.
          </p>
        </aside>

        <div className="modes rise" role="tablist" aria-label="What to do">
          <button type="button" role="tab" aria-selected={mode === "link"}
            onClick={() => setMode("link")}>
            From a link
          </button>
          <button type="button" role="tab" aria-selected={mode === "own"}
            onClick={() => setMode("own")}>
            Make your own
          </button>
          <button type="button" role="tab" aria-selected={mode === "packs"}
            onClick={() => setMode("packs")}>
            My packs
          </button>
        </div>

        <div className="hero-wrap rise">
          {/* Porty leans on the import card, as on the app's home screen. */}
          <Mascot art={source || mode === "own" ? "mascot_lean" : "mascot_hello"}
            className="hero-mascot" />
          {mode === "packs" ? (
            <section className="hero">
              <p className="eyebrow">Kept in this browser</p>
              <h1>My packs</h1>
              <p className="hero-sub">
                Rename them, choose the tray icon and emojis, reorder, merge, download again as
                .wastickers, or send them to Telegram.
              </p>
            </section>
          ) : mode === "link" ? (
            <section className="hero">
              <p className="eyebrow">From Telegram or Signal</p>
              <h1>Bring over a sticker pack</h1>
              <p className="hero-sub">
                Paste a t.me/addstickers link, or a Signal sticker link. Still, animated and video
                stickers all make the trip to WhatsApp.
              </p>
              <form className="open" onSubmit={open}>
                <label htmlFor="link" className="sr-only">
                  Pack link
                </label>
                <div className="row">
                  <input
                    id="link"
                    type="text"
                    inputMode="url"
                    autoComplete="off"
                    placeholder="https://t.me/addstickers/…"
                    value={link}
                    onChange={(e) => setLink(e.target.value)}
                  />
                  <button type="submit" disabled={loading || !link.trim()}>
                    {loading ? <span className="spinner" aria-hidden="true" /> : null}
                    {loading ? "Opening…" : "Open"}
                  </button>
                </div>
              </form>
            </section>
          ) : (
            <section className="hero">
              <p className="eyebrow">Your photos, GIFs and videos</p>
              <h1>Make your own stickers</h1>
              <p className="hero-sub">
                Turn your own pictures and clips into a WhatsApp pack. Videos and GIFs become
                moving stickers; trim a video to the part you want.
              </p>
            </section>
          )}
        </div>

        {mode === "packs" ? (
          <MyPacks />
        ) : mode === "own" ? (
          <>
            <OwnPack />
            <Reminders />
          </>
        ) : (
          <>
            {error &&
              (offline ? (
                <section className="card offline rise" role="alert">
                  <Mascot art="mascot_offline" className="offline-mascot" />
                  <div>
                    <h2>No connection</h2>
                    <p className="note">{error}</p>
                  </div>
                </section>
              ) : (
                <p className="banner error rise" role="alert">
                  {error}
                </p>
              ))}

            {loading && !source ? (
              <SkeletonPack />
            ) : source ? (
              <PackView key={source.id} source={source} />
            ) : (
              <section className="how">
                <h2 className="rise">How it works</h2>
                <ol className="stages">
                  {STEPS.map((s, i) => (
                    <li key={s.art} className="rise" style={{ animationDelay: `${80 + i * 70}ms` }}>
                      <div className={`stage ${s.stage}`}>
                        <Mascot art={s.art} idleFrom={s.idleFrom} className="stage-art" />
                      </div>
                      <h3>{s.title}</h3>
                      <p className="note">{s.body}</p>
                    </li>
                  ))}
                </ol>
              </section>
            )}

          </>
        )}

          </>
        )}

        <footer>
          <p>Files you convert are deleted from our server within 24 hours.</p>
          <nav className="legal-links" aria-label="About this site">
            <a href="#privacy">Privacy</a>
            <a href="#terms">Terms</a>
            <a href="#licences">Licences</a>
          </nav>
        </footer>
      </main>
    </>
  );
}

/** The app's shimmer skeleton (view_skeleton_sticker_grid.xml) while a pack is looked up. */
function SkeletonPack() {
  return (
    <section className="card skeleton" aria-busy="true" aria-label="Opening the pack">
      <div className="shimmer line wide" />
      <div className="shimmer line" />
      <div className="grid">
        {Array.from({ length: 18 }, (_, i) => (
          <div key={i} className="shimmer tile" />
        ))}
      </div>
    </section>
  );
}
