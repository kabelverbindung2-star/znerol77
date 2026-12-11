import React from "react";
import { G, P, clamp } from "./toon";
import { Face, Expr, blinkAt } from "./Face";

export type EmuProps = {
  x: number; z: number; ry?: number; t: number; gait?: "idle" | "walk" | "run" | "peck" | "hop";
  speed?: number; e?: Expr; neckYaw?: number; neckPitch?: number; s?: number; sweat?: number; beak?: number; seed?: number; y?: number;
};
const FEATHER = "#6a4330";
const FEATHER_D = "#4a2c22";
const SKIN = "#4f86e8";
const LEG = "#8a8d99";

export const Emu: React.FC<EmuProps> = ({ x, z, ry = 0, t, gait = "idle", speed = 1, e = { mood: "neutral" }, neckYaw = 0, neckPitch = 0, s = 1, sweat = 0, beak = 0, seed = 0, y = 0 }) => {
  const run = gait === "run" ? 1 : gait === "walk" ? 0.5 : 0;
  const freq = gait === "run" ? 12 : 6.5;
  const ph = t * freq * speed + seed * 1.7;
  const hop = gait === "hop" ? Math.abs(Math.sin(t * 7 + seed)) * 0.35 : 0;
  const bob = run > 0 ? Math.abs(Math.sin(ph)) * 0.1 * run : Math.sin(t * 2.1 + seed) * 0.015;
  const peck = gait === "peck" ? Math.pow(Math.max(0, Math.sin(t * 3.1 + seed * 2.3)), 3) : 0;
  const lean = run * 0.28;
  const pitch = neckPitch + peck * 1.55 + run * 0.55 - 0.08 + Math.sin(t * 1.7 + seed) * 0.04;
  const leg = (side: number) => {
    const a = run > 0 ? Math.sin(ph + (side > 0 ? 0 : Math.PI)) * 0.85 * run : 0;
    const knee = run > 0 ? (0.5 + 0.5 * Math.cos(ph + (side > 0 ? 0 : Math.PI))) * 1.2 * run : hop > 0.05 ? 0.6 : 0;
    return (
      <group key={side} position={[side * 0.17, 0.85, -0.05]} rotation={[a - lean, 0, 0]}>
        <P g={G.cap(0.11, 0.2)} c={FEATHER} p={[0, -0.12, 0]} />
        <P g={G.cap(0.05, 0.36)} c={LEG} p={[0, -0.24, 0]} />
        <group position={[0, -0.43, 0]} rotation={[-knee, 0, 0]}>
          <P g={G.cap(0.045, 0.34)} c={LEG} p={[0, -0.2, 0]} />
          <group position={[0, -0.41, 0.02]} rotation={[knee * 0.6 + lean, 0, 0]}>
            {[-0.45, 0, 0.45].map((r, i) => (
              <P key={i} g={G.cap(0.03, 0.14)} c={LEG} p={[Math.sin(r) * 0.06, 0, 0.08]} r={[Math.PI / 2, r, 0]} o={3} />
            ))}
          </group>
        </group>
      </group>
    );
  };
  const blink = blinkAt(t, seed);
  return (
    <group position={[x, y + hop, z]} rotation={[0, ry, 0]} scale={s}>
      <group position={[0, bob, 0]}>
        {leg(1)}
        {leg(-1)}
        <group position={[0, 1.15, 0]} rotation={[lean * 0.6, 0, 0]}>
          {/* Körper: zottelige Federkugel */}
          <P g={G.sphere(0.5)} c={FEATHER} s={[0.95, 0.8, 1.2]} o={6} />
          <P g={G.sphere(0.3)} c={FEATHER_D} p={[0, 0.12, -0.5]} s={[1, 0.9, 1]} o={5} />
          {[-1, 1].map((sd) => (
            <P key={sd} g={G.sphere(0.2)} c={FEATHER_D} p={[sd * 0.38, -0.22, -0.15]} s={[0.7, 1, 1.4]} o={4} />
          ))}
          <P g={G.sphere(0.22)} c={FEATHER} p={[0, -0.33, -0.35]} s={[1.3, 0.8, 1]} o={4} />
          {/* Hals */}
          <group position={[0, 0.25, 0.45]} rotation={[pitch, neckYaw * 0.4, 0]}>
            <P g={G.cap(0.1, 0.25)} c={FEATHER} p={[0, 0.1, 0]} o={5} />
            <P g={G.cap(0.075, 0.45)} c={SKIN} p={[0, 0.42, 0]} o={5} />
            <group position={[0, 0.72, 0]} rotation={[-pitch * 0.85, neckYaw * 0.7, 0]}>
              <P g={G.sphere(0.2)} c={SKIN} s={[1, 1, 1.05]} o={5} />
              <P g={G.sphere(0.12)} c={FEATHER_D} p={[0, 0.14, -0.06]} s={[1.1, 0.7, 1.3]} o={4} />
              {/* Schnabel */}
              <group position={[0, -0.04, 0.15]}>
                <P g={G.cone(0.08, 0.26)} c="#3b3236" p={[0, 0.0, 0.12]} r={[Math.PI / 2, 0, 0]} s={[1, 1, 0.5]} o={4} />
                <group rotation={[clamp(beak) * 0.5, 0, 0]}>
                  <P g={G.cone(0.065, 0.2)} c="#2b2326" p={[0, -0.04, 0.09]} r={[Math.PI / 2, 0, 0]} s={[1, 1, 0.4]} o={3} />
                </group>
              </group>
              <group position={[0, 0.06, 0.13]}>
                <Face e={{ ...e, blink: Math.max(blink, e.blink ?? 0) }} eye={0.085} gap={0.085} mouth={false} />
              </group>
              {sweat > 0 ? (
                <group position={[0.22, 0.12 - ((t * 0.6) % 1) * 0.15, 0.05]} scale={sweat}>
                  <P g={G.sphere(0.045)} c="#8fd3ff" o={3} />
                  <P g={G.cone(0.04, 0.07)} c="#8fd3ff" p={[0, 0.045, 0]} o={0} />
                </group>
              ) : null}
            </group>
          </group>
        </group>
      </group>
    </group>
  );
};
