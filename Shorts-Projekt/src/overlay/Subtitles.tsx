import React from "react";
import { useCurrentFrame, useVideoConfig, spring, interpolate } from "remotion";
import { LINES } from "../timing";

type Word = { w: string; a: number; b: number };
type Chunk = { words: Word[]; a: number; b: number };
// Wörter proportional zur Silbenlänge auf die gemessene Satzdauer verteilen, in Häppchen à max. 3 Wörter
const chunks: Chunk[] = (() => {
  const out: Chunk[] = [];
  LINES.forEach((l, li) => {
    const ws = l.sub.split(" ");
    const weight = ws.map((w) => Math.max(2, w.replace(/[^\p{L}\d]/gu, "").length) + (/[.,:?!“]$/.test(w) ? 3 : 0));
    const sum = weight.reduce((x, y) => x + y, 0);
    let acc = l.start;
    const words: Word[] = ws.map((w, i) => { const d = (weight[i] / sum) * l.dur; const r = { w, a: acc, b: acc + d }; acc += d; return r; });
    let cur: Word[] = [];
    const flush = () => { if (cur.length) out.push({ words: cur, a: cur[0].a, b: cur[cur.length - 1].b }); cur = []; };
    words.forEach((w) => {
      const len = cur.map((c) => c.w).join(" ").length + w.w.length;
      if (cur.length >= 3 || len > 17) flush();
      cur.push(w);
      if (/[.?!:]$/.test(w.w)) flush();
    });
    flush();
    const next = LINES[li + 1];
    out[out.length - 1].b = next ? Math.min(next.start, l.start + l.dur + 0.4) : l.start + l.dur + 0.8;
  });
  for (let i = 0; i < out.length - 1; i++) if (out[i + 1].a - out[i].b < 0.25) out[i].b = out[i + 1].a;
  return out;
})();

const KEY = /^(VÖGEL|20\.000|2|10\.000|986|57\.034|6|Panzer\.“|Armee|Bauern\.|Emus|davon\.|klemmte|1932|Krieg)/;

export const Subtitles: React.FC = () => {
  const f = useCurrentFrame();
  const { fps } = useVideoConfig();
  const t = f / fps;
  const c = chunks.find((k) => t >= k.a && t < k.b);
  if (!c) return null;
  const pop = spring({ frame: f - Math.round(c.a * fps), fps, config: { damping: 11, stiffness: 220, mass: 0.6 } });
  return (
    <div style={{ position: "absolute", left: 60, right: 60, top: 1180, display: "flex", justifyContent: "center", flexWrap: "wrap", gap: "0 26px", transform: `scale(${interpolate(pop, [0, 1], [0.7, 1])}) rotate(${interpolate(pop, [0, 1], [-3, 0])}deg)` }}>
      {c.words.map((w, i) => {
        const active = t >= w.a;
        const key = KEY.test(w.w);
        return (
          <span key={i} style={{
            fontFamily: "Luckiest", fontSize: 104, lineHeight: 1.12, letterSpacing: 1,
            color: !active ? "rgba(255,255,255,0.0)" : key ? "#ffd93b" : "#ffffff",
            WebkitTextStroke: active ? "16px #120a10" : "0px transparent", paintOrder: "stroke fill",
            textShadow: active ? "0 10px 0 rgba(18,10,16,0.85)" : "none",
            transform: active ? `translateY(${t - w.a < 0.08 ? -10 : 0}px)` : "translateY(20px)",
            display: "inline-block",
          }}>{w.w.toUpperCase()}</span>
        );
      })}
    </div>
  );
};
