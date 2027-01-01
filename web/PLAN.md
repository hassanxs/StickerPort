# StickerPort Web: plan

A public website at **https://stickerport.x.org.pk** that does what the StickerPort Android app does:
bring over Telegram and Signal packs, make stickers from photos, GIFs, videos and words, edit them,
and hand back a pack ready for WhatsApp or Telegram. It runs on our own VPS.

This file is the plan. It lives in `web/` next to the code it describes. Update it as decisions change.

## Decisions already made

| | Decision |
|---|---|
| Who it is for | Everyone (public). Needs limits, terms, a privacy policy and a way to report abuse |
| Address | `stickerport.x.org.pk` (DNS on Cloudflare, like `stickerport-proxy.x.org.pk`) |
| Server language | Python 3.12 with FastAPI |
| Website | TypeScript, Vite, React (decided in phase 1) |
| Look | Same as the app: its colours and light/dark themes (`res/values/colors.xml`), Manrope, the Porty logo (`ic_logo.xml` as `public/logo.svg`), 16px outlined cards, 20px violet hero card, 52px buttons with 14px corners, sticker tiles with a violet ring and tick. Motion as in the app: Porty's own Lottie files (`res/raw`, played with lottie-web, MIT) waving on the import card, the three onboarding scenes in How it works, running along the progress bar over drifting clouds, the "added" cheer when a pack is ready, unplugged when offline; shimmer skeletons; cards rise in, ticks pop. A living background: soft violet, pink and blue glows drifting behind the page, Porty's props (heart and star stickers, sparkles, hearts, clouds) bobbing and twinkling in the margins (`Backdrop.tsx`). Still frames when the visitor asks for reduced motion |
| Where the code lives | `web/` in this repository. The Android app stays where it is |
| Accounts | None in v1. Saved packs, styles and settings live in the browser (IndexedDB) |
| Files on the server | Deleted after 24 hours at the latest |
| HTTPS | Nginx Proxy Manager, which already owns ports 80/443 on the VPS (decided in phase 1, see below) |

## The one thing the web cannot do

A website cannot add a pack to WhatsApp. WhatsApp only takes packs from an installed app (Android's
ContentProvider, or an iPhone app). So every pack ends in one of these:

1. **Download .wastickers**: opens in StickerPort on Android, and in the common iPhone sticker apps.
2. **Download ZIP** of the WebP files and tray icon.
3. **Send to Telegram**: works fully from the web (see Telegram below).
4. **Open in the app**: a link and QR code that opens the pack in StickerPort on Android (a later phase).

Say this plainly on the site, so nobody expects a button that adds to WhatsApp.

## How it fits together

```
Browser (React)                      VPS (Docker Compose, stack "stickerport")
- editor on <canvas>         HTTPS   Cloudflare -> NPM (TLS) -> Caddy -> api (FastAPI) -> Redis -> worker(s)
- packs in IndexedDB   <----------->                                                      - rlottie (TGS)
- fonts as woff2                                                                   - ffmpeg (WebM, MP4, GIF)
                                                                                   - libwebp (encode)
                                                                                   - background removal model
                                     /data (uploads, outputs; cleaned every hour, gone after 24 h)
```

- **Cloudflare** in front (proxied DNS, SSL Full strict). Its free plan caps a request body at 100 MB.
- **Nginx Proxy Manager** (container `npm`, shared with the other sites on the VPS) gives HTTPS with
  Let's Encrypt and forwards to `stickerport-web:80` over the `npm_default` Docker network. This is
  how every site on the VPS is run, so the stack publishes no host port (Docker port mappings
  bypass UFW).
- **Caddy** (`stickerport-web`) runs inside the stack on plain HTTP: it serves the built website and
  sends `/api/*` to the api. No TLS of its own.
- **api**: uploads, jobs, Telegram and Signal lookups, downloads. Short requests only.
- **worker**: the conversions, from a Redis queue (arq or RQ), a few at once per CPU core.
- ffmpeg and the decoders run with time and memory limits, no network, in the worker container.

## What the app does, and where its code is

Port the behaviour, not the Android code. These files show exactly what each part does
(paths under `app/src/main/java/pk/org/x/stickerport/`):

| Feature | Android source to read |
|---|---|
| WhatsApp rules: 512x512, still <= 100 KB, animated <= 500 KB, <= 10 s, frames >= 8 ms, 3 to 30 per pack, tray 96x96 PNG | `engine/ConversionConfig.kt`, `engine/WhatsAppStickerValidator.kt` |
| Quality steps for animated stickers (fps and quality ladder, size prediction), quality setting Best/Balanced/Small | `engine/ConversionConfig.kt`, `engine/StickerConversionEngine.kt` |
| Decoding TGS, WebM (with see-through background), GIF, animated WebP, video clips | `engine/decoder/` |
| Frames to 512x512, timing | `engine/frame/` |
| Splitting packs over 30 into several | `engine/BatchPartitioner.kt` |
| Telegram packs (Bot API models, file downloads) | `data/network/TelegramBotApi.kt`, `data/network/model/TelegramModels.kt`, `data/network/FileDownloader.kt` |
| Signal packs (download and decrypt) | `data/signal/` |
| .wastickers read and write | `data/wastickers/WastickersArchive.kt` |
| Send to Telegram, add to Telegram packs | `data/telegram/TelegramSender.kt`, `worker/src/telegramExport.ts` |
| Emoji from words | `data/emoji/EmojiWords.kt`, `data/emoji/EmojiSuggester.kt` |
| Roman Urdu to Urdu | `data/urdu/RomanUrdu.kt`, `data/urdu/RomanUrduWords.kt` |
| Editor: crop, rotate, flip, mask brush, cutout | `ui/editor/CropView.kt`, `BrushView.kt`, `MaskEditor.kt`, `StickerEditorViewModel.kt` |
| Words: layout that fills the square, Urdu sized by ink, captions, outline | `ui/editor/StickerRenderer.kt` |
| Fonts (15 English, 9 Urdu), colours, motions | `ui/editor/StickerLook.kt`, `res/font/`, licences in `third_party/fonts/` |
| Moving words (15 motions, 24 frames at 50 ms) | `ui/editor/StickerAnimator.kt` |
| Frames (card, round, moon, mosque, ...) | `ui/editor/StickerFrame.kt` |
| Occasion stickers, many names | `ui/editor/Occasions.kt`, `StickerLook.kt` (`withName`, `StickerNames`) |
| Saved styles | `ui/editor/SavedStyles.kt` |
| Draw, emojis, bubbles | `ui/editor/DrawPanel.kt`, `DecorateView.kt`, `Decoration.kt`, `BubblePainter.kt`, `BubbleDialog.kt` |
| Colour picker | `ui/editor/ColorPicker.kt`, `ColorSwatches.kt` |
| Urdu keys | `ui/editor/UrduKeysView.kt`, `UrduTyping.kt` |
| Pack tools: rename, icon, emojis, reorder, merge, move, copy | `ui/selection/`, `data/repository/PackOrganizer.kt`, `PackEditor.kt` |
| Occasion reminders (calendar rules) | `reminder/OccasionReminders.kt` |

### Shared data

Word lists and tables that both the app and the site need (Roman Urdu words, emoji words, occasions,
frames, colours) should become JSON files in `shared/` at the repo root, read by the website and the
server. The app keeps its Kotlin copies for now; moving the app to read the JSON is a separate,
later change in the app session. Until then, any change to these lists must be made in both places.

## How each feature works on the web

| Feature | Web version |
|---|---|
| Import a Telegram pack by link | Server calls the Bot API directly with the bot token (env var). Cache packs by set name for a day. Queue file downloads to stay inside Telegram's rate limits |
| Import a Signal pack by link | Server downloads and decrypts (port of `data/signal/`) |
| Convert | Worker: decode, scale to 512x512, encode WebP with the same ladder until it fits, validate with the same rules as `WhatsAppStickerValidator`, make the tray icon. Packs over 30 are split like `BatchPartitioner` |
| Upload photos, GIFs, videos | Browser upload with size and type checks; video trim with a scrubber, up to 10 s |
| Editor | Runs in the browser on `<canvas>`: crop, rotate, flip, brush, text, fonts, colours, outline, frames, draw, emojis, bubbles. Still stickers are made in the browser; moving ones send the edit (look + frames) to the worker to encode |
| Background removal | On the server with an open model (rembg-style). **Check the model's licence first**: some good models are non-commercial only |
| Text stickers | Same layout rules as `StickerRenderer.TextLayout`, same 15 motions, frames, occasions, many names (one sticker each), saved styles |
| Urdu | Urdu keys on screen, Roman Urdu chip, Nastaliq and the other Urdu fonts as woff2 |
| Emoji suggestions | From words: yes. From the picture: later |
| My Packs | In IndexedDB: rename, tray icon, emojis, reorder, merge, move, copy, delete with undo |
| .wastickers | Open one (drag and drop) and download one |
| Send to Telegram | Telegram Login Widget gives the user's Telegram id; the server then creates or adds to `<name>_by_<bot>` packs with the bot. Needs BotFather `/setdomain stickerport.x.org.pk` (Hassan does this) |
| Reminders | Built 2027-01-01: Web Push (`reminders.py`, `Reminders.tsx`, `public/sw.js`). Same days and words as the app, Umm al-Qura dates via hijridate, sent at 9:00 and 21:00 Pakistan time once a day; tapping opens the text studio with that day's occasions first. Keys in the VPS .env (`SP_VAPID_*`); subscriptions in `data/push`. iPhones need the site on the Home Screen (manifest added) |

## Telegram: one bot, two users of it

The Cloudflare Worker (`worker/`) owns the bot's **webhook** (`/v1/tg/hook`). A bot can have only one
webhook, so the web server must **not** call `setWebhook` or use `getUpdates`. It may call every other
Bot API method (getStickerSet, getFile, createNewStickerSet, addStickerToSet, uploadStickerFile).
The bot token goes in the server's `.env` on the VPS. Never in git, never in logs.

## Limits for a public site

- Upload: at most 30 files per pack job, 20 MB per photo or GIF, 50 MB per video, 10 s used.
- Per visitor (by IP, through Cloudflare's `CF-Connecting-IP`): a few jobs at a time, a daily cap.
- Every upload is checked by its contents, not its name. Decoders run with timeouts.
- Files deleted when downloaded plus 1 hour, and never kept past 24 hours.
- No logs of file contents or Telegram user data beyond what a job needs.
- A report link on every shared pack page (when sharing exists) and an abuse email.

## Legal pages

The app's privacy policy says almost everything happens on the phone. The website is different:
uploads are processed on our server and deleted within 24 hours. Add a web section to
`docs/privacy-policy.html` and `docs/terms-of-service.html` (these are the GitHub Pages site, so
coordinate with the app session, or keep web-only pages under `web/` and link them). List the web
fonts and any model in the open source licences page.

## Phases

Each phase ends deployed and working on the VPS.

### Phase 1: setup

Status: code done (layout, Compose, hello page, CI); VPS checked 2026-12-31 (Ubuntu 24.04, Docker 29,
Compose v5, `npm_default` there). Deployed 2026-12-31 to `~/stickerport`: all four containers up,
Cloudflare record and NPM proxy host added by Hassan, `https://stickerport.x.org.pk` serves the site
and `/api/health` and `/api/health/worker` say ok. How to deploy:
`web/deploy/DEPLOY.md`. VPS facts (from the other sessions' notes): Contabo, `deploy@217.77.7.236`
over SSH with a key, user in the docker group, **no sudo**, stacks live in `~/<name>`.

VPS headroom (checked 2026-12-31 by the session that looks after the VPS): 6 vCPU, load about 13%;
11 GiB RAM with about 4.9 GiB free and **no swap** (a memory spike means an OOM kill); 42 GB disk
free. Neighbours that must not be slowed: the UniFi OS Server (a native, root-owned install on host
ports 8080/8443/8880/6789/11443; the live home-network controller, don't touch it), mailcow and the
TTS stack. So the worker is capped at 1.5 CPUs and 1.5 GB (`SP_WORKER_CPUS`, `SP_WORKER_MEM`), and
conversions must clean up their temp files.
- Check the VPS: CPU cores, memory, disk, Linux version, Docker and Compose. Install what is missing
  (ask Hassan before installing system packages or opening ports).
- `web/` layout: `web/frontend`, `web/server` (api + worker in one Python package), `web/deploy`
  (Compose file, Caddyfile, `.env.example`), `shared/` for the JSON data.
- Docker Compose with Caddy, api, worker, Redis. Hello page at `stickerport.x.org.pk` over HTTPS
  (DNS record in Cloudflare: Hassan adds it, or gives the session access).
- CI: a GitHub Actions workflow for `web/**` only (lint, tests, build). Web release tags are
  `web-v*`, never `v*`: `v*` tags start the Android release workflow.

### Phase 2: converter (first public release)

Status: code done and tested locally (63 server tests, 3 site tests, tried in a browser at phone and
desktop size against the real api and worker with a demo pack); deployed to the VPS 2026-12-31.
The api container reaches Signal's CDN and the Telegram Bot API. Still to do before calling the
phase done: Hassan adds `SP_TELEGRAM_BOT_TOKEN` to the VPS `.env`, then convert a real Telegram and
a real Signal pack on the public site.

How it was built (port of the app's `engine/`, `data/network/`, `data/signal/`, `data/wastickers/`):
- `convert/rules.py` WhatsApp rules, quality settings, the animated ladder and its size prediction,
  the validator (reads ANMF frame delays), the 3..30 pack split.
- `convert/decode.py` detection by first bytes; TGS with rlottie-python; WebM and video with ffmpeg
  (libvpx decoders keep the see-through background; timeout, local file only); GIF and animated
  WebP with Pillow, re-timed onto the fps clock.
- `convert/encode.py` still: lossless, else the best lossy quality under the limit; animated:
  Pillow's WebP writer (libwebp's WebPAnimEncoder, as in the app) with the same ladder search and
  the app's "nudge the last frame" trick, since libwebp merges identical frames into a still.
  Tray icon: 96x96 PNG under 50 KB.
- `sources/` Telegram Bot API (getStickerSet, getFile; never setWebhook or getUpdates; httpx
  request logging is off because its URLs hold the token) and Signal (download, HKDF + AES-CBC +
  HMAC, manifest protobuf).
- `jobs.py` the worker job: download (4 at a time), convert one by one, split, write a
  `.wastickers` per pack and one ZIP. A pack is animated if any chosen sticker moves; still pictures
  in it are held over two frames (as in the app). Hourly cleanup: files go an hour after download,
  everything after 24 h.
- api: `POST /api/sources` (open a link; Telegram packs cached by name for a day), `GET
  /api/sources/{id}/preview/{n}`, `POST /api/jobs`, `GET /api/jobs/{id}`, `GET
  /api/jobs/{id}/files/{name}`. Limits per visitor (hashed address): 2 jobs at once, 40 a day, up to
  120 stickers a job. No access log.
- `web/server/scripts/dev_demo.py` runs the api and worker locally on an in-memory Redis with a
  demo pack, for trying the site without Redis, Telegram or Signal.

To check or do later:
- rlottie-python is LGPL-2.1 (used unmodified, on our server): list it on the licences page with
  Pillow, ffmpeg and libwebp (phase 6).
- `CF-Connecting-IP` can be faked by anyone who reaches the VPS without Cloudflare; phase 6 should
  only trust it from Cloudflare (or NPM's real-IP settings).
- Pure noise photos can't always fit Small (40 KB); the app behaves the same.
- Paste a Telegram or Signal link, see the stickers, pick them, convert with progress, download
  .wastickers or ZIP. Quality setting. Packs over 30 split.
- Tests: conversion of still, TGS, WebM and GIF samples, every output checked against the WhatsApp
  rules; size ladder tests.

### Phase 3: make your own

Built in three parts. Part 1 (uploads) built 2027-01-01, not deployed yet: a "Make your own" tab
(`OwnPack.tsx`): photos, GIFs, animated WebP, TGS and videos dropped, pasted or chosen, uploaded a
few at a time (`POST /api/uploads`, checked by contents, 20 MB per picture, 50 MB per video, 300
uploads a visitor a day, kept 3 hours), reordered by dragging, videos trimmed with the app's
two-handle dialog (`TrimDialog.tsx`, 0.5 to 10 s, default the first 3 s), then made into a pack by
the same worker (`POST /api/own-jobs`, 3 to 30 stickers, video clip passed to ffmpeg).

Parts 2 and 3 (text stickers) built 2027-01-01: `src/sticker/` ports StickerLook, StickerRenderer
(TextLayout, ink-sized Urdu, die-cut outline, captions), FramePainter, StickerAnimator (15 motions,
24 frames at 50 ms), Occasions, StickerNames and SavedStyles with the same constants and names. The
24 fonts are the app's own files (`public/fonts/sticker`) plus Fontsource copies of the Android
families (Roboto Black, Noto Serif, Roboto Condensed, Noto Sans Mono, Coming Soon, Dancing Script);
variable fonts keep their real weights. The studio (`TextStudio.tsx`) has words with the Urdu font
switch, names (one sticker each, up to 30), fonts, colours with any-colour picker and code, outline,
frames, motions, saved styles (12, in localStorage) and the 15 occasion stickers. Still words upload
as a 512 px PNG; moving words as one PNG with the 24 frames stacked (`POST /api/uploads?frames=24`),
which the worker cuts up and encodes like any animation. To check: picture tests against the app's
renders, and emoji in frames come from the visitor's system font (Windows shows the flag as "PK").
Text stickers are drawn in a Web Worker (`sticker/worker.ts`, `sticker/client.ts`) on
OffscreenCanvas with the worker's own fonts, the same code as on the page (falling back to the
page where workers can't draw): two moving "wave" stickers block the page for 0 ms instead of
1.4 s, and come out pixel for pixel the same. Uploads of browser-made strips are small: frames the
same as the one before are merged (their times added) and the strip goes as WebP at quality 0.9
where the browser can make it (else PNG; WebP is used up to 31 frames, its 16383 px limit): about
150 to 750 KB instead of 1.5 to 2.5 MB for moving words.
- Upload photos, GIFs, videos; trim videos; convert. Text stickers with fonts, colours, outline,
  motions, frames, occasions, many names, saved styles, colour picker.

### Phase 4: full editor

Built 2027-01-01 (`Editor.tsx`, `sticker/edit.ts`, `sticker/urdu.ts`, `UrduTools.tsx`): an Edit
button on photo tiles opens the app's editor: crop box with corner handles, rotate, flip; erase and
bring back with a brush (erased parts show faintly, 12 undo steps, start over); top and bottom text
with fonts and colours; outline and frames; pen lines, the app's 36 emojis and speech, thought and
shout bubbles, moved by dragging and sized and turned by a corner handle or two fingers. Urdu keys
(the app's layout) and the Roman Urdu chip in the text studio and the editor; emoji-from-words is
ported for Telegram sending. Word lists come from the app by `scripts/port_data.py`. Background
removal runs U²-Net (Apache-2.0) in the worker (`cutout.py`, `POST /api/cutout`); the model
(`~/stickerport/models/u2net.onnx`, 176 MB, sha256 8d10d2f3…b491, from rembg's release v0.0.0) was
put on the VPS 2027-01-01 with Hassan's OK. Live: about 4 s a picture, worker about 0.5 GB idle and
under 1 GB while cutting (memory pool off). GIFs, animated WebP, TGS and video clips are edited frame by frame too (2027-01-01), like the
app's AnimatedSource and composeMoving: `GET /api/uploads/<id>/frames` (`editframes.py`) gives up
to 60 frames (videos at 15 fps within the chosen clip, opened from the trim dialog's Edit), every
edit is applied to each frame with one frame box for all, the preview plays each frame for its own
time, and the result goes back as a strip with one time per frame (`?durations=`). Background
removal is left out for moving pictures, as in the app. Not done: emoji suggestions from the
picture (the app uses ML Kit on the phone).
- Crop, rotate, flip, background removal and brush, draw, emojis, bubbles, top and bottom text,
  Urdu keys, Roman Urdu, emoji suggestions from words.

### Phase 5: Telegram and pack tools

Built 2027-01-01. My Packs (`MyPacks.tsx`, `packs/`): every finished pack is kept in the browser
(IndexedDB) with its stickers and emojis; rename, author, tray icon from any sticker, emojis per
sticker, drag to reorder, delete with undo, move or copy stickers to another pack of the same kind
(or a new one), merge, delete a pack with undo, download as .wastickers (split 3..30 like the app,
tray made in the browser), and open a .wastickers file (drop or choose). Send to Telegram
(`TelegramSend.tsx`, `tgsend.py`): Telegram Login Widget checked with the bot token, a signed
30-day session in the browser, the worker uploads each sticker (still ones as static WebP, moving
ones as VP9 WebM video stickers up to 3 s and 256 KB, which the app doesn't do) and makes
`<name>_by_<bot>` with emojis from the source pack or the words. BotFather `/setdomain` done
(Hassan, 2027-01-01). telegram.org (the widget's script and frame) is blocked on some networks,
Pakistan's included, so the site also takes the app's link code: any message to the bot gets an
`SP-<id>-<mac>` code from the Cloudflare worker. The worker's SERVER_CERT_SECRET was made at random
and never kept, so the worker checks codes for the site instead: `POST /v1/tg/webcheck` with the
key both share (`WEB_CHECK_KEY` on the worker, `SP_WEB_CHECK_KEY` in the VPS .env, which is where
its copy is kept). The app and its codes are unchanged.
- Telegram login, send a pack to Telegram, add to an existing Telegram pack.
- My Packs tools. Open a .wastickers file.

### Phase 6: hardening and launch

Built 2027-01-01. The visitor's address now comes from NPM's X-Real-IP (Caddy passes it as
X-SP-Peer; visitors can't set it), and CF-Connecting-IP counts only when that peer is a Cloudflare
address; before this, every visitor shared NPM's address for the limits. Limits: 2 jobs at a time
and 40 a day, 300 uploads and 60 background removals a day, 60 pack links an hour. Caddy sends a
Content-Security-Policy (own scripts, plus telegram.org's login) and HSTS. The site has its own
privacy, terms and licences pages (now static pages, see "Search and guide pages"; licence texts in
`public/licences/`). Errors can go
to a Telegram chat with `SP_ALERT_CHAT_ID` in the VPS .env (Hassan). Left for Hassan: a link to the
web tool from the app's site (`docs/index.html` is outside the web session), an uptime check, and a
copy of the VPS .env kept somewhere safe.
- Rate limits, cleanup job, error alerts (can post to Hassan on Telegram like the app's crash reports,
  via the existing CRASH_CHAT_ID setup), uptime check, backups of config.
- Legal pages, licences page, link from the app's website (`docs/index.html`) to the web tool.

## Search and guide pages (SEO)

Built 2027-01-01. The app is one page at `/` that needs JavaScript, so search engines saw little.
`frontend/scripts/pages.mjs` holds the text of plain HTML pages and writes them before every build
(`npm run build` and `npm run dev` run it; the written files are git-ignored):

- Guides: `/telegram-stickers-to-whatsapp/`, `/signal-stickers-to-whatsapp/`,
  `/make-whatsapp-stickers/`, `/text-stickers/`, `/urdu-stickers/`, `/eid-mubarak-stickers/`,
  `/animated-whatsapp-stickers/`, `/send-stickers-to-telegram/`; plus `/faq/` and `/about/`.
- Privacy, terms and licences moved from `Legal.tsx` (gone) to `/privacy/`, `/terms/`,
  `/licences/`; old `#privacy` style links forward there.
- Each page: its own title, description, canonical, Open Graph, breadcrumb, and JSON-LD
  (BreadcrumbList, WebPage, plus HowTo and FAQPage where the page has steps or questions). The
  home page has WebSite, WebApplication and MobileApplication, and a `<noscript>` with guide links.
- `public/robots.txt` (everything but `/api/`), `sitemap.xml` (written with the pages), and a real
  404 from Caddy with `404.html` (before, every address returned the app with 200).
- Change a page's facts in `pages.mjs` when the feature changes, and its `UPDATED` date.

Blog (static, same design): one Markdown file per article in `frontend/content/blog/`, with a
header (title, description, date, optional updated, guide, tags). The build makes `/blog/`, each
`/blog/<slug>/` (BlogPosting and BreadcrumbList JSON-LD), `/blog/feed.xml` (RSS) and adds them to
the sitemap. An article dated in the future stays hidden until a build on or after that day.
Articles stay about the app's own subjects: moving packs between WhatsApp, Telegram and Signal,
making stickers, fixes, Urdu and occasion stickers. Plan: one a day, then see if more or fewer.

The Android app buttons go to `/api/app/download`, which redirects to the APK of the app's latest
GitHub release (looked up once an hour, cached in Redis; web-v* releases are never "latest"). The
footer links the GitHub repository.

Left for Hassan: add the site to Google Search Console and Bing Webmaster Tools and submit
`https://stickerport.x.org.pk/sitemap.xml`; turn on Cloudflare's proxy (orange) for speed.

## Checks before calling a phase done

- Lint and tests pass (ruff and pytest for the server; eslint, type check and tests for the site).
- Picture tests: renders of text stickers compared with the app's renders for the same look.
- Tried in a real browser on a phone-sized and a desktop-sized window.
- Deployed to the VPS and tried at the public address.

## Layout

```
web/
  PLAN.md          this file
  frontend/        React + Vite site; its Dockerfile builds it into a Caddy image
  server/          Python package stickerport_web: api.py (FastAPI), worker.py (arq), config.py
  deploy/          docker-compose.yml, Caddyfile, .env.example, DEPLOY.md
shared/            JSON data shared with the app
.github/workflows/web-ci.yml   lint, tests, build, image build, Caddyfile check
```

Settings come from environment variables prefixed `SP_` (see `web/deploy/.env.example`).

## Working beside the app session

The Android app is worked on in another session in this same folder. To keep out of each other's way:

- The web session edits only `web/`, `shared/` and web-only workflow files
  (`.github/workflows/web-*.yml`). Anything else (app code, `worker/`, `docs/`, `README.md`,
  `CHANGELOG.md`) is changed only after asking Hassan.
- Commit only the files you changed (`git add web shared ...`), never `git add -A`. Never commit
  `handoff/`, `.env` files or secrets.
- Don't switch branches or rebase in this folder; both sessions share it. Pull before pushing.
- Push and deploy only when Hassan asks.
