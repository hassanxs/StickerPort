// Crash reports the app sends after the user says yes: forwarded by the bot to the developer's
// Telegram chat as a small text file. The chat is the CRASH_CHAT_ID secret; nothing is stored here.

export interface CrashEnv {
  TELEGRAM_BOT_TOKEN: string;
  CRASH_CHAT_ID?: string;
}

const MAX_REPORT_BYTES = 16 * 1024;
const MAX_CAPTION = 900;

function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json; charset=utf-8", "Cache-Control": "no-store" }
  });
}

/** One crash report (plain text): its first lines become the caption, the whole report a file. */
export async function handleCrash(request: Request, env: CrashEnv): Promise<Response> {
  if (!env.CRASH_CHAT_ID) return json({ ok: false, error: "not_configured" }, 503);
  const bytes = await request.arrayBuffer();
  if (bytes.byteLength === 0 || bytes.byteLength > MAX_REPORT_BYTES) return json({ ok: false, error: "bad_report" }, 400);
  const text = new TextDecoder().decode(bytes);
  const lines = text.split("\n");
  // version, phone, time, then the first line of the error
  const error = lines.slice(4).find((l) => l.trim().length > 0) ?? "";
  const caption = ["Crash report", ...lines.slice(0, 3), error].join("\n").slice(0, MAX_CAPTION);
  const form = new FormData();
  form.append("chat_id", env.CRASH_CHAT_ID);
  form.append("caption", caption);
  form.append("document", new Blob([bytes], { type: "text/plain" }), "crash.txt");
  const res = (await (await fetch(`https://api.telegram.org/bot${env.TELEGRAM_BOT_TOKEN}/sendDocument`, { method: "POST", body: form })).json()) as any;
  return res.ok ? json({ ok: true }) : json({ ok: false, error: "forward_failed" }, 502);
}
