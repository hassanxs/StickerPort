// The site's static pages: guides, FAQ, about and the legal pages, written as plain HTML so they
// load fast and read well for people and search engines without running any JavaScript.
// `node scripts/pages.mjs` writes each page to <slug>/index.html, plus 404.html and
// public/sitemap.xml; `npm run build` runs it first. Page text lives here, in one place.

import { existsSync, mkdirSync, readdirSync, readFileSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import { marked } from "marked";

export const SITE = "https://stickerport.x.org.pk";
const ROOT = join(dirname(fileURLToPath(import.meta.url)), "..");
const REPO = "https://github.com/hassanxs/StickerPort";
const APP = "/api/app/download";
const UPDATED = "2027-01-01";

const esc = (s) => s.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;");

const GUIDES = [
  ["telegram-stickers-to-whatsapp", "Telegram stickers to WhatsApp"],
  ["signal-stickers-to-whatsapp", "Signal stickers to WhatsApp"],
  ["make-whatsapp-stickers", "Make WhatsApp stickers from photos and videos"],
  ["text-stickers", "Text stickers with moving words"],
  ["urdu-stickers", "Urdu stickers"],
  ["eid-mubarak-stickers", "Eid, Jumma and occasion stickers"],
  ["animated-whatsapp-stickers", "Animated WhatsApp stickers"],
  ["send-stickers-to-telegram", "Send your stickers to Telegram"],
];

const steps = (list) => `<ol class="guide-steps">${list.map((s) => `<li><span>${s}</span></li>`).join("")}</ol>`;
const faqList = (faq) =>
  `<div class="faq">${faq.map(([q, a]) => `<details><summary>${esc(q)}</summary><p>${a}</p></details>`).join("")}</div>`;
const strip = (html) => html.replace(/<[^>]+>/g, "");

/** Each page: where it lives, what search results show, and its content. */
export const PAGES = [
  {
    slug: "telegram-stickers-to-whatsapp",
    title: "Telegram stickers to WhatsApp, free and online | StickerPort",
    description:
      "Move a Telegram sticker pack to WhatsApp: paste the t.me/addstickers link, pick stickers and get a WhatsApp pack. Animated and video stickers too. Free.",
    eyebrow: "Guide",
    h1: "How to move Telegram stickers to WhatsApp",
    lead: "WhatsApp can't read Telegram's sticker files, so a pack has to be converted first. StickerPort does that for free: paste the pack's link and you get a WhatsApp pack back, with animated and video stickers kept moving.",
    cta: ["Convert a Telegram pack", "/"],
    howto: [
      "In Telegram, open the pack, tap its name, then <strong>Share</strong> and copy the link. It looks like <code>https://t.me/addstickers/PackName</code>.",
      "Open <a href=\"/\">StickerPort</a> and paste the link in <strong>From a link</strong>, then tap <strong>Open</strong>.",
      "Pick the stickers you want (all are picked at first), and choose Best, Balanced or Small quality.",
      "Tap <strong>Convert</strong>. Packs over 30 stickers are split into several WhatsApp packs, because WhatsApp allows 30 in one.",
      "Download the <strong>.wastickers</strong> file and open it in the StickerPort Android app (or a sticker app on iPhone), which adds it to WhatsApp.",
    ],
    sections: [
      ["Still, animated and video stickers", "<p>Telegram has three kinds of stickers: still pictures (WebP), animated stickers (TGS, a Lottie animation) and video stickers (WebM). StickerPort turns all three into WhatsApp's format: 512 by 512 pixels, still ones under 100 KB, moving ones under 500 KB and up to 10 seconds. See-through backgrounds stay see-through.</p>"],
      ["Why you get a file", "<p>WhatsApp only adds sticker packs that come from an app on your phone; no website can add them directly. That's why StickerPort gives you a <code>.wastickers</code> file. The <a href=\"" + APP + "\">StickerPort Android app</a> opens it and hands the pack to WhatsApp.</p>"],
      ["Keep your packs", "<p>Every pack you convert is kept in <a href=\"/#packs\">My packs</a>, in your own browser, so you can rename it, change its tray icon, reorder it or download it again later.</p>"],
    ],
    faq: [
      ["Is it free?", "Yes. There is no account, no sign-up and no watermark."],
      ["Does it work with any Telegram pack?", "Any public pack with a t.me/addstickers link. Custom emoji packs are not sticker packs and can't be added to WhatsApp."],
      ["Why are some packs split?", "WhatsApp packs hold 3 to 30 stickers, so a pack of 45 becomes two WhatsApp packs."],
    ],
  },
  {
    slug: "signal-stickers-to-whatsapp",
    title: "Signal stickers to WhatsApp, free online converter | StickerPort",
    description:
      "Move a Signal sticker pack to WhatsApp: paste the signal.art link, pick the stickers, and download a WhatsApp pack. Free, no account.",
    eyebrow: "Guide",
    h1: "How to move Signal stickers to WhatsApp",
    lead: "Signal packs are shared as signal.art links and their files are encrypted with a key in that link. StickerPort downloads and decrypts the pack, converts each sticker, and gives you a WhatsApp pack.",
    cta: ["Convert a Signal pack", "/"],
    howto: [
      "In Signal, open the pack and share it, or copy a link like <code>https://signal.art/addstickers/#pack_id=…&amp;pack_key=…</code>.",
      "Paste the whole link in <a href=\"/\">StickerPort</a> and tap <strong>Open</strong>. Keep the part after <code>#</code>: it holds the pack's key.",
      "Pick the stickers and quality, then tap <strong>Convert</strong>.",
      "Download the <strong>.wastickers</strong> file and open it in the StickerPort Android app to add it to WhatsApp.",
    ],
    sections: [
      ["Animated Signal stickers", "<p>Signal's animated stickers come out as moving WhatsApp stickers, trimmed to WhatsApp's 10 seconds and 500 KB where needed.</p>"],
      ["Private by design", "<p>The pack key is used only to open the pack's files on our server, and converted files are deleted within a day. Read the <a href=\"/privacy/\">privacy page</a> for details.</p>"],
    ],
    faq: [
      ["My Signal link doesn't open", "Make sure you copied the whole link, including everything after the # sign: without the pack key the stickers can't be opened."],
      ["Can I also make my own stickers?", "Yes, with <a href=\"/make-whatsapp-stickers/\">Make your own</a>."],
    ],
  },
  {
    slug: "make-whatsapp-stickers",
    title: "Make WhatsApp stickers from photos, GIFs and videos | StickerPort",
    description:
      "Turn your photos, GIFs and video clips into a WhatsApp sticker pack online: crop, remove the background, add words, emojis and outlines. Free, no account.",
    eyebrow: "Make your own",
    h1: "Make WhatsApp stickers from your photos, GIFs and videos",
    lead: "Choose up to 30 pictures, GIFs or short videos and StickerPort turns them into one WhatsApp pack. Videos and GIFs become moving stickers, and the editor lets you make each one exactly how you want.",
    cta: ["Make your own stickers", "/#make"],
    howto: [
      "Open <a href=\"/#make\">Make your own</a> and drop, paste or choose your photos, GIFs and videos.",
      "For a video, tap <strong>Trim</strong> and pick up to 10 seconds. Tap <strong>Edit</strong> on any picture, GIF or clip to change it.",
      "Give the pack a name, choose a quality and tap <strong>Make … stickers</strong>.",
      "Download the .wastickers file and open it in the StickerPort Android app to add it to WhatsApp.",
    ],
    sections: [
      ["The sticker editor", "<ul><li><strong>Crop, rotate and flip.</strong></li><li><strong>Remove the background</strong> automatically, then erase or bring back parts with a brush.</li><li><strong>Words</strong> at the top and bottom, in 24 fonts including Urdu Nastaliq.</li><li><strong>A white outline</strong> like a cut-out sticker.</li><li><strong>Draw</strong>, and add emojis and speech, thought or shout bubbles.</li></ul><p>GIFs and video clips are edited frame by frame: every edit is applied to each frame, and each keeps its timing.</p>"],
      ["What WhatsApp needs", "<p>WhatsApp packs hold 3 to 30 stickers of 512 by 512 pixels. Still stickers must be under 100 KB and moving ones under 500 KB and 10 seconds. StickerPort checks every sticker against these rules and makes it smaller when needed.</p>"],
    ],
    faq: [
      ["Which files can I use?", "Photos (JPEG, PNG, WebP), GIFs, animated WebP, Telegram TGS files, and videos such as MP4 and WebM. Pictures up to 20 MB, videos up to 50 MB."],
      ["Are my photos kept?", "No. Uploads are deleted within 3 hours, and converted packs within a day. See <a href=\"/privacy/\">privacy</a>."],
    ],
  },
  {
    slug: "text-stickers",
    title: "Text stickers for WhatsApp with moving words | StickerPort",
    description:
      "Write your own WhatsApp text stickers: words that fill the sticker, 24 fonts, colours, outlines, frames and 14 motions like bounce, wave and neon. Free online.",
    eyebrow: "Text stickers",
    h1: "Make WhatsApp text stickers, still or moving",
    lead: "Type a few words and they grow to fill the sticker. Pick a font, colours and a frame, make them move, and add names to get one sticker for each person.",
    cta: ["Write a text sticker", "/#make"],
    sections: [
      ["Fonts, colours and frames", "<p>Choose from 24 fonts, from bold meme and cartoon styles to handwriting, and nine Urdu fonts including Nastaliq. Use any colour with the colour picker, add a die-cut outline, and put the words in a card, a circle, or a frame with a moon, a mosque, stars, hearts, flowers, the flag or party poppers.</p>"],
      ["14 motions", "<p>Bounce, wiggle, pop in, typing, slide in, drop, heartbeat, swing, jelly, wave, shake, flip, neon and changing colours. Moving words become animated WhatsApp stickers that loop.</p>"],
      ["One sticker for every name", "<p>Type several names separated by commas, such as <em>Ammi, Abbu, Ali</em>, and you get one sticker for each, with the name on its own line under your words.</p>"],
      ["Saved styles", "<p>Save a look you like (font, colours, outline, frame and motion) and use it again on new words.</p>"],
    ],
    faq: [
      ["Can I write in Urdu?", "Yes. Type in Urdu, use the on-screen Urdu keys, or write Roman Urdu and tap the chip to change it to Urdu script. See <a href=\"/urdu-stickers/\">Urdu stickers</a>."],
    ],
  },
  {
    slug: "urdu-stickers",
    title: "Urdu stickers for WhatsApp in Nastaliq | StickerPort",
    description:
      "Make Urdu WhatsApp stickers in Nastaliq and eight more Urdu fonts. Urdu keys on screen, Roman Urdu to Urdu script, Eid and Jumma stickers ready to send.",
    eyebrow: "اردو",
    h1: "Urdu stickers for WhatsApp",
    lead: "Write Urdu words in Nastaliq or eight other Urdu fonts, sized by the letters themselves so they fill the sticker neatly. No Urdu keyboard needed.",
    cta: ["Write an Urdu sticker", "/#make"],
    sections: [
      ["Nine Urdu fonts", "<p>Nastaliq, Gulzar, Naskh, Ruqaa, Kufi, and bold, lively, headline and plain styles. When you type Urdu, the editor switches to an Urdu font by itself.</p>"],
      ["Urdu keys and Roman Urdu", "<p>Tap <strong>اردو</strong> for Urdu keys on screen. Or type Roman Urdu, such as <em>yaar kamal ho gaya</em>, and tap the chip to turn it into Urdu script: یار کمال ہو گیا.</p>"],
      ["Ready-made Urdu stickers", "<p>Start from عید مبارک, جمعہ مبارک, رمضان کریم, چاند رات مبارک, شادی مبارک, پاکستان زندہ باد, جشنِ آزادی مبارک or سالگرہ مبارک, then add names or change anything. See <a href=\"/eid-mubarak-stickers/\">occasion stickers</a>.</p>"],
    ],
  },
  {
    slug: "eid-mubarak-stickers",
    title: "Eid Mubarak, Jumma Mubarak and 14 August stickers | StickerPort",
    description:
      "Eid Mubarak, Jumma Mubarak, Ramadan Kareem, Chaand Raat, Shaadi, 14 August and birthday stickers for WhatsApp, with names, in Urdu and English.",
    eyebrow: "Occasions",
    h1: "Eid Mubarak, Jumma Mubarak and other occasion stickers",
    lead: "Fifteen ready-made stickers for the days people send the most: pick one, add the names of the people you're sending to, and get one sticker each.",
    cta: ["Open the occasion stickers", "/?occasion=EID,JUMMA#make"],
    sections: [
      ["The occasions", "<ul><li><strong>Eid ul Fitr</strong> and <strong>Chaand Raat</strong></li><li><strong>Eid ul Adha</strong></li><li><strong>Jumma</strong> every Friday</li><li><strong>Ramadan</strong></li><li><strong>Shaadi</strong> (weddings)</li><li><strong>Pakistan Day</strong> (23 March) and <strong>Jashn-e-Azadi</strong> (14 August)</li><li><strong>Birthdays</strong></li></ul><p>Most come in both Urdu and English, each with its own frame and motion, such as a moon for Eid, a mosque for Jumma or the flag for 14 August.</p>"],
      ["A reminder before the day", "<p>Turn on <strong>Occasion reminders</strong> in Make your own to get a notification before Jumma, Ramadan, Eid, 23 March and 14 August, so there's time to make stickers. Islamic dates follow the Umm al-Qura calendar.</p>"],
    ],
  },
  {
    slug: "animated-whatsapp-stickers",
    title: "Animated WhatsApp stickers from GIFs and videos | StickerPort",
    description:
      "Make animated WhatsApp stickers from GIFs, video clips, Telegram animated and video stickers, or moving words, kept under WhatsApp's 500 KB limit.",
    eyebrow: "Animated",
    h1: "Animated stickers for WhatsApp",
    lead: "WhatsApp's animated stickers are animated WebP files, up to 10 seconds and 500 KB. StickerPort makes them from GIFs, video clips, Telegram's animated and video stickers, and moving text.",
    cta: ["Make animated stickers", "/#make"],
    sections: [
      ["Where they come from", "<ul><li><strong>GIFs and animated WebP</strong>, keeping their own timing.</li><li><strong>Video clips</strong>: trim up to 10 seconds; see-through WebM video keeps its transparent background.</li><li><strong>Telegram</strong> animated (TGS) and video (WebM) stickers, straight from a pack link.</li><li><strong>Moving words</strong>, with 14 motions.</li></ul>"],
      ["Small enough for WhatsApp", "<p>An animated sticker has to be under 500 KB. StickerPort tries the best quality first and steps down the frame rate and quality only as far as needed, then checks the result against WhatsApp's rules. Choose <strong>Small</strong> for the quickest sending.</p>"],
      ["One pack, one kind", "<p>WhatsApp packs are all still or all animated. If a pack mixes both, the still pictures are kept as pictures held over two frames, so they fit in the animated pack.</p>"],
    ],
  },
  {
    slug: "send-stickers-to-telegram",
    title: "Send your stickers to Telegram as your own pack | StickerPort",
    description:
      "Turn a pack you made or converted into your own Telegram sticker pack. Log in with Telegram or the bot's code; moving stickers become video stickers.",
    eyebrow: "Telegram",
    h1: "Send your stickers to Telegram",
    lead: "Packs in My packs can also become your own Telegram sticker pack, made under your Telegram account by the StickerPort bot.",
    cta: ["Open My packs", "/#packs"],
    howto: [
      "Open <a href=\"/#packs\">My packs</a> and choose a pack.",
      "Under <strong>Send to Telegram</strong>, log in with Telegram. If Telegram's button doesn't load on your network, message the StickerPort bot in the Telegram app and paste the code it replies with.",
      "Tap <strong>Send to Telegram</strong>. When it's done, tap <strong>Open in Telegram</strong> to add the pack.",
    ],
    sections: [
      ["Still and moving stickers", "<p>Still stickers go as Telegram stickers, and moving ones as Telegram video stickers (up to 3 seconds). Each sticker keeps its emojis.</p>"],
    ],
  },
  {
    slug: "faq",
    title: "Questions and answers | StickerPort",
    description:
      "Answers about StickerPort Web: how to add packs to WhatsApp, iPhone, file limits, privacy, the Android app, and why some packs are split.",
    eyebrow: "Help",
    h1: "Questions and answers",
    lead: "Quick answers about converting and making WhatsApp stickers with StickerPort.",
    cta: ["Open StickerPort", "/"],
    faq: [
      ["How do I get the pack into WhatsApp?", "Open the .wastickers file in the <a href=\"" + APP + "\">StickerPort Android app</a>, which adds the pack to WhatsApp. WhatsApp doesn't let websites add packs directly."],
      ["Does it work on iPhone?", "You can convert and make packs on iPhone. To add them to WhatsApp you need a sticker app that opens .wastickers files."],
      ["Is it free?", "Yes, with no account, ads or watermark."],
      ["How many stickers can a pack have?", "WhatsApp allows 3 to 30 stickers per pack. Bigger packs are split into several."],
      ["What files can I upload?", "Pictures, GIFs and animated WebP up to 20 MB, Telegram TGS files, and videos up to 50 MB. Videos are cut to 10 seconds or less."],
      ["Are my files kept?", "Uploads are deleted within 3 hours and converted packs an hour after download, never later than 24 hours. See <a href=\"/privacy/\">privacy</a>."],
      ["Where are My packs stored?", "In your own browser on your device. Clearing the browser's data removes them."],
      ["Which quality should I choose?", "Best is sharpest; Balanced makes smaller files that still look sharp; Small is quickest to send on slow connections."],
      ["Where is the Android app?", "Download it from the button at the top, or from <a href=\"" + REPO + "/releases/latest\">GitHub</a>. It isn't on Google Play."],
    ],
  },
  {
    slug: "about",
    title: "About StickerPort",
    description:
      "StickerPort brings Telegram and Signal sticker packs to WhatsApp and lets you make your own, on Android and on the web. Made in Pakistan.",
    eyebrow: "About",
    h1: "About StickerPort",
    lead: "StickerPort started as an Android app for one job: bringing Telegram sticker packs to WhatsApp. It grew into a sticker studio, and this website brings the same tools to any browser.",
    cta: ["Open StickerPort", "/"],
    sections: [
      ["The app and the website", "<p>The <a href=\"" + APP + "\">Android app</a> converts stickers on your phone and adds packs to WhatsApp directly. The website does the same conversions on our server and gives you a file for the app, so you can work from any computer or phone. Both use the same rules, fonts and designs.</p>"],
      ["Open source", "<p>StickerPort's code is on <a href=\"" + REPO + "\">GitHub</a>.</p>"],
      ["Contact", "<p>For questions, ideas or to report a problem, <a href=\"" + REPO + "/issues\">open an issue on GitHub</a>.</p>"],
    ],
  },
  {
    slug: "privacy",
    title: "Privacy | StickerPort Web",
    description: "What StickerPort Web keeps and for how long: uploads deleted within 3 hours, packs within a day, no accounts, no tracking.",
    eyebrow: "Privacy",
    h1: "Privacy on StickerPort Web",
    lead: "The StickerPort app converts stickers on your phone. This website can't, so it converts them on our server. Here is what that means.",
    legal: true,
    sections: [
      ["What goes to our server, and when it is deleted", "<ul><li><strong>Pack links</strong> you paste: we fetch that pack from Telegram or Signal. A looked-up pack's details are kept for a day.</li><li><strong>Files you upload</strong> (photos, GIFs, videos, and stickers drawn in your browser): deleted within 3 hours.</li><li><strong>Converted packs</strong>: deleted an hour after you download them, and never kept longer than 24 hours.</li><li><strong>Background removal</strong>: the picture is sent to our server, the cut-out made, and the picture deleted straight away.</li><li><strong>Your address</strong>: kept only as a scrambled code for a day, to stop one person using up the server.</li></ul><p>We keep no record of what is in your files, and we don't sell or share anything.</p>"],
      ["Occasion reminders", "<p>If you turn on occasion reminders, your browser gives us an address to send notifications to. We keep only that address, to send a note before Jumma, Ramadan, Eid, 23 March and 14 August. Turning reminders off deletes it, and so does the browser when it stops accepting them.</p>"],
      ["Telegram", "<p>If you send a pack to Telegram, you log in with Telegram's own login or the bot's code. We use only your Telegram user number, to make the pack in your name with our bot. We don't keep it: your browser holds a signed login for 30 days, and logging out removes it.</p>"],
      ["In your browser", "<p>My packs, saved styles and your Telegram login are kept in your browser's storage on your device, not on our server. There are no ads, no tracking and no cookies.</p>"],
      ["Others involved", "<p>The site is served through Cloudflare. Pack links are fetched from Telegram and Signal. Telegram's login button comes from telegram.org. Reminders are delivered by your browser's push service (Google, Mozilla, Apple or Microsoft). The Android app download comes from GitHub.</p>"],
      ["Questions or reports", "<p><a href=\"" + REPO + "/issues\">Open an issue on GitHub</a>.</p>"],
    ],
  },
  {
    slug: "terms",
    title: "Terms of use | StickerPort Web",
    description: "The terms for using StickerPort Web: use packs and pictures you may use, nothing illegal, and the site is offered as it is.",
    eyebrow: "Terms",
    h1: "Terms of use",
    lead: "Using StickerPort Web means agreeing to these few terms.",
    legal: true,
    sections: [
      ["Terms", "<ul><li>Use StickerPort Web for packs and pictures you are allowed to use. Packs from Telegram and Signal belong to the people who made them; converting one is for your own use.</li><li>Don't upload anything illegal, anything that harms others, or anything you don't have the right to share. We may remove files and block addresses that misuse the site.</li><li>The site is free and offered as it is, without promises that it always works. Keep your own copies of packs you care about.</li><li>StickerPort isn't made by, or connected to, WhatsApp, Meta, Telegram or Signal. Their names are used only to say what the site works with.</li><li>To report a pack or a problem, <a href=\"" + REPO + "/issues\">open an issue on GitHub</a>.</li></ul>"],
    ],
  },
  {
    slug: "licences",
    title: "Licences | StickerPort Web",
    description: "The fonts, libraries and images StickerPort Web is built with, and their licences.",
    eyebrow: "Licences",
    h1: "Licences",
    lead: "StickerPort Web is built with these, and thanks their makers.",
    legal: true,
    sections: [
      ["Fonts", "<ul class=\"licence-list\">" + [
        ["Manrope (site text)", "OFL-Manrope.txt", "SIL Open Font License 1.1"], ["Anton", "OFL-Anton.txt", "OFL 1.1"],
        ["Bangers", "OFL-Bangers.txt", "OFL 1.1"], ["Luckiest Guy", "Apache-LuckiestGuy.txt", "Apache 2.0"],
        ["Fredoka", "OFL-Fredoka.txt", "OFL 1.1"], ["Bebas Neue", "OFL-BebasNeue.txt", "OFL 1.1"],
        ["Bungee", "OFL-Bungee.txt", "OFL 1.1"], ["Permanent Marker", "Apache-PermanentMarker.txt", "Apache 2.0"],
        ["Pacifico", "OFL-Pacifico.txt", "OFL 1.1"], ["Lobster", "OFL-Lobster.txt", "OFL 1.1"],
        ["Roboto", "fontsource-roboto.txt", "OFL 1.1"], ["Noto Serif", "fontsource-noto-serif.txt", "OFL 1.1"],
        ["Roboto Condensed", "fontsource-roboto-condensed.txt", "OFL 1.1"], ["Noto Sans Mono", "fontsource-noto-sans-mono.txt", "OFL 1.1"],
        ["Coming Soon", "fontsource-coming-soon.txt", "Apache 2.0"], ["Dancing Script", "fontsource-dancing-script.txt", "OFL 1.1"],
        ["Noto Nastaliq Urdu", "OFL-NotoNastaliqUrdu.txt", "OFL 1.1"], ["Gulzar", "OFL-Gulzar.txt", "OFL 1.1"],
        ["Lateef", "OFL-Lateef.txt", "OFL 1.1"], ["Aref Ruqaa", "OFL-ArefRuqaa.txt", "OFL 1.1"],
        ["Reem Kufi", "OFL-ReemKufi.txt", "OFL 1.1"], ["Lalezar", "OFL-Lalezar.txt", "OFL 1.1"],
        ["Marhey", "OFL-Marhey.txt", "OFL 1.1"], ["Rakkas", "OFL-Rakkas.txt", "OFL 1.1"], ["Vazirmatn", "OFL-Vazirmatn.txt", "OFL 1.1"],
      ].map(([n, f, l]) => `<li>${n}: <a href="/licences/${f}">${l}</a></li>`).join("") + "</ul>"],
      ["Images", "<ul class=\"licence-list\"><li>The Android robot is reproduced or modified from work created and shared by Google and used according to terms described in the Creative Commons 3.0 Attribution License.</li></ul>"],
      ["In your browser", "<ul class=\"licence-list\"><li>React (MIT), Vite (MIT)</li><li>lottie-web, which plays Porty: <a href=\"/licences/lottie-web.txt\">MIT</a></li><li>Fontsource font packages (MIT for the packages; fonts as above)</li></ul>"],
      ["On our server", "<ul class=\"licence-list\"><li>FastAPI, Uvicorn, arq, httpx, Pydantic (MIT and BSD licences)</li><li>Pillow (MIT-CMU) with libwebp (BSD), for WebP stickers</li><li>FFmpeg (LGPL 2.1 or later, with GPL parts in the Debian build), run as a separate program for videos</li><li>rlottie (LGPL 2.1, via rlottie-python), for Telegram's animated stickers, used unchanged</li><li>ONNX Runtime (MIT) and U²-Net (Apache 2.0), for background removal</li><li>hijridate (MIT), for the Umm al-Qura calendar; pywebpush and py-vapid (MPL 2.0), for reminders</li><li>Redis 7.4 (RSALv2 or SSPLv1, used unchanged as the job queue), Caddy (Apache 2.0)</li></ul>"],
    ],
  },
];

// ---- Blog: one Markdown file per article in content/blog/, with a small header:
//   ---
//   title: Shown in search results (up to ~60 characters)
//   description: The search snippet (70-155 characters)
//   date: 2027-01-01          (the article appears from this day; later dates wait for a build)
//   updated: 2027-01-05       (optional)
//   guide: telegram-stickers-to-whatsapp   (optional: the guide or tool it leads to)
//   tags: Telegram, WhatsApp
//   ---
const BLOG_DIR = join(ROOT, "content", "blog");

/** Today in Pakistan (UTC+5), so an article dated today is out by the morning build. */
const today = () => new Date(Date.now() + 5 * 3600_000).toISOString().slice(0, 10);

function readPost(file) {
  const text = readFileSync(join(BLOG_DIR, file), "utf8").replace(/\r\n/g, "\n");
  const m = text.match(/^---\n([\s\S]*?)\n---\n([\s\S]*)$/);
  if (!m) throw new Error(`${file}: the header between --- lines is missing`);
  const meta = Object.fromEntries(
    m[1].split("\n").filter((l) => l.includes(":")).map((l) => {
      const at = l.indexOf(":");
      return [l.slice(0, at).trim(), l.slice(at + 1).trim()];
    }),
  );
  for (const key of ["title", "description", "date"]) {
    if (!meta[key]) throw new Error(`${file}: "${key}" is missing in the header`);
  }
  if (!/^\d{4}-\d{2}-\d{2}$/.test(meta.date)) throw new Error(`${file}: date must be YYYY-MM-DD`);
  const body = m[2].trim();
  const words = body.split(/\s+/).length;
  return {
    slug: file.replace(/\.md$/, ""),
    title: meta.title,
    h1: meta.h1 || meta.title,
    description: meta.description,
    date: meta.date,
    updated: meta.updated || meta.date,
    guide: meta.guide || "",
    tags: (meta.tags || "").split(",").map((t) => t.trim()).filter(Boolean),
    minutes: Math.max(1, Math.round(words / 200)),
    html: marked.parse(body, { async: false }),
  };
}

/** Published articles, newest first. */
export const POSTS = existsSync(BLOG_DIR)
  ? readdirSync(BLOG_DIR)
      .filter((f) => f.endsWith(".md") && !f.startsWith("_"))
      .map(readPost)
      .filter((p) => p.date <= today())
      .sort((a, b) => (a.date < b.date ? 1 : a.date > b.date ? -1 : a.slug.localeCompare(b.slug)))
  : [];

const longDate = (d) =>
  new Date(`${d}T12:00:00Z`).toLocaleDateString("en-GB", { day: "numeric", month: "long", year: "numeric" });

/** Every HTML file the build makes, for vite.config.ts. */
export const ENTRIES = [
  "index.html",
  "404.html",
  ...PAGES.map((p) => `${p.slug}/index.html`),
  "blog/index.html",
  ...POSTS.map((p) => `blog/${p.slug}/index.html`),
];

const ROBOT = `<svg class="android-robot" viewBox="0 0 24 24" width="22" height="22" aria-hidden="true"><path fill="#3ddc84" d="M17.6 9.48l1.84-3.18a.38.38 0 0 0-.66-.38l-1.86 3.22a11.5 11.5 0 0 0-9.84 0L5.22 5.92a.38.38 0 0 0-.66.38L6.4 9.48A10.8 10.8 0 0 0 1 18h22a10.8 10.8 0 0 0-5.4-8.52zM7 15.25a1.25 1.25 0 1 1 0-2.5 1.25 1.25 0 0 1 0 2.5zm10 0a1.25 1.25 0 1 1 0-2.5 1.25 1.25 0 0 1 0 2.5z"/></svg>`;

const header = `<header class="topbar"><div class="topbar-inner">
  <a class="brand-link" href="/"><img src="/logo.svg" alt="" width="36" height="36" /><span class="brand">StickerPort</span></a>
  <a class="nav-link" href="/blog/">Blog</a>
  <a class="get-app" href="${APP}" title="Download the StickerPort Android app (APK)">${ROBOT}<span>Get the <span class="get-app-long">Android </span>app</span></a>
</div></header>`;

const footer = `<footer class="site-footer">
  <nav class="footer-guides" aria-label="Guides">${GUIDES.map(([s, t]) => `<a href="/${s}/">${esc(t)}</a>`).join("")}</nav>
  <p>Files you convert are deleted from our server within 24 hours.</p>
  <nav class="legal-links" aria-label="About this site">
    <a href="/blog/">Blog</a><a href="/faq/">Questions</a><a href="/about/">About</a><a href="/privacy/">Privacy</a><a href="/terms/">Terms</a><a href="/licences/">Licences</a>
    <a href="${REPO}" rel="noopener">StickerPort on GitHub</a>
  </nav>
</footer>`;

function jsonLd(page, url) {
  const graph = [
    {
      "@type": "BreadcrumbList",
      itemListElement: [
        { "@type": "ListItem", position: 1, name: "StickerPort", item: `${SITE}/` },
        { "@type": "ListItem", position: 2, name: page.h1, item: url },
      ],
    },
    { "@type": "WebPage", name: page.title, description: page.description, url, dateModified: UPDATED, inLanguage: "en" },
  ];
  if (page.howto) {
    graph.push({
      "@type": "HowTo",
      name: page.h1,
      description: page.description,
      step: page.howto.map((s, i) => ({ "@type": "HowToStep", position: i + 1, text: strip(s) })),
    });
  }
  if (page.faq) {
    graph.push({
      "@type": "FAQPage",
      mainEntity: page.faq.map(([q, a]) => ({ "@type": "Question", name: q, acceptedAnswer: { "@type": "Answer", text: strip(a) } })),
    });
  }
  return JSON.stringify({ "@context": "https://schema.org", "@graph": graph });
}

/** The <head> every page shares; `ld` is its JSON-LD graph. */
function head({ title, description, url, type = "article", ld, extra = "" }) {
  return `<head>
    <meta charset="UTF-8" />
    <meta name="viewport" content="width=device-width, initial-scale=1.0" />
    <title>${esc(title)}</title>
    <meta name="description" content="${esc(description)}" />
    <link rel="canonical" href="${url}" />
    <meta property="og:type" content="${type}" />
    <meta property="og:site_name" content="StickerPort" />
    <meta property="og:url" content="${url}" />
    <meta property="og:title" content="${esc(title)}" />
    <meta property="og:description" content="${esc(description)}" />
    <meta property="og:image" content="${SITE}/og.png" />
    <meta property="og:image:width" content="1200" />
    <meta property="og:image:height" content="630" />
    <meta name="twitter:card" content="summary_large_image" />
    <meta name="twitter:image" content="${SITE}/og.png" />
    <meta name="theme-color" content="#f7f6fb" media="(prefers-color-scheme: light)" />
    <meta name="theme-color" content="#0f0d17" media="(prefers-color-scheme: dark)" />
    <link rel="icon" href="/logo.svg" type="image/svg+xml" />
    <link rel="icon" href="/favicon.ico" sizes="48x48" />
    <link rel="manifest" href="/manifest.webmanifest" />
    <link rel="apple-touch-icon" href="/apple-touch-icon.png" />
    <link rel="alternate" type="application/rss+xml" title="StickerPort blog" href="${SITE}/blog/feed.xml" />${extra}
    <script type="application/ld+json">${JSON.stringify({ "@context": "https://schema.org", "@graph": ld })}</script>
    <script type="module" src="/src/page.ts"></script>
  </head>`;
}

const crumbs = (trail) =>
  `<nav class="crumbs" aria-label="Breadcrumb">${trail
    .map(([name, href], i) =>
      i < trail.length - 1 ? `<a href="${href}">${esc(name)}</a> <span aria-hidden="true">›</span>` : `<span>${esc(name)}</span>`,
    )
    .join(" ")}</nav>`;

const breadcrumbLd = (trail) => ({
  "@type": "BreadcrumbList",
  itemListElement: trail.map(([name, href], i) => ({ "@type": "ListItem", position: i + 1, name, item: `${SITE}${href}` })),
});

const page = (headHtml, body) => `<!doctype html>
<html lang="en" dir="ltr">
  ${headHtml}
  <body class="static-page">
    ${header}
    <main>
      ${body}
      ${footer}
    </main>
  </body>
</html>
`;

function render(p) {
  const url = `${SITE}/${p.slug}/`;
  const related = GUIDES.filter(([s]) => s !== p.slug).slice(0, 4);
  const ld = JSON.parse(jsonLd(p, url))["@graph"];
  return page(
    head({ title: p.title, description: p.description, url, ld }),
    `${crumbs([["StickerPort", "/"], [p.h1, `/${p.slug}/`]])}
      <section class="hero">
        <p class="eyebrow">${esc(p.eyebrow)}</p>
        <h1>${esc(p.h1)}</h1>
        <p class="hero-sub">${p.lead}</p>
        ${p.cta ? `<a class="button hero-cta" href="${p.cta[1]}">${esc(p.cta[0])}</a>` : ""}
      </section>
      ${p.howto ? `<section class="card guide"><h2>Step by step</h2>${steps(p.howto)}</section>` : ""}
      ${(p.sections ?? []).map(([h, body]) => `<section class="card guide"><h2>${esc(h)}</h2>${body}</section>`).join("\n      ")}
      ${p.faq ? `<section class="card guide"><h2>Questions</h2>${faqList(p.faq)}</section>` : ""}
      ${p.legal ? `<p class="meta">Last changed ${UPDATED}.</p>` : `<section class="related"><h2>More guides</h2><div class="related-grid">${related.map(([s, t]) => `<a class="card related-card" href="/${s}/">${esc(t)} <span aria-hidden="true">›</span></a>`).join("")}</div></section>`}
      ${POSTS.length && !p.legal ? postCards(POSTS.slice(0, 3), "From the blog") : ""}`,
  );
}

function postCard(p) {
  return `<a class="card post-card" href="/blog/${p.slug}/">
        <span class="post-meta"><time datetime="${p.date}">${longDate(p.date)}</time> · ${p.minutes} min read</span>
        <strong>${esc(p.h1)}</strong>
        <span class="post-desc">${esc(p.description)}</span>
      </a>`;
}

const postCards = (list, heading) =>
  `<section class="related"><h2>${esc(heading)}</h2><div class="post-grid">${list.map(postCard).join("")}</div></section>`;

function renderBlog() {
  const url = `${SITE}/blog/`;
  const trail = [["StickerPort", "/"], ["Blog", "/blog/"]];
  const ld = [
    breadcrumbLd(trail),
    {
      "@type": "Blog",
      name: "StickerPort blog",
      url,
      inLanguage: "en",
      blogPost: POSTS.map((p) => ({ "@type": "BlogPosting", headline: p.h1, url: `${url}${p.slug}/`, datePublished: p.date })),
    },
  ];
  return page(
    head({ title: "StickerPort blog: sticker tips for WhatsApp, Telegram and Signal", description: "How-tos, fixes and ideas for stickers on WhatsApp, Telegram and Signal: converting packs, making your own, Urdu and occasion stickers.", url, type: "website", ld }),
    `${crumbs(trail)}
      <section class="hero">
        <p class="eyebrow">Blog</p>
        <h1>Sticker tips for WhatsApp, Telegram and Signal</h1>
        <p class="hero-sub">How-tos, fixes and ideas: moving packs between apps, making your own stickers, and stickers for Eid, Jumma and every day.</p>
        <a class="button hero-cta" href="/blog/feed.xml">Follow by RSS</a>
      </section>
      ${POSTS.length ? `<div class="post-grid">${POSTS.map(postCard).join("")}</div>` : `<p class="note">The first articles are on their way.</p>`}`,
  );
}

function renderPost(p) {
  const url = `${SITE}/blog/${p.slug}/`;
  const trail = [["StickerPort", "/"], ["Blog", "/blog/"], [p.h1, `/blog/${p.slug}/`]];
  const guide = PAGES.find((g) => g.slug === p.guide);
  const more = POSTS.filter((x) => x.slug !== p.slug).slice(0, 3);
  const ld = [
    breadcrumbLd(trail),
    {
      "@type": "BlogPosting",
      headline: p.h1,
      description: p.description,
      url,
      mainEntityOfPage: url,
      datePublished: p.date,
      dateModified: p.updated,
      inLanguage: "en",
      image: `${SITE}/og.png`,
      keywords: p.tags.join(", "),
      author: { "@type": "Organization", name: "StickerPort", url: `${SITE}/about/` },
      publisher: { "@type": "Organization", name: "StickerPort", logo: { "@type": "ImageObject", url: `${SITE}/icon-512.png` } },
    },
  ];
  const extra = `
    <meta property="article:published_time" content="${p.date}" />
    <meta property="article:modified_time" content="${p.updated}" />`;
  return page(
    head({ title: `${p.title} | StickerPort`, description: p.description, url, ld, extra }),
    `${crumbs(trail)}
      <section class="hero">
        <p class="eyebrow"><time datetime="${p.date}">${longDate(p.date)}</time> · ${p.minutes} min read${p.updated !== p.date ? ` · Updated ${longDate(p.updated)}` : ""}</p>
        <h1>${esc(p.h1)}</h1>
        <p class="hero-sub">${esc(p.description)}</p>
      </section>
      <article class="card guide post">${p.html}</article>
      ${guide ? `<section class="card post-cta"><div><strong>${esc(guide.h1)}</strong><p class="note">${esc(guide.description)}</p></div><a class="button" href="${guide.cta ? guide.cta[1] : `/${guide.slug}/`}">${esc(guide.cta ? guide.cta[0] : "Open StickerPort")}</a></section>` : ""}
      ${more.length ? postCards(more, "More from the blog") : ""}`,
  );
}

function feed() {
  const items = POSTS.slice(0, 30)
    .map(
      (p) => `    <item>
      <title>${esc(p.h1)}</title>
      <link>${SITE}/blog/${p.slug}/</link>
      <guid>${SITE}/blog/${p.slug}/</guid>
      <pubDate>${new Date(`${p.date}T04:00:00Z`).toUTCString()}</pubDate>
      <description>${esc(p.description)}</description>
    </item>`,
    )
    .join("\n");
  return `<?xml version="1.0" encoding="UTF-8"?>
<rss version="2.0">
  <channel>
    <title>StickerPort blog</title>
    <link>${SITE}/blog/</link>
    <description>Sticker tips for WhatsApp, Telegram and Signal.</description>
    <language>en</language>
${items}
  </channel>
</rss>
`;
}

function render404() {
  return `<!doctype html>
<html lang="en">
  <head>
    <meta charset="UTF-8" />
    <meta name="viewport" content="width=device-width, initial-scale=1.0" />
    <meta name="robots" content="noindex" />
    <title>Page not found | StickerPort</title>
    <link rel="icon" href="/logo.svg" type="image/svg+xml" />
    <script type="module" src="/src/page.ts"></script>
  </head>
  <body class="static-page">
    ${header}
    <main>
      <section class="hero">
        <p class="eyebrow">404</p>
        <h1>This page isn't here</h1>
        <p class="hero-sub">It may have moved. Start from the converter, or pick a guide below.</p>
        <a class="button hero-cta" href="/">Open StickerPort</a>
      </section>
      ${footer}
    </main>
  </body>
</html>
`;
}

function sitemap() {
  const newest = POSTS[0]?.updated ?? UPDATED;
  const urls = [
    ["", UPDATED],
    ...PAGES.map((p) => [`${p.slug}/`, UPDATED]),
    ["blog/", newest > UPDATED ? newest : UPDATED],
    ...POSTS.map((p) => [`blog/${p.slug}/`, p.updated]),
  ];
  return `<?xml version="1.0" encoding="UTF-8"?>
<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">
${urls.map(([u, d]) => `  <url><loc>${SITE}/${u}</loc><lastmod>${d}</lastmod></url>`).join("\n")}
</urlset>
`;
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  for (const page of PAGES) {
    const file = join(ROOT, page.slug, "index.html");
    mkdirSync(dirname(file), { recursive: true });
    writeFileSync(file, render(page));
  }
  const write = (file, html) => {
    mkdirSync(dirname(join(ROOT, file)), { recursive: true });
    writeFileSync(join(ROOT, file), html);
  };
  write("blog/index.html", renderBlog());
  for (const post of POSTS) write(`blog/${post.slug}/index.html`, renderPost(post));
  write("404.html", render404());
  write("public/blog/feed.xml", feed());
  write("public/sitemap.xml", sitemap());
  console.log(`wrote ${PAGES.length} pages, ${POSTS.length} blog posts, 404.html, feed.xml and sitemap.xml`);
}
