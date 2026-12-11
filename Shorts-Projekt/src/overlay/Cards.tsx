import React from "react";
import { useCurrentFrame, useVideoConfig, spring, interpolate } from "remotion";
import { T } from "../timing";

const Card: React.FC<{ a: number; b: number; top: number; rot?: number; bg: string; children: React.ReactNode }> = ({ a, b, top, rot = -3, bg, children }) => {
  const f = useCurrentFrame();
  const { fps } = useVideoConfig();
  const t = f / fps;
  if (t < a || t > b) return null;
  const s = spring({ frame: f - Math.round(a * fps), fps, config: { damping: 10, stiffness: 180, mass: 0.7 } });
  const out = interpolate(t, [b - 0.25, b], [1, 0], { extrapolateLeft: "clamp", extrapolateRight: "clamp" });
  return (
    <div style={{ position: "absolute", left: 0, right: 0, top, display: "flex", justifyContent: "center", opacity: out }}>
      <div style={{
        transform: `scale(${s * out}) rotate(${rot}deg)`, background: bg, border: "10px solid #120a10", borderRadius: 34,
        padding: "18px 44px 8px", boxShadow: "0 14px 0 #120a10", fontFamily: "Luckiest", color: "#fff", textAlign: "center",
        WebkitTextStroke: "10px #120a10", paintOrder: "stroke fill",
      }}>{children}</div>
    </div>
  );
};

export const Cards: React.FC = () => {
  const f = useCurrentFrame();
  const { fps } = useVideoConfig();
  const t = f / fps;
  const badge = interpolate(t, [0, 0.3, 3.4, 3.7], [0, 1, 1, 0], { extrapolateLeft: "clamp", extrapolateRight: "clamp" });
  return (
    <>
      <div style={{ position: "absolute", top: 150, left: 0, right: 0, display: "flex", justifyContent: "center", opacity: badge }}>
        <div style={{ transform: `scale(${0.6 + badge * 0.4})`, background: "#ffd93b", border: "9px solid #120a10", borderRadius: 999, padding: "12px 40px 4px", fontFamily: "Luckiest", fontSize: 64, color: "#120a10", boxShadow: "0 10px 0 #120a10" }}>WUSSTEST DU?</div>
      </div>
      <Card a={0.6} b={T.vogel - 0.1} top={320} bg="#e8452c" rot={4}><div style={{ fontSize: 150 }}>1932</div><div style={{ fontSize: 50 }}>AUSTRALIEN</div></Card>
      <Card a={T.feld + 0.4} b={T.bauern - 0.1} top={260} bg="#8a5a32"><div style={{ fontSize: 120 }}>20.000</div><div style={{ fontSize: 54 }}>EMUS</div></Card>
      <Card a={T.truck + 2.0} b={T.jagd - 0.1} top={240} bg="#5d7a2e" rot={3}><div style={{ fontSize: 86 }}>2 MGs</div><div style={{ fontSize: 66 }}>10.000 SCHUSS</div></Card>
      <Card a={T.jam + 0.1} b={T.panzer - 0.1} top={330} bg="#e8452c" rot={-6}><div style={{ fontSize: 140 }}>KLONK!</div></Card>
      <Card a={T.bilanz + 1.6} b={T.twist - 0.1} top={170} bg="#3b6fd8"><div style={{ fontSize: 110 }}>986 EMUS</div><div style={{ fontSize: 50 }}>CA. 10 SCHUSS PRO EMU</div></Card>
      <Card a={T.praemie + 1.6} b={T.ende - 0.1} top={240} bg="#2e9e5b" rot={3}><div style={{ fontSize: 120 }}>57.034</div><div style={{ fontSize: 50 }}>PRÄMIEN IN 6 MONATEN</div></Card>
      <Card a={T.end - 1.6} b={T.end + 1} top={300} bg="#ffd93b" rot={-2}><div style={{ fontSize: 96, color: "#fff" }}>EMUS 1 : 0 ARMEE</div></Card>
    </>
  );
};
