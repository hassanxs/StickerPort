import { useState } from "react";
import { ApiError, openPack, type Source } from "./api";
import Backdrop from "./Backdrop";
import Mascot, { type MascotArt } from "./Mascot";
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

export default function App() {
  const [link, setLink] = useState("");
  const [source, setSource] = useState<Source | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [offline, setOffline] = useState(false);
  const [loading, setLoading] = useState(false);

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
        </div>
      </header>

      <main>
        <div className="hero-wrap rise">
          {/* Porty leans on the import card, as on the app's home screen. */}
          <Mascot art={source ? "mascot_lean" : "mascot_hello"} className="hero-mascot" />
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
        </div>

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
            <p className="tonal note rise">
              A website can't add stickers to WhatsApp by itself: WhatsApp only takes packs from an
              app on your phone. That's why you get a file to open.
            </p>
          </section>
        )}

        <footer>
          <p>Files you convert are deleted from our server within 24 hours.</p>
          <a className="button outlined" href="https://hassanxs.github.io/StickerPort/">
            Get StickerPort for Android
          </a>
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
