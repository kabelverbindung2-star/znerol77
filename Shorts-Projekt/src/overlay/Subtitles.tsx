import React from "react";
import { useCurrentFrame, useVideoConfig, spring, interpolate } from "remotion";
import { LINES } from "../timing";

// Zahlen/Abkürzungen nach ihrer GESPROCHENEN Länge gewichten
const SPOKEN: Record<string, string> = {
  "1932": "neunzehnhundertzweiunddreißig", "20.000": "zwanzigtausend", "2": "zwei", "10.000": "zehntausend", "5": "fünf",
  "986": "neunhundertsechsundachtzig", "57.000": "siebenundfünfzigtausend", "6": "sechs", "MG": "Maschinengewehr", "MG-Feuer": "Maschinengewehren",
};
type Word = { w: string; a: number; b: number };
type Chunk = { words: Word[]; a: number; b: number };
// Wörter proportional zur Silbenlänge auf die gemessene Satzdauer verteilen, in Häppchen à max. 3 Wörter
const chunks: Chunk[] = (() => {
  const out: Chunk[] = [];
  LINES.forEach((l, li) => {
    const ws = l.sub.split(" ");
    const weight = ws.map((w) => {
      const core = w.replace(/[^\p{L}\d.\-]/gu, "").replace(/\.$/, "");
      const spoken = SPOKEN[core] ?? core;
      return Math.max(2, spoken.length) + (/[.,:?!]$/.test(w) ? 3 : 0);
    });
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
  // Mindeststandzeit 0,5 s: zu kurze Häppchen mit dem Nachbarn zusammenlegen
  for (let i = 0; i < out.length; i++) {
    if (out[i].b - out[i].a >= 0.5) continue;
    if (i + 1 < out.length && out[i + 1].a - out[i].b < 0.3) {
      out[i + 1] = { words: [...out[i].words, ...out[i + 1].words], a: out[i].a, b: out[i + 1].b };
      out.splice(i, 1); i--;
    } else if (i > 0) {
      out[i - 1] = { words: [...out[i - 1].words, ...out[i].words], a: out[i - 1].a, b: out[i].b };
      out.splice(i, 1); i--;
    }
  }
  return out;
})();

const KEY = /^(VÖGEL|20\.000|2|10\.000|986|57\.000|6|5|Panzer\.|Armee|Bauern\.|Emus|davon\.|klemmte|1932|Krieg)/;

export const Subtitles: React.FC = () => {
  const f = useCurrentFrame();
  const { fps } = useVideoConfig();
  const t = f / fps;
  const c = chunks.find((k) => t >= k.a && t < k.b);
  if (!c) return null;
  // lange Wörter automatisch verkleinern, damit nichts über den Rand läuft (Breite Luckiest ≈ 0,62 em je Zeichen)
  const longest = Math.max(...c.words.map((w) => w.w.length));
  const fs = Math.min(104, Math.floor(900 / (longest * 0.62)));
  const pop = spring({ frame: f - Math.round(c.a * fps), fps, config: { damping: 11, stiffness: 220, mass: 0.6 } });
  return (
    <div style={{ position: "absolute", left: 60, right: 60, top: 1180, display: "flex", justifyContent: "center", flexWrap: "wrap", gap: "0 26px", transform: `scale(${interpolate(pop, [0, 1], [0.7, 1])}) rotate(${interpolate(pop, [0, 1], [-3, 0])}deg)` }}>
      {c.words.map((w, i) => {
        const active = t >= w.a;
        const key = KEY.test(w.w);
        return (
          <span key={i} style={{
            fontFamily: "Luckiest", fontSize: fs, lineHeight: 1.12, letterSpacing: 1,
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
