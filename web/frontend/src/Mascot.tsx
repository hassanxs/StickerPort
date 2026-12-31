import { useEffect, useRef } from "react";

/** Porty's animations: the app's own Lottie files (app/src/main/res/raw), served from /mascot. */
export type MascotArt =
  | "clouds"
  | "mascot_added"
  | "mascot_empty"
  | "mascot_fly"
  | "mascot_guard"
  | "mascot_hello"
  | "mascot_lean"
  | "mascot_offline"
  | "mascot_run"
  | "mascot_sent";

type Props = {
  art: MascotArt;
  /** Loops by default. With idleFrom, the frames before it play once as an intro (as in the app). */
  idleFrom?: number;
  /** Plays once, then calls onDone. */
  once?: boolean;
  onDone?: () => void;
  className?: string;
  /** "cover" fills the box like the app's centerCrop (used for the clouds). */
  fit?: "contain" | "cover";
};

const reducedMotion = () =>
  typeof window !== "undefined" &&
  typeof window.matchMedia === "function" &&
  window.matchMedia("(prefers-reduced-motion: reduce)").matches;

/**
 * Like the app's showMascot(): loops one of the Porty animations. When the visitor has asked for
 * less motion it shows a still frame instead, as Lottie does in the app with animations turned off.
 */
export default function Mascot({ art, idleFrom = 0, once = false, onDone, className, fit }: Props) {
  const box = useRef<HTMLDivElement>(null);
  const done = useRef(onDone);
  useEffect(() => {
    done.current = onDone;
  }, [onDone]);

  useEffect(() => {
    const el = box.current;
    if (!el) return;
    let anim: import("lottie-web").AnimationItem | undefined;
    let cancelled = false;
    const still = reducedMotion();

    import("lottie-web/build/player/lottie_light").then(({ default: lottie }) => {
      if (cancelled) return;
      anim = lottie.loadAnimation({
        container: el,
        renderer: "svg",
        path: `/mascot/${art}.json`,
        loop: !once && !still,
        autoplay: !still,
        rendererSettings: {
          preserveAspectRatio: fit === "cover" ? "xMidYMid slice" : "xMidYMid meet",
        },
      });
      const a = anim;
      if (still) {
        a.addEventListener("DOMLoaded", () => {
          a.goToAndStop(Math.max(0, a.totalFrames - 1), true);
          if (once) done.current?.();
        });
        return;
      }
      if (idleFrom > 0) {
        a.addEventListener("loopComplete", () => a.playSegments([idleFrom, a.totalFrames], true));
      }
      if (once) a.addEventListener("complete", () => done.current?.());
    }).catch(() => {
      // No animation (old browser, or the player failed to load): the page works without Porty.
      if (once) done.current?.();
    });

    return () => {
      cancelled = true;
      anim?.destroy();
    };
  }, [art, idleFrom, once, fit]);

  return <div ref={box} className={className} aria-hidden="true" />;
}
