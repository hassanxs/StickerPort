import { useState } from "react";
import { ApiError, openPack, type Source } from "./api";
import PackView from "./PackView";

export default function App() {
  const [link, setLink] = useState("");
  const [source, setSource] = useState<Source | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);

  async function open(e: React.FormEvent) {
    e.preventDefault();
    if (!link.trim()) return;
    setLoading(true);
    setError(null);
    try {
      setSource(await openPack(link.trim()));
    } catch (err) {
      setSource(null);
      setError(err instanceof ApiError ? err.message : "Something went wrong. Try again.");
    } finally {
      setLoading(false);
    }
  }

  return (
    <>
      <header className="topbar">
        <div className="topbar-inner">
          <img src="/logo.svg" alt="" width={36} height={36} />
          <span className="brand">StickerPort</span>
        </div>
      </header>

      <main>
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
                {loading ? "Opening…" : "Open"}
              </button>
            </div>
          </form>
        </section>

        {error && (
          <p className="banner error" role="alert">
            {error}
          </p>
        )}

        {source ? (
          <PackView key={source.id} source={source} />
        ) : (
          <section className="card how">
            <h2>How it works</h2>
            <ol className="steps">
              <li>
                <span className="step-num">1</span>
                <span>Paste a Telegram or Signal sticker pack link.</span>
              </li>
              <li>
                <span className="step-num">2</span>
                <span>Pick the stickers you want and convert them.</span>
              </li>
              <li>
                <span className="step-num">3</span>
                <span>
                  Download a <strong>.wastickers</strong> file and open it in StickerPort on
                  Android (or a sticker app on iPhone) to add the pack to WhatsApp.
                </span>
              </li>
            </ol>
            <p className="tonal note">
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
