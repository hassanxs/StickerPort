# Deploying StickerPort Web

Runs on the Contabo VPS next to the other stacks, the same way they are run:

```
Cloudflare (proxied, SSL Full strict)
  -> Nginx Proxy Manager (container "npm", owns 80/443, Let's Encrypt)
    -> stickerport-web:80 (Caddy: the built site, /api -> stickerport-api:8000)
         -> stickerport-api  -> stickerport-redis -> stickerport-worker
```

- Stack folder on the VPS: `~/stickerport` (user `deploy`, in the docker group, no sudo).
- No host ports are published. NPM reaches `stickerport-web` by container name on `npm_default`.
- Secrets live only in `~/stickerport/web/deploy/.env` on the VPS (chmod 600).

## First time

1. **DNS (Hassan, Cloudflare):** `A stickerport -> 217.77.7.236`. Leave it **DNS only (grey)** until
   NPM has the certificate, then switch to **Proxied (orange)**. SSL/TLS mode Full (strict).
2. **Code (Claude, when asked):** copy the committed `web/` to `~/stickerport/web` on the VPS, and
   create `.env` from the example (no secrets in it yet):
   `git archive HEAD web | ssh deploy@217.77.7.236 'mkdir -p ~/stickerport && tar -x -C ~/stickerport && cd ~/stickerport/web/deploy && cp --update=none .env.example .env && chmod 600 .env'`
3. **Secrets (Hassan):** on the VPS, edit `~/stickerport/web/deploy/.env` and fill in
   `SP_TELEGRAM_BOT_TOKEN`, then `docker compose up -d` in that folder so api and worker pick it up.
   Without it the site starts and Signal packs work, but Telegram links say Telegram import isn't
   set up. Also `SP_WEB_CHECK_KEY` = the Cloudflare worker's `WEB_CHECK_KEY` secret (one random value set in
   both), so visitors where telegram.org is blocked can log in with the code the bot sends.
4. **Background removal model (Claude, once Hassan approves the download):** create
   `~/stickerport/models` as `deploy` *before* the first `docker compose up` (Compose would make it
   as root otherwise), then put U²-Net there as `u2net.onnx` (176 MB, Apache-2.0, from the rembg
   project's GitHub release `v0.0.0`). Without it the site works and the editor says background
   removal isn't set up; the brush still works.
5. **Start (Claude):** `cd ~/stickerport/web/deploy && docker compose up -d --build`
6. **Proxy host (Hassan, NPM UI):** Proxy Hosts -> Add -> `stickerport.x.org.pk`, forward
   `http` / `stickerport-web` / `80`, Block Common Exploits on, Websockets on. SSL tab: request a new
   Let's Encrypt certificate, Force SSL, HTTP/2.
7. **Check:** `https://stickerport.x.org.pk/api/health` and `/api/health/worker` both say ok, then open
   a Signal and a Telegram pack link on the site and convert them.

## Update

Copy `web/` again (step 2; `.env` is kept), then `docker compose up -d --build` in `~/stickerport/web/deploy`.

## Check from the VPS without NPM

```
docker run --rm --network npm_default curlimages/curl -s http://stickerport-web/api/health
docker run --rm --network npm_default curlimages/curl -s http://stickerport-web/api/health/worker
```

## Local run

Needs Docker. Create the network once (`docker network create npm_default`), copy `.env.example`
to `.env`, then `docker compose up --build` and add a `ports: ["8080:80"]` override for `web`.
Without Docker: `uv run uvicorn stickerport_web.api:app` in `web/server` and `npm run dev` in
`web/frontend` (the dev server proxies `/api` to port 8000).
