/**
 * The page's living background: soft violet glows drifting behind everything, and Porty's props
 * (assets/mascot/porty.py: die-cut heart stickers, star stickers, sparkles, hearts, clouds) floating
 * in the margins. Pure CSS motion; it stops when the visitor asks for reduced motion.
 */

const OUT = "#231A4A";
const PINK = "#FF6F91";
const YELLOW = "#FFC94A";

const HEART = "M0,-4C0,-9 -9,-10 -9,-3C-9,2 -3,6 0,9C3,6 9,2 9,-3C9,-10 0,-9 0,-4Z";

function star(points: number, outer: number, inner: number) {
  const d: string[] = [];
  for (let i = 0; i < points * 2; i++) {
    const r = i % 2 ? inner : outer;
    const a = (Math.PI / points) * i - Math.PI / 2;
    d.push(`${(Math.cos(a) * r).toFixed(2)},${(Math.sin(a) * r).toFixed(2)}`);
  }
  return `M${d.join("L")}Z`;
}

const STAR5 = star(5, 11, 5);
const SPARK = star(4, 8, 3);

function HeartSticker() {
  return (
    <svg viewBox="-20 -20 40 40">
      <rect x="-17" y="-17" width="34" height="34" rx="8" fill="#fff" stroke={OUT} strokeWidth="2.8" />
      <path d={HEART} fill={PINK} transform="translate(0 1) scale(0.85)" />
    </svg>
  );
}

function StarSticker() {
  return (
    <svg viewBox="-14 -14 28 28">
      <path d={STAR5} fill={YELLOW} stroke={OUT} strokeWidth="2.6" strokeLinejoin="round" />
    </svg>
  );
}

function Heart() {
  return (
    <svg viewBox="-12 -12 24 24">
      <path d={HEART} fill={PINK} stroke={OUT} strokeWidth="2.4" strokeLinejoin="round" />
    </svg>
  );
}

function Sparkle({ color = YELLOW }: { color?: string }) {
  return (
    <svg viewBox="-10 -10 20 20">
      <path d={SPARK} fill={color} />
    </svg>
  );
}

function Cloud() {
  return (
    <svg viewBox="-30 -18 60 34">
      <g fill="currentColor">
        <ellipse cx="-14" cy="4" rx="13" ry="9" />
        <ellipse cx="0" cy="-3" rx="14" ry="13" />
        <ellipse cx="14" cy="4" rx="12" ry="9" />
        <rect x="-24" y="2" width="48" height="12" rx="6" />
      </g>
    </svg>
  );
}

type Prop = {
  el: React.ReactNode;
  /** Position as % of the viewport, size in px. */
  x: number;
  y: number;
  size: number;
  kind: "bob" | "twinkle" | "drift";
  delay: number;
  dur: number;
  rot?: number;
  phoneHidden?: boolean;
};

const PROPS: Prop[] = [
  { el: <HeartSticker />, x: 6, y: 18, size: 44, kind: "bob", delay: 0, dur: 7, rot: -10 },
  { el: <StarSticker />, x: 90, y: 12, size: 30, kind: "bob", delay: 1.2, dur: 6, rot: 12 },
  { el: <Sparkle />, x: 14, y: 8, size: 18, kind: "twinkle", delay: 0.4, dur: 2.6 },
  { el: <Sparkle color="#8F75F5" />, x: 84, y: 34, size: 16, kind: "twinkle", delay: 1.6, dur: 3.1 },
  { el: <Heart />, x: 93, y: 56, size: 22, kind: "bob", delay: 2.1, dur: 8, rot: 8, phoneHidden: true },
  { el: <HeartSticker />, x: 88, y: 78, size: 38, kind: "bob", delay: 0.8, dur: 9, rot: 9, phoneHidden: true },
  { el: <StarSticker />, x: 4, y: 62, size: 26, kind: "bob", delay: 2.6, dur: 7.5, rot: -14, phoneHidden: true },
  { el: <Sparkle />, x: 9, y: 84, size: 14, kind: "twinkle", delay: 2.2, dur: 2.8, phoneHidden: true },
  { el: <Heart />, x: 7, y: 42, size: 18, kind: "bob", delay: 3.4, dur: 6.5, rot: -6, phoneHidden: true },
  { el: <Sparkle color="#FF9DB5" />, x: 95, y: 92, size: 14, kind: "twinkle", delay: 0.9, dur: 3.4, phoneHidden: true },
  { el: <Cloud />, x: -10, y: 26, size: 120, kind: "drift", delay: 0, dur: 70 },
  { el: <Cloud />, x: -10, y: 70, size: 90, kind: "drift", delay: -38, dur: 90 },
];

export default function Backdrop() {
  return (
    <div className="backdrop" aria-hidden="true">
      <div className="glow glow-a" />
      <div className="glow glow-b" />
      <div className="glow glow-c" />
      {PROPS.map((p, i) => (
        <div
          key={i}
          className={`prop prop-${p.kind}${p.phoneHidden ? " phone-hidden" : ""}`}
          style={
            {
              left: `${p.x}%`,
              top: `${p.y}%`,
              width: p.size,
              "--rot": `${p.rot ?? 0}deg`,
              animationDelay: `${p.delay}s`,
              animationDuration: `${p.dur}s`,
            } as React.CSSProperties
          }
        >
          {p.el}
        </div>
      ))}
    </div>
  );
}
