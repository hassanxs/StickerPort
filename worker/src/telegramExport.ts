// Sending StickerPort packs to Telegram: link a Telegram account through the bot, upload stickers,
// create the pack. The bot replies to /start with a code holding the user's id and an HMAC, so the
// app can prove which Telegram user the pack is for without the proxy storing anything.

export interface TgEnv {
  TELEGRAM_BOT_TOKEN: string;
  SERVER_CERT_SECRET: string;
  /** Shared with the website (stickerport.x.org.pk) only, so it can have link codes checked. */
  WEB_CHECK_KEY?: string;
}

const TG = "https://api.telegram.org";
const CODE_RE = /^SP-(\d{1,15})-([0-9a-f]{20})$/;
const SET_BASE_RE = /^[a-zA-Z][a-zA-Z0-9_]{0,30}$/;
const MAX_TITLE = 64;
const MAX_STICKERS = 120;
const FIRST_BATCH = 50; // createNewStickerSet takes up to 50; the rest are added one by one
const MAX_UPLOAD_BYTES = 512 * 1024;

let botUsername: string | null = null;

function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json; charset=utf-8", "Cache-Control": "no-store" }
  });
}

async function hmacHex(secret: string, message: string): Promise<string> {
  const key = await crypto.subtle.importKey("raw", new TextEncoder().encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  const sig = new Uint8Array(await crypto.subtle.sign("HMAC", key, new TextEncoder().encode(message)));
  return Array.from(sig, (b) => b.toString(16).padStart(2, "0")).join("");
}

/** The code the bot gives a Telegram user: their id and a signature only this proxy can make. */
export async function linkCode(userId: number, env: TgEnv): Promise<string> {
  const mac = (await hmacHex(env.SERVER_CERT_SECRET, `tg-link:${userId}`)).slice(0, 20);
  return `SP-${userId}-${mac}`;
}

/** The Telegram user id in a valid code, or null. */
export async function userOf(code: string, env: TgEnv): Promise<number | null> {
  const match = CODE_RE.exec(code);
  if (!match) return null;
  const expected = (await linkCode(Number(match[1]), env));
  return expected === code ? Number(match[1]) : null;
}

async function tg(env: TgEnv, method: string, body: unknown): Promise<{ ok: boolean; result?: any; description?: string; error_code?: number }> {
  const res = await fetch(`${TG}/bot${env.TELEGRAM_BOT_TOKEN}/${method}`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body)
  });
  return (await res.json()) as any;
}

async function webhookSecret(env: TgEnv): Promise<string> {
  return (await hmacHex(env.SERVER_CERT_SECRET, "tg-webhook")).slice(0, 48);
}

/** The bot's @username, and makes sure Telegram sends the bot's messages to [hookUrl]. */
export async function handleBot(env: TgEnv, hookUrl: string): Promise<Response> {
  if (!botUsername) {
    const me = await tg(env, "getMe", {});
    if (!me.ok) return json({ ok: false, error: "bot_unavailable" }, 502);
    botUsername = me.result.username as string;
  }
  const info = await tg(env, "getWebhookInfo", {});
  if (info.ok && info.result?.url !== hookUrl) {
    await tg(env, "setWebhook", {
      url: hookUrl,
      secret_token: await webhookSecret(env),
      allowed_updates: ["message"],
      drop_pending_updates: true
    });
  }
  return json({ ok: true, username: botUsername });
}

/** Messages to the bot: /start answers with the link code. Anything else gets a short how-to. */
export async function handleHook(request: Request, env: TgEnv): Promise<Response> {
  if (request.headers.get("X-Telegram-Bot-Api-Secret-Token") !== (await webhookSecret(env))) {
    return new Response("forbidden", { status: 403 });
  }
  const update = (await request.json().catch(() => null)) as any;
  const message = update?.message;
  const userId = message?.from?.id;
  if (typeof userId === "number" && message?.chat?.type === "private") {
    const code = await linkCode(userId, env);
    await tg(env, "sendMessage", {
      chat_id: message.chat.id,
      parse_mode: "HTML",
      text:
        "Hi! This is <b>StickerPort</b>. To send your sticker packs to this Telegram account, " +
        `copy this code into StickerPort (tap it to copy):\n\n<code>${code}</code>\n\n` +
        "The packs are made under your name; you can manage them with @Stickers."
    });
  }
  return new Response("ok");
}

/** Equal strings, compared through their HMACs so the time taken says nothing about the key. */
async function sameText(a: string, b: string): Promise<boolean> {
  const salt = crypto.getRandomValues(new Uint8Array(16)).join(",");
  return (await hmacHex(salt, a)) === (await hmacHex(salt, b));
}

/**
 * For the website: the Telegram user id in a code the bot sent, so StickerPort Web can make packs
 * for the same account as the app does. Only the website has WEB_CHECK_KEY; the code's own
 * signature is checked here with SERVER_CERT_SECRET, which never leaves the proxy.
 */
export async function handleWebCheck(request: Request, env: TgEnv): Promise<Response> {
  if (!env.WEB_CHECK_KEY) return json({ ok: false, error: "not_configured" }, 503);
  if (!(await sameText(request.headers.get("X-Web-Key") || "", env.WEB_CHECK_KEY))) {
    return json({ ok: false, error: "forbidden" }, 403);
  }
  const body = (await request.json().catch(() => null)) as { code?: unknown } | null;
  const code = typeof body?.code === "string" ? body.code.trim() : "";
  const userId = code ? await userOf(code, env) : null;
  return userId ? json({ ok: true, user_id: userId }) : json({ ok: false, error: "invalid_code" }, 400);
}

/** Checks a pasted code. */
export async function handleCheck(code: string, env: TgEnv): Promise<Response> {
  const userId = await userOf(code, env);
  return userId ? json({ ok: true }) : json({ ok: false, error: "invalid_code" }, 400);
}

/** One still sticker (WebP or PNG, 512 px) uploaded for the user; answers with its Telegram file id. */
export async function handleUpload(code: string, request: Request, env: TgEnv): Promise<Response> {
  const userId = await userOf(code, env);
  if (!userId) return json({ ok: false, error: "invalid_code" }, 400);
  const bytes = await request.arrayBuffer();
  if (bytes.byteLength === 0 || bytes.byteLength > MAX_UPLOAD_BYTES) return json({ ok: false, error: "bad_file" }, 400);
  const form = new FormData();
  form.append("user_id", String(userId));
  form.append("sticker_format", "static");
  form.append("sticker", new Blob([bytes], { type: "image/webp" }), "sticker.webp");
  const res = (await (await fetch(`${TG}/bot${env.TELEGRAM_BOT_TOKEN}/uploadStickerFile`, { method: "POST", body: form })).json()) as any;
  if (!res.ok) return json({ ok: false, error: "upload_failed", detail: res.description }, res.error_code === 429 ? 429 : 502);
  return json({ ok: true, file_id: res.result.file_id });
}

interface CreateBody {
  name: string;
  title: string;
  stickers: { file_id: string; emojis: string[] }[];
}

/** Creates the pack from uploaded stickers; answers with its name for a t.me/addstickers link. */
export async function handleCreate(code: string, request: Request, env: TgEnv): Promise<Response> {
  const userId = await userOf(code, env);
  if (!userId) return json({ ok: false, error: "invalid_code" }, 400);
  const body = (await request.json().catch(() => null)) as CreateBody | null;
  if (!body || !SET_BASE_RE.test(body.name) || !body.title || !Array.isArray(body.stickers) ||
      body.stickers.length === 0 || body.stickers.length > MAX_STICKERS) {
    return json({ ok: false, error: "bad_request" }, 400);
  }
  if (!botUsername) {
    const me = await tg(env, "getMe", {});
    if (!me.ok) return json({ ok: false, error: "bot_unavailable" }, 502);
    botUsername = me.result.username as string;
  }
  const name = `${body.name}_by_${botUsername}`;
  const input = body.stickers.map((s) => ({
    sticker: String(s.file_id),
    format: "static",
    emoji_list: (Array.isArray(s.emojis) && s.emojis.length ? s.emojis : ["🙂"]).slice(0, 20).map(String)
  }));
  const created = await tg(env, "createNewStickerSet", {
    user_id: userId,
    name,
    title: String(body.title).slice(0, MAX_TITLE),
    stickers: input.slice(0, FIRST_BATCH)
  });
  if (!created.ok) {
    return json({ ok: false, error: "create_failed", detail: created.description }, created.error_code === 429 ? 429 : 502);
  }
  for (const sticker of input.slice(FIRST_BATCH)) {
    await tg(env, "addStickerToSet", { user_id: userId, name, sticker });
  }
  return json({ ok: true, name });
}

interface AddBody {
  name: string;
  stickers: { file_id: string; emojis: string[] }[];
}

/**
 * Adds uploaded stickers to a pack the bot made for this user earlier. Telegram itself refuses a pack
 * of anyone else (user_id must own it). A pack deleted in @Stickers answers "set_gone", so the app
 * can make a new one instead.
 */
export async function handleAdd(code: string, request: Request, env: TgEnv): Promise<Response> {
  const userId = await userOf(code, env);
  if (!userId) return json({ ok: false, error: "invalid_code" }, 400);
  const body = (await request.json().catch(() => null)) as AddBody | null;
  if (!botUsername) {
    const me = await tg(env, "getMe", {});
    if (!me.ok) return json({ ok: false, error: "bot_unavailable" }, 502);
    botUsername = me.result.username as string;
  }
  const suffix = `_by_${botUsername}`;
  const base = body?.name?.endsWith(suffix) ? body.name.slice(0, -suffix.length) : "";
  if (!body || !SET_BASE_RE.test(base) || !Array.isArray(body.stickers) ||
      body.stickers.length === 0 || body.stickers.length > MAX_STICKERS) {
    return json({ ok: false, error: "bad_request" }, 400);
  }
  const set = await tg(env, "getStickerSet", { name: body.name });
  if (!set.ok) return json({ ok: false, error: "set_gone" }, 404);
  const room = MAX_STICKERS - (Array.isArray(set.result?.stickers) ? set.result.stickers.length : 0);
  if (body.stickers.length > room) return json({ ok: false, error: "set_full", detail: `room for ${Math.max(room, 0)}` }, 400);
  let added = 0;
  for (const s of body.stickers) {
    const res = await tg(env, "addStickerToSet", {
      user_id: userId,
      name: body.name,
      sticker: {
        sticker: String(s.file_id),
        format: "static",
        emoji_list: (Array.isArray(s.emojis) && s.emojis.length ? s.emojis : ["🙂"]).slice(0, 20).map(String)
      }
    });
    if (res.ok) added++;
    else if (added === 0) return json({ ok: false, error: "add_failed", detail: res.description }, res.error_code === 429 ? 429 : 502);
  }
  return json({ ok: true, name: body.name, added });
}
