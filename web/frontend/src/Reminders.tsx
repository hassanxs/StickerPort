import { useEffect, useState } from "react";
import { ApiError, pushKey, pushSubscribe, pushUnsubscribe } from "./api";

type State = "checking" | "off" | "on" | "blocked" | "unsupported" | "unavailable" | "busy";

const iPhone = () => /iPad|iPhone|iPod/.test(navigator.userAgent);
const installed = () => window.matchMedia?.("(display-mode: standalone)").matches;

/** The server's public key as the bytes pushManager.subscribe wants. */
function keyBytes(base64url: string): Uint8Array<ArrayBuffer> {
  const pad = "=".repeat((4 - (base64url.length % 4)) % 4);
  const raw = atob((base64url + pad).replace(/-/g, "+").replace(/_/g, "/"));
  const out = new Uint8Array(new ArrayBuffer(raw.length));
  for (let i = 0; i < raw.length; i++) out[i] = raw.charCodeAt(i);
  return out;
}

async function registration(): Promise<ServiceWorkerRegistration> {
  return navigator.serviceWorker.register("/sw.js");
}

/**
 * Occasion reminders, the web's version of the app's setting: a notification before Jumma,
 * Ramadan, Eid, 23 March and 14 August, sent by our server to this browser (Web Push).
 */
export default function Reminders() {
  const [state, setState] = useState<State>("checking");
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!("serviceWorker" in navigator) || !("PushManager" in window) || !("Notification" in window)) {
      // eslint-disable-next-line react-hooks/set-state-in-effect -- what this browser can do
      setState("unsupported");
      return;
    }
    if (Notification.permission === "denied") {
      setState("blocked");
      return;
    }
    pushKey()
      .then(() => navigator.serviceWorker.getRegistration("/"))
      .then((reg) => reg?.pushManager.getSubscription())
      .then((sub) => setState(sub ? "on" : "off"))
      .catch((e) => setState(e instanceof ApiError ? "unavailable" : "off"));
  }, []);

  async function turnOn() {
    setError(null);
    setState("busy");
    try {
      const permission = await Notification.requestPermission();
      if (permission !== "granted") {
        setState(permission === "denied" ? "blocked" : "off");
        return;
      }
      const { key } = await pushKey();
      const reg = await registration();
      const sub =
        (await reg.pushManager.getSubscription()) ??
        (await reg.pushManager.subscribe({ userVisibleOnly: true, applicationServerKey: keyBytes(key) }));
      await pushSubscribe(sub.toJSON());
      setState("on");
    } catch (e) {
      setError(
        e instanceof ApiError
          ? e.message
          : e instanceof DOMException && e.name === "AbortError"
            ? // the browser's own push service refused (Edge uses Microsoft's, Chrome Google's)
              "This browser's push service didn't answer. Try again in a moment."
            : `Reminders couldn't be turned on in this browser${e instanceof Error && e.name ? ` (${e.name})` : ""}.`,
      );
      setState("off");
    }
  }

  async function turnOff() {
    setError(null);
    setState("busy");
    try {
      const reg = await navigator.serviceWorker.getRegistration("/");
      const sub = await reg?.pushManager.getSubscription();
      if (sub) {
        await pushUnsubscribe(sub.endpoint).catch(() => undefined);
        await sub.unsubscribe();
      }
      setState("off");
    } catch {
      setState("on");
    }
  }

  if (state === "unavailable" || state === "checking") return null;

  return (
    <section className="card reminders rise">
      <div className="reminders-text">
        <h3>Occasion reminders</h3>
        <p className="note">
          A note before Jumma, Ramadan, Eid, 23 March and 14 August, to make stickers in time. In the
          morning or evening, never at night.
        </p>
        {state === "blocked" && (
          <p className="note">Notifications are blocked for this site. Allow them in your browser's settings.</p>
        )}
        {state === "unsupported" && (
          <p className="note">
            {iPhone() && !installed()
              ? "On iPhone, add this site to your Home Screen first (Share, then Add to Home Screen), then open it from there."
              : "This browser can't show notifications from websites."}
          </p>
        )}
        {error && <p className="note">{error}</p>}
      </div>
      {(state === "off" || state === "on" || state === "busy") && (
        <label className="switch">
          <input type="checkbox" checked={state === "on"} disabled={state === "busy"}
            aria-label="Occasion reminders" onChange={(e) => (e.target.checked ? turnOn() : turnOff())} />
          <span className="switch-track" aria-hidden="true" />
        </label>
      )}
    </section>
  );
}
