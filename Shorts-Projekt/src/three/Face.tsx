import React from "react";
import { G, P } from "./toon";

export type Mood = "neutral" | "happy" | "smug" | "shock" | "angry" | "sad" | "nervous" | "proud" | "cool";
export type Expr = { mood: Mood; blink?: number; look?: [number, number]; talk?: number };

// Gesicht, schaut nach +z; Ursprung = Mitte zwischen den Augen auf der Kopfoberfläche
export const Face: React.FC<{ e: Expr; eye?: number; gap?: number; mouth?: boolean; mouthY?: number; skin?: string; brow?: string }> = ({
  e, eye = 0.085, gap = 0.12, mouth = true, mouthY = -0.2, brow = "#1d1210",
}) => {
  const m = e.mood;
  const blink = e.blink ?? 0;
  const lid = m === "smug" || m === "cool" ? 0.55 : m === "sad" ? 0.75 : m === "shock" ? 1.18 : m === "angry" ? 0.8 : 1;
  const ey = Math.max(0.08, lid * (1 - blink));
  const [lx, ly] = e.look ?? [0, 0];
  // Brauen: [Höhe, Winkel innen] je Seite
  const B: Record<Mood, [number, number, number, number]> = {
    neutral: [0.03, 0, 0.03, 0], happy: [0.05, -0.15, 0.05, -0.15], smug: [0.07, -0.25, 0.0, 0.2],
    shock: [0.09, -0.2, 0.09, -0.2], angry: [-0.01, 0.5, -0.01, 0.5], sad: [0.04, -0.5, 0.04, -0.5],
    nervous: [0.06, -0.45, 0.06, -0.45], proud: [0.05, 0.15, 0.05, 0.15], cool: [0.0, 0.25, 0.0, 0.25],
  };
  const b = B[m];
  const pupil = m === "shock" ? 0.32 : 0.5;
  const eyes = [-1, 1].map((side) => {
    const x = side * gap;
    return (
      <group key={side} position={[x, 0, 0]}>
        <P g={G.sphere(eye)} c="#ffffff" s={[1, ey * 1.15, 0.55]} o={3} />
        <group position={[lx * eye * 0.35, ly * eye * 0.35 * ey, eye * 0.42]} scale={[1, ey, 1]}>
          <P g={G.sphere(eye * pupil)} c="#120a10" s={[1, 1.1, 0.5]} o={0} />
          <P g={G.sphere(eye * pupil * 0.32)} c="#ffffff" p={[eye * 0.14, eye * 0.16, eye * 0.2]} o={0} unlit />
        </group>
        {/* Braue */}
        <group position={[0, eye * 1.15 + (side < 0 ? b[0] : b[2]) + 0.02, eye * 0.35]} rotation={[0, 0, side * (side < 0 ? b[1] : b[3])]}>
          <P g={G.cap(eye * 0.22, eye * 1.2)} c={brow} r={[0, 0, Math.PI / 2]} o={0} />
        </group>
      </group>
    );
  });
  let mouthEl: React.ReactNode = null;
  if (mouth) {
    const talk = e.talk ?? 0;
    if (m === "shock" || talk > 0.3) {
      const open = m === "shock" ? 1 : 0.45 + talk * 0.4;
      mouthEl = (
        <group position={[0, mouthY, 0.0]}>
          <P g={G.sphere(0.075)} c="#3a0d14" s={[1.1, 1.3 * open, 0.5]} o={3} />
          <P g={G.sphere(0.045)} c="#ff6f7d" p={[0, -0.04 * open, 0.02]} s={[1.2, 0.6, 0.4]} o={0} />
        </group>
      );
    } else if (m === "angry") {
      mouthEl = (
        <group position={[0, mouthY, 0]}>
          <P g={G.box(0.2, 0.07, 0.04, 0.03)} c="#ffffff" o={3} />
          <P g={G.box(0.003, 0.07, 0.045, 0.001)} c="#3a0d14" o={0} />
        </group>
      );
    } else {
      const smile = m === "sad" || m === "nervous" ? -1 : 1;
      const w = m === "smug" ? 0.07 : m === "happy" || m === "proud" ? 0.1 : 0.08;
      mouthEl = (
        <group position={[m === "smug" ? 0.04 : 0, mouthY + (smile < 0 ? -0.03 : 0.02), 0]} rotation={[0, 0, (smile > 0 ? Math.PI : 0) + (m === "smug" ? 0.35 : 0)]}>
          <P g={G.torus(w, 0.016, Math.PI * (m === "nervous" ? 0.6 : 0.85))} c="#2a0b10" r={[0, 0, Math.PI * (m === "nervous" ? 0.2 : 0.075)]} o={0} />
        </group>
      );
    }
  }
  return (
    <group>
      {eyes}
      {mouthEl}
    </group>
  );
};

export const blinkAt = (t: number, seed: number) => {
  const period = 2.6 + (seed % 5) * 0.37;
  const ph = (t + seed * 0.71) % period;
  return ph < 0.12 ? Math.sin((ph / 0.12) * Math.PI) : 0;
};
