/**
 * The website's own privacy, terms and licences pages. The app's pages (docs/) say almost
 * everything happens on the phone; the website is different, so it has its own, linked from here.
 */

export type LegalPage = "privacy" | "terms" | "licences";

const REPORT = "https://github.com/hassanxs/StickerPort/issues";
const LAST_CHANGED = "1 January 2027";

const L = (file: string, label: string) => (
  <a href={`/licences/${file}`} target="_blank" rel="noreferrer">
    {label}
  </a>
);

export default function Legal({ page }: { page: LegalPage }) {
  return (
    <section className="card legal rise">
      <a className="chip" href="#">
        ‹ Back
      </a>
      {page === "privacy" && <Privacy />}
      {page === "terms" && <Terms />}
      {page === "licences" && <Licences />}
      <p className="meta">Last changed {LAST_CHANGED}.</p>
    </section>
  );
}

function Privacy() {
  return (
    <>
      <h1>Privacy on StickerPort Web</h1>
      <p>
        The StickerPort app converts stickers on your phone. This website can't, so it converts them on
        our server. Here is what that means.
      </p>
      <h2>What goes to our server, and when it is deleted</h2>
      <ul>
        <li>
          <strong>Pack links</strong> you paste: we fetch that pack from Telegram or Signal. A looked-up
          pack's details are kept for a day.
        </li>
        <li>
          <strong>Files you upload</strong> (photos, GIFs, videos, and stickers drawn in your browser):
          deleted within 3 hours.
        </li>
        <li>
          <strong>Converted packs</strong>: deleted an hour after you download them, and never kept
          longer than 24 hours.
        </li>
        <li>
          <strong>Background removal</strong>: the picture is sent to our server, the cut-out made, and
          the picture deleted straight away.
        </li>
        <li>
          <strong>Your address</strong>: kept only as a scrambled code for a day, to stop one person
          using up the server (a few conversions at a time, a daily limit).
        </li>
      </ul>
      <p>We keep no record of what is in your files, and we don't sell or share anything.</p>
      <h2>Occasion reminders</h2>
      <p>
        If you turn on occasion reminders, your browser gives us an address to send notifications
        to. We keep only that address, to send a note before Jumma, Ramadan, Eid, 23 March and 14
        August. Turning reminders off deletes it, and so does the browser when it stops accepting
        them.
      </p>
      <h2>Telegram</h2>
      <p>
        If you send a pack to Telegram, you log in with Telegram's own login. We use only your Telegram
        user number, to make the pack in your name with our bot. We don't keep it: your browser holds a
        signed login for 30 days, and logging out removes it.
      </p>
      <h2>In your browser</h2>
      <p>
        My packs, saved styles and your Telegram login are kept in your browser's storage on your
        device, not on our server. Clearing your browser's data removes them. There are no ads, no
        tracking and no cookies.
      </p>
      <h2>Others involved</h2>
      <p>
        The site is served through Cloudflare, which handles the connection. Pack links are fetched from
        Telegram and Signal. Telegram's login button comes from telegram.org.
      </p>
      <h2>Questions or reports</h2>
      <p>
        <a href={REPORT} target="_blank" rel="noreferrer">Open an issue on GitHub</a>.
      </p>
    </>
  );
}

function Terms() {
  return (
    <>
      <h1>Terms of use</h1>
      <ul>
        <li>
          Use StickerPort Web for packs and pictures you are allowed to use. Packs from Telegram and
          Signal belong to the people who made them; converting one is for your own use.
        </li>
        <li>
          Don't upload anything illegal, anything that harms others, or anything you don't have the right
          to share. We may remove files and block addresses that misuse the site.
        </li>
        <li>
          The site is free and offered as it is, without promises that it always works. Keep your own
          copies of packs you care about.
        </li>
        <li>
          StickerPort isn't made by, or connected to, WhatsApp, Meta, Telegram or Signal. Their names are
          used only to say what the site works with.
        </li>
        <li>
          To report a pack or a problem,{" "}
          <a href={REPORT} target="_blank" rel="noreferrer">open an issue on GitHub</a>.
        </li>
      </ul>
    </>
  );
}

function Licences() {
  return (
    <>
      <h1>Licences</h1>
      <p>StickerPort Web is built with these, and thanks their makers.</p>
      <h2>Fonts</h2>
      <ul className="licence-list">
        <li>Manrope (site text): {L("OFL-Manrope.txt", "SIL Open Font License 1.1")}</li>
        <li>Anton: {L("OFL-Anton.txt", "OFL 1.1")}</li>
        <li>Bangers: {L("OFL-Bangers.txt", "OFL 1.1")}</li>
        <li>Luckiest Guy: {L("Apache-LuckiestGuy.txt", "Apache 2.0")}</li>
        <li>Fredoka: {L("OFL-Fredoka.txt", "OFL 1.1")}</li>
        <li>Bebas Neue: {L("OFL-BebasNeue.txt", "OFL 1.1")}</li>
        <li>Bungee: {L("OFL-Bungee.txt", "OFL 1.1")}</li>
        <li>Permanent Marker: {L("Apache-PermanentMarker.txt", "Apache 2.0")}</li>
        <li>Pacifico: {L("OFL-Pacifico.txt", "OFL 1.1")}</li>
        <li>Lobster: {L("OFL-Lobster.txt", "OFL 1.1")}</li>
        <li>Roboto: {L("fontsource-roboto.txt", "OFL 1.1")}</li>
        <li>Noto Serif: {L("fontsource-noto-serif.txt", "OFL 1.1")}</li>
        <li>Roboto Condensed: {L("fontsource-roboto-condensed.txt", "OFL 1.1")}</li>
        <li>Noto Sans Mono: {L("fontsource-noto-sans-mono.txt", "OFL 1.1")}</li>
        <li>Coming Soon: {L("fontsource-coming-soon.txt", "Apache 2.0")}</li>
        <li>Dancing Script: {L("fontsource-dancing-script.txt", "OFL 1.1")}</li>
        <li>Noto Nastaliq Urdu: {L("OFL-NotoNastaliqUrdu.txt", "OFL 1.1")}</li>
        <li>Gulzar: {L("OFL-Gulzar.txt", "OFL 1.1")}</li>
        <li>Lateef: {L("OFL-Lateef.txt", "OFL 1.1")}</li>
        <li>Aref Ruqaa: {L("OFL-ArefRuqaa.txt", "OFL 1.1")}</li>
        <li>Reem Kufi: {L("OFL-ReemKufi.txt", "OFL 1.1")}</li>
        <li>Lalezar: {L("OFL-Lalezar.txt", "OFL 1.1")}</li>
        <li>Marhey: {L("OFL-Marhey.txt", "OFL 1.1")}</li>
        <li>Rakkas: {L("OFL-Rakkas.txt", "OFL 1.1")}</li>
        <li>Vazirmatn: {L("OFL-Vazirmatn.txt", "OFL 1.1")}</li>
      </ul>
      <h2>Images</h2>
      <ul className="licence-list">
        <li>
          The Android robot is reproduced or modified from work created and shared by Google and used
          according to terms described in the Creative Commons 3.0 Attribution License.
        </li>
      </ul>
      <h2>In your browser</h2>
      <ul className="licence-list">
        <li>React (MIT), Vite (MIT)</li>
        <li>lottie-web, which plays Porty: {L("lottie-web.txt", "MIT")}</li>
        <li>Fontsource font packages (MIT for the packages; fonts as above)</li>
      </ul>
      <h2>On our server</h2>
      <ul className="licence-list">
        <li>FastAPI, Uvicorn, arq, httpx, Pydantic (MIT and BSD licences)</li>
        <li>Pillow (MIT-CMU) with libwebp (BSD), for WebP stickers</li>
        <li>FFmpeg (LGPL 2.1 or later, with GPL parts in the Debian build), run as a separate program for videos</li>
        <li>rlottie (LGPL 2.1, via rlottie-python), for Telegram's animated stickers, used unchanged</li>
        <li>ONNX Runtime (MIT) and U²-Net (Apache 2.0), for background removal</li>
        <li>hijridate (MIT), for the Umm al-Qura calendar; pywebpush and py-vapid (MPL 2.0), for reminders</li>
        <li>Redis 7.4 (RSALv2 or SSPLv1, used unchanged as the job queue), Caddy (Apache 2.0)</li>
      </ul>
    </>
  );
}
