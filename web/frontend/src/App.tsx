import { useEffect, useState } from "react";

type Status = "checking" | "ok" | "down";

async function check(url: string, key: string): Promise<Status> {
  try {
    const res = await fetch(url);
    if (!res.ok) return "down";
    const body = (await res.json()) as Record<string, string>;
    return body[key] === "ok" ? "ok" : "down";
  } catch {
    return "down";
  }
}

export default function App() {
  const [api, setApi] = useState<Status>("checking");
  const [worker, setWorker] = useState<Status>("checking");

  useEffect(() => {
    check("/api/health", "redis").then(setApi);
    check("/api/health/worker", "worker").then(setWorker);
  }, []);

  return (
    <main>
      <h1>StickerPort Web</h1>
      <p className="lead">
        Bring Telegram and Signal sticker packs to WhatsApp, and make your own stickers. Coming
        soon.
      </p>
      <p className="note">
        A website can't add a pack to WhatsApp directly. You'll download a .wastickers file or a
        ZIP, or send the pack to Telegram.
      </p>
      <ul className="status" aria-label="Server status">
        <li data-state={api}>Server: {api}</li>
        <li data-state={worker}>Converter: {worker}</li>
      </ul>
    </main>
  );
}
