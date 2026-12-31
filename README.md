<p align="center">
  <img src="assets/header.png" alt="StickerPort: sticker packs, ready for WhatsApp" width="100%"/>
</p>

<p align="center"><b>StickerPort</b> moves Telegram sticker packs and your own pictures into WhatsApp, right on your Android phone.</p>

<p align="center">
  <a href="https://github.com/hassanxs/StickerPort/releases/latest"><b>Download the APK</b></a> ·
  <a href="CHANGELOG.md">Changelog</a> ·
  <a href="https://hassanxs.github.io/StickerPort/privacy-policy.html">Privacy policy</a>
</p>

## Why StickerPort

You found the perfect sticker pack on Telegram, and your friends are on WhatsApp. StickerPort carries the pack across: paste the link, pick your stickers, tap **Add to WhatsApp**. You can also make your own stickers from photos, videos or words. Porty, the little sticker on the home screen, keeps you company while it works.

## What it does

| | |
|---|---|
| **Telegram packs** | Paste or share a `t.me/addstickers` link, then convert the whole pack or just the first 30 |
| **Send to Telegram** | Turn a pack into your own Telegram sticker pack through the StickerPort bot (still stickers); send it again later to add its new stickers |
| **Signal packs** | Paste or share a `signal.art/addstickers` link; the pack comes through the proxy and opens with the key in the link |
| **Every format** | Still, animated (TGS) and video (WebM) stickers, plus photos, PNG, WebP, GIF and your own videos (trimmed to the part you choose) |
| **Fast** | 12 downloads and up to 4 conversions run at once, and conversion carries on in the background |
| **.wastickers files** | Save a pack as a `.wastickers` file or send it to a friend, and open ones made by other sticker apps |
| **Sticker editor** | Crop, rotate and flip, remove the background on the phone and touch it up with a brush, add words in fifteen English fonts and nine Urdu ones (Nastaliq, Gulzar, Naskh, Ruqaa, Kufi and more) in any colour, an outline in any colour, and frames (moon, mosque, hearts, flag and more) around photos too. Save a look as a style and put it on any sticker in one tap |
| **Text stickers** | Type a few words and get a sticker that fills the space, still or moving (typing, bounce, wiggle, pop in, slide, drop, heartbeat, swing, jelly, wave, shake, flip, neon, colours), with frames such as moon, mosque, hearts and flag. Ready-made occasion stickers for Eid, Jumma, Ramadan, weddings, Pakistan Day and birthdays, and one copy for each name you type (Ammi, Abbu, Ali). Optional reminders before Jumma, Ramadan, Eid, 23 March and 14 August. Urdu words switch to a Nastaliq font by themselves. Built-in Urdu keys, and Roman Urdu ("yaar kamal ho gaya") turned into Urdu script with a tap |
| **Emoji suggestions** | New stickers get emojis from their words or from what is in the picture, worked out on the phone; Suggest emojis fills in a whole pack |
| **Draw and decorate** | Draw with a pen, add emojis and speech, thought or shout bubbles you can move, resize and turn, and top and bottom meme text |
| **GIFs and videos** | The editor works on GIFs, moving stickers and video clips too |
| **Bin** | Deleted packs wait a week before they go, with Undo |
| **Share into StickerPort** | Share photos, GIFs or videos from your gallery or a chat; a single photo opens straight in the editor |
| **Edit packs** | Rename packs and pick their icon, set emojis, edit pictures, remove, reorder, add, copy and move stickers, merge packs, and check Telegram for stickers added since |
| **Big packs** | Split into WhatsApp packs of 3 to 30 stickers, each with its own name, author and icon |
| **In your control** | Stop, resume and retry at any point. Converted stickers are kept |
| **Quality** | Best quality, Balanced or Smallest files for the stickers you make |
| **Private** | No ads, no account, no tracking. Conversion happens on your phone and your pictures are never uploaded. After a crash the app asks before sending a report |
| **Backup** | Save every pack in one `.stickerport` file and restore it on a new phone, emojis and order included |
| **Updates** | Checks GitHub Releases when the app opens and about twice a day while it is closed, with a notification and an in-app notice, and verifies the APK signature before installing |

## Get started

1. Install the [latest APK](https://github.com/hassanxs/StickerPort/releases/latest) on Android 11 or later.
2. Paste a Telegram sticker pack link, or pick 3 to 30 of your own pictures.
3. Choose your stickers and tap **Add to WhatsApp**.

## Screenshots

| Intro | Home | Your pictures |
|:---:|:---:|:---:|
| <img src="screenshots/onboarding.png" alt="Intro screen with Porty on a paper plane" width="250"/> | <img src="screenshots/home.png" alt="Home screen with Porty waving" width="250"/> | <img src="screenshots/manual.png" alt="Make a pack from your pictures" width="250"/> |

## Build it yourself

| Needed | Version |
|---|---|
| JDK | 17 |
| Android SDK | 36 (runs on 30 and later) |
| NDK and CMake | CMake 3.22.1, for the `libwebp` bridge |
| Node.js | 22.18 or later, only for the proxy |

```bash
git clone https://github.com/hassanxs/StickerPort.git
cd StickerPort
./gradlew detekt lintDebug testDebugUnitTest assembleDebug
```

On Linux and macOS, run `chmod +x gradlew` first.

Copy [local.properties.example](local.properties.example) to `local.properties` and fill in:

| Setting | Purpose |
|---|---|
| `PROXY_BASE_URL` | Your proxy Worker (see below). Without it, importing from Telegram is off |
| `GITHUB_REPO` | `owner/repo` whose GitHub Releases the in-app updater checks. Without it, update checks are off |
| `SITE_URL` | Where `docs/` is hosted (privacy policy, terms, licences). Defaults to the repo's GitHub Pages address |
| `KEYSTORE_FILE`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` | Sign `./gradlew assembleRelease` |

### The Telegram proxy

Telegram requests go through a Cloudflare Worker in [`worker/`](worker/), so the bot token never ships in the APK. Signal sticker files pass through it too (`/v1/signal/`), still encrypted, so Signal packs work where Signal is blocked. Sending packs to Telegram uses `/v1/tg/`: the bot replies to /start with a signed link code, and the Worker points the bot's webhook at itself. Each install signs its requests with its own key, and the Worker limits how many requests it accepts.

1. Set the secrets and deploy:
   ```bash
   cd worker
   npm install
   npx wrangler secret put TELEGRAM_BOT_TOKEN
   npx wrangler secret put SERVER_CERT_SECRET
   npm test
   npx wrangler deploy
   ```
2. Set `PROXY_BASE_URL` in `local.properties` to your Worker's address.
3. Optional: to change the app's registration key, make a new P-256 key pair. Put the public key in `APP_REG_PUB_SPKI` ([wrangler.toml](worker/wrangler.toml)) and the private key in [auth_key.h](app/src/main/cpp/auth_key.h), encoded the way that file decodes it. Then deploy and build again.

### Releases

Every push is built and tested on GitHub. To publish a version, set `versionName` in `app/build.gradle.kts`, add its section to `CHANGELOG.md`, then push a matching tag:

```bash
git tag v1.2.0
git push origin v1.2.0
```

The release workflow builds, signs and publishes the APK, using the changelog section as release notes. It needs these, under **Settings → Secrets and variables → Actions**:

| Name | Kind | What it is |
|---|---|---|
| `KEYSTORE_BASE64` | Secret | Your signing key (`.jks`) encoded as base64 |
| `KEYSTORE_PASSWORD` | Secret | The keystore password |
| `KEY_PASSWORD` | Secret | The key password (usually the same) |
| `PROXY_BASE_URL` | Variable | Your proxy address |
| `KEY_ALIAS` | Variable | Optional; defaults to `stickerport` |

### Porty

Porty is drawn in code. `python assets/mascot/build.py` rebuilds his animations into `app/src/main/res/raw`, and `python assets/mascot/icons.py` rebuilds the app icon and logo.

## More

- [How conversion works](assets/docs/animated_pipe.md): formats, limits and quality steps
- [Contributing](CONTRIBUTING.md): setup, code layout and pull requests

Made by Hassan Latif. MIT License, see [LICENSE](LICENSE). Built with [libwebp](https://developers.google.com/speed/webp) and [Lottie](https://github.com/airbnb/lottie-android), following WhatsApp's [sticker sample](https://github.com/WhatsApp/stickers).
