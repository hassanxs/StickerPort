import { useEffect, useState } from "react";
import { ApiError, openPack, type Source } from "./api";
import Backdrop from "./Backdrop";
import Mascot, { type MascotArt } from "./Mascot";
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

/** The server sends this straight to the newest APK of the app's latest GitHub release. */
const APP_DOWNLOAD = "/api/app/download";
const APP_REPO = "https://github.com/hassanxs/StickerPort";

/** GitHub's mark, for the link to the app's source. */
function GitHubMark() {
  return (
    <svg viewBox="0 0 16 16" width="14" height="14" aria-hidden="true" className="github-mark">
      <path
        fill="currentColor"
        d="M8 0C3.58 0 0 3.58 0 8a8 8 0 0 0 5.47 7.59c.4.07.55-.17.55-.38v-1.33c-2.23.48-2.7-1.07-2.7-1.07-.36-.92-.89-1.17-.89-1.17-.73-.5.05-.49.05-.49.8.06 1.23.83 1.23.83.72 1.22 1.87.87 2.33.66.07-.52.28-.87.5-1.07-1.78-.2-3.64-.89-3.64-3.95 0-.87.31-1.59.82-2.15-.08-.2-.36-1.02.08-2.12 0 0 .67-.21 2.2.82a7.6 7.6 0 0 1 4 0c1.53-1.04 2.2-.82 2.2-.82.44 1.1.16 1.92.08 2.12.51.56.82 1.27.82 2.15 0 3.07-1.87 3.75-3.65 3.95.29.25.54.73.54 1.48v2.2c0 .21.15.46.55.38A8 8 0 0 0 16 8c0-4.42-3.58-8-8-8z"
      />
    </svg>
  );
}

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

/** The static guide pages (scripts/pages.mjs), linked from the footer. */
const GUIDES: [string, string][] = [
  ["telegram-stickers-to-whatsapp", "Telegram stickers to WhatsApp"],
  ["signal-stickers-to-whatsapp", "Signal stickers to WhatsApp"],
  ["make-whatsapp-stickers", "Make WhatsApp stickers"],
  ["text-stickers", "Text stickers"],
  ["urdu-stickers", "Urdu stickers"],
  ["eid-mubarak-stickers", "Eid and Jumma stickers"],
  ["animated-whatsapp-stickers", "Animated stickers"],
  ["send-stickers-to-telegram", "Send stickers to Telegram"],
];

// Old links to the legal pages (#privacy and so on) now go to their own pages.
const LEGAL_HASH = /^#(privacy|terms|licences)$/;
if (LEGAL_HASH.test(window.location.hash)) {
  window.location.replace(`/${window.location.hash.slice(1)}/`);
}

const modeFromHash = (): Mode =>
  window.location.hash === "#make" ? "own" : window.location.hash === "#packs" ? "packs" : "link";

export default function App() {
  const [appTitle, setAppTitle] = useState("Download the StickerPort Android app (APK)");
  useEffect(() => {
    fetch("/api/app/latest")
      .then((r) => r.json())
      .then((a: { version: string | null; size: number }) => {
        if (a.version) {
          setAppTitle(`Download StickerPort ${a.version} for Android (APK, ${Math.round(a.size / 1048576)} MB)`);
        }
      })
      .catch(() => undefined);
  }, []);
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

  // links such as "My packs" in a finished conversion switch the tab
  useEffect(() => {
    const onHash = () => {
      if (LEGAL_HASH.test(window.location.hash)) {
        window.location.replace(`/${window.location.hash.slice(1)}/`);
        return;
      }
      setModeState(modeFromHash());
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
          <a className="nav-link" href="/blog/">
            Blog
          </a>
          <a className="get-app" href={APP_DOWNLOAD} title={appTitle}>
            <AndroidRobot />
            <span>
              Get the <span className="get-app-long">Android </span>app
            </span>
          </a>
        </div>
      </header>

      <main>
        <aside className="whatsapp-note rise" aria-label="How packs get into WhatsApp">
          <span className="whatsapp-note-icon" aria-hidden="true">i</span>
          <p>
            <strong>A website can't add stickers to WhatsApp by itself.</strong> WhatsApp only takes
            packs from an app on your phone, so you get a <strong>.wastickers</strong> file: open it
            in the <a href={APP_DOWNLOAD} title={appTitle}>StickerPort Android app</a>, or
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

        <footer className="site-footer">
          <nav className="footer-guides" aria-label="Guides">
            {GUIDES.map(([slug, title]) => (
              <a key={slug} href={`/${slug}/`}>
                {title}
              </a>
            ))}
          </nav>
          <p>Files you convert are deleted from our server within 24 hours.</p>
          <nav className="legal-links" aria-label="About this site">
            <a href="/blog/">Blog</a>
            <a href="/faq/">Questions</a>
            <a href="/about/">About</a>
            <a href="/privacy/">Privacy</a>
            <a href="/terms/">Terms</a>
            <a href="/licences/">Licences</a>
            <a href={APP_REPO} target="_blank" rel="noreferrer">
              <GitHubMark /> StickerPort on GitHub
            </a>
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
