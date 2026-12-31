import assert from "node:assert/strict";
import test from "node:test";
import { handleWebCheck, linkCode } from "../src/telegramExport.ts";

const env = { TELEGRAM_BOT_TOKEN: "t", SERVER_CERT_SECRET: "server-secret", WEB_CHECK_KEY: "web-key" };

const ask = (code, key = "web-key", e = env) =>
  handleWebCheck(
    new Request("https://x/v1/tg/webcheck", {
      method: "POST",
      headers: { "X-Web-Key": key, "Content-Type": "application/json" },
      body: JSON.stringify({ code })
    }),
    e
  );

test("the website gets the user id of a code the bot sent", async () => {
  const code = await linkCode(8282981386, env);
  const res = await ask(code);
  assert.equal(res.status, 200);
  assert.deepEqual(await res.json(), { ok: true, user_id: 8282981386 });
  assert.equal((await ask(`  ${code}\n`)).status, 200);
});

test("only with the website's key, and only real codes", async () => {
  const code = await linkCode(42, env);
  assert.equal((await ask(code, "wrong")).status, 403);
  assert.equal((await ask(code, "")).status, 403);
  const tampered = code.slice(0, -1) + (code.endsWith("0") ? "1" : "0");
  assert.equal((await ask(tampered)).status, 400);
  assert.equal((await ask("SP-42-nothex")).status, 400);
  assert.equal((await ask(code, "web-key", { ...env, WEB_CHECK_KEY: undefined })).status, 503);
});
