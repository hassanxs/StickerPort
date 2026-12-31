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
    <main>
      <header>
        <h1>StickerPort</h1>
        <p className="lead">Bring Telegram and Signal sticker packs to WhatsApp.</p>
      </header>

      <form className="open" onSubmit={open}>
        <label htmlFor="link">Pack link</label>
        <div className="row">
          <input
            id="link"
            type="text"
            inputMode="url"
            autoComplete="off"
            placeholder="https://t.me/addstickers/… or https://signal.art/addstickers/…"
            value={link}
            onChange={(e) => setLink(e.target.value)}
          />
          <button type="submit" disabled={loading || !link.trim()}>
            {loading ? "Opening…" : "Open"}
          </button>
        </div>
        {error && (
          <p className="error" role="alert">
            {error}
          </p>
        )}
      </form>

      {source ? (
        <PackView key={source.id} source={source} />
      ) : (
        <section className="how">
          <h2>How it works</h2>
          <ol>
            <li>Paste a Telegram or Signal sticker pack link.</li>
            <li>Pick the stickers you want and convert them.</li>
            <li>
              Download a <strong>.wastickers</strong> file and open it in StickerPort on Android
              (or a sticker app on iPhone) to add the pack to WhatsApp.
            </li>
          </ol>
          <p className="note">
            A website can't add stickers to WhatsApp by itself: WhatsApp only takes packs from an
            app on your phone. That's why you get a file to open.
          </p>
        </section>
      )}

      <footer>
        <p>
          Files you convert are deleted from our server within 24 hours.{" "}
          <a href="https://hassanxs.github.io/StickerPort/">
            Get StickerPort for Android
          </a>
        </p>
      </footer>
    </main>
  );
}
