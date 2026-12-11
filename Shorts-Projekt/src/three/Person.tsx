import React from "react";
import { G, P } from "./toon";
import { Face, Expr, blinkAt } from "./Face";

export type Look = { skin: string; shirt: string; pants: string; hat: "slouch" | "straw" | "cap"; hatC: string; mustache?: boolean; beard?: string; boots?: string };
export const MAJOR: Look = { skin: "#f4b48a", shirt: "#b59a52", pants: "#8f7b3c", hat: "slouch", hatC: "#6d6636", mustache: true, boots: "#3a2618" };
export const FARMER: Look = { skin: "#e9a479", shirt: "#e0453a", pants: "#2f6fe0", hat: "straw", hatC: "#f5c84a", beard: "#8a4b2a", boots: "#4a2c1a" };
export const FARMER2: Look = { skin: "#c98a62", shirt: "#3fb06a", pants: "#3a4fb8", hat: "straw", hatC: "#f2d36a", mustache: true, boots: "#4a2c1a" };
export const FARMER3: Look = { skin: "#f0bf98", shirt: "#f08a2c", pants: "#6a4fc0", hat: "cap", hatC: "#c0392b", boots: "#3a2618" };

export type PersonProps = {
  x: number; y?: number; z: number; ry?: number; t: number; look: Look; e: Expr;
  walk?: number; sit?: boolean; armL?: [number, number]; armR?: [number, number]; headTilt?: number; seed?: number; s?: number;
  holdR?: React.ReactNode; holdL?: React.ReactNode; lean?: number;
};

export const Person: React.FC<PersonProps> = ({ x, y = 0, z, ry = 0, t, look, e, walk = 0, sit = false, armL = [0, 0.15], armR = [0, 0.15], headTilt = 0, seed = 0, s = 1, holdR, holdL, lean = 0 }) => {
  const ph = t * 9 + seed;
  const sw = Math.sin(ph) * 0.6 * walk;
  const bob = walk > 0 ? Math.abs(Math.cos(ph)) * 0.05 * walk : Math.sin(t * 2 + seed) * 0.008;
  const hipY = sit ? 0.5 : 0.66;
  const legs = [-1, 1].map((sd) => (
    <group key={sd} position={[sd * 0.14, hipY, 0]} rotation={[sit ? -1.5 : sd * sw, 0, 0]}>
      <P g={G.cap(0.12, 0.3)} c={look.pants} p={[0, -0.25, 0]} />
      <group position={[0, -0.5, 0]} rotation={[sit ? 1.5 : 0, 0, 0]}>
        <P g={G.cap(0.11, 0.06)} c={look.pants} p={[0, -0.03, 0]} o={4} />
        <P g={G.box(0.22, 0.14, 0.34, 0.06)} c={look.boots ?? "#3a2618"} p={[0, -0.1, 0.06]} />
      </group>
    </group>
  ));
  const arm = (sd: number, a: [number, number], hold?: React.ReactNode) => (
    <group position={[sd * 0.37, hipY + 0.6, 0]} rotation={[a[0] - sd * sw * 0.8, 0, sd * a[1]]}>
      <P g={G.cap(0.09, 0.32)} c={look.shirt} p={[0, -0.22, 0]} />
      <P g={G.sphere(0.11)} c={look.skin} p={[0, -0.48, 0]} />
      <group position={[0, -0.5, 0]}>{hold}</group>
    </group>
  );
  return (
    <group position={[x, y, z]} rotation={[0, ry, 0]} scale={s}>
      <group position={[0, bob, 0]} rotation={[lean, 0, 0]}>
        {legs}
        {/* Rumpf */}
        <P g={G.cap(0.32, 0.32)} c={look.shirt} p={[0, hipY + 0.36, 0]} s={[1.05, 1, 0.85]} o={6} />
        {look.hat === "straw" ? (
          <P g={G.box(0.42, 0.36, 0.2, 0.06)} c={look.pants} p={[0, hipY + 0.25, 0.2]} />
        ) : (
          <P g={G.cyl(0.33, 0.33, 0.07)} c="#5a3a1c" p={[0, hipY + 0.16, 0]} s={[1.02, 1, 0.86]} o={4} />
        )}
        {arm(-1, armL, holdL)}
        {arm(1, armR, holdR)}
        {/* Kopf */}
        <group position={[0, hipY + 1.0, 0]} rotation={[0, 0, headTilt]}>
          <P g={G.sphere(0.34)} c={look.skin} o={6} />
          {[-1, 1].map((sd) => (
            <P key={sd} g={G.sphere(0.08)} c={look.skin} p={[sd * 0.33, -0.02, 0]} s={[0.6, 1, 1]} o={4} />
          ))}
          {look.beard ? <P g={G.sphere(0.3)} c={look.beard} p={[0, -0.16, 0.08]} s={[1.05, 0.75, 0.9]} o={5} /> : null}
          <P g={G.sphere(0.1)} c={look.skin} p={[0, -0.04, 0.34]} s={[1, 0.9, 1]} o={4} />
          {look.mustache ? (
            <group position={[0, -0.12, 0.33]}>
              {[-1, 1].map((sd) => (
                <P key={sd} g={G.cap(0.045, 0.13)} c="#4a2a18" p={[sd * 0.09, 0, 0]} r={[0, 0, sd * 1.25]} o={4} />
              ))}
            </group>
          ) : null}
          <group position={[0, 0.08, 0.3]}>
            <Face e={{ ...e, blink: Math.max(blinkAt(t, seed + 3), e.blink ?? 0) }} eye={0.08} gap={0.12} mouthY={look.mustache || look.beard ? -0.26 : -0.24} />
          </group>
          {/* Hut */}
          {look.hat === "slouch" ? (
            <group position={[0, 0.24, 0]} rotation={[-0.08, 0, 0]}>
              <P g={G.cyl(0.52, 0.52, 0.04, 30)} c={look.hatC} o={5} noShadow />
              <P g={G.cyl(0.24, 0.3, 0.24)} c={look.hatC} p={[0, 0.13, 0]} o={5} noShadow />
              <P g={G.cyl(0.305, 0.305, 0.06)} c="#3b3520" p={[0, 0.04, 0]} o={0} noShadow />
              <group position={[0.5, 0.02, 0]} rotation={[0, 0, 1.35]}>
                <P g={G.cyl(0.36, 0.36, 0.04, 24, false, 0, Math.PI)} c={look.hatC} r={[0, Math.PI / 2, 0]} o={5} noShadow />
              </group>
            </group>
          ) : look.hat === "straw" ? (
            <group position={[0, 0.24, 0]} rotation={[-0.1, 0, 0.05]}>
              <P g={G.cyl(0.6, 0.6, 0.04, 30)} c={look.hatC} o={5} noShadow />
              <P g={G.cyl(0.26, 0.3, 0.22)} c={look.hatC} p={[0, 0.12, 0]} o={5} noShadow />
              <P g={G.cyl(0.305, 0.305, 0.06)} c="#c0392b" p={[0, 0.04, 0]} o={0} noShadow />
            </group>
          ) : (
            <group position={[0, 0.2, 0]} rotation={[-0.15, 0, 0]}>
              <P g={G.sphere(0.35, 24, 12)} c={look.hatC} s={[1, 0.6, 1]} o={5} noShadow />
              <P g={G.cyl(0.25, 0.25, 0.04)} c={look.hatC} p={[0, -0.02, 0.32]} s={[1, 1, 0.8]} o={4} noShadow />
            </group>
          )}
        </group>
      </group>
    </group>
  );
};

export const MoneyBag: React.FC<{ s?: number }> = ({ s = 1 }) => (
  <group scale={s} position={[0, -0.3, 0.05]}>
    <P g={G.sphere(0.28)} c="#d9b26a" s={[1, 0.95, 1]} o={5} />
    <P g={G.cone(0.14, 0.2)} c="#d9b26a" p={[0, 0.3, 0]} r={[Math.PI, 0, 0]} o={4} />
    <P g={G.torus(0.09, 0.025)} c="#8a5a2a" p={[0, 0.22, 0]} r={[Math.PI / 2, 0, 0]} o={0} />
    <P g={G.cyl(0.12, 0.12, 0.02)} c="#ffd23f" p={[0, 0, 0.27]} r={[Math.PI / 2, 0, 0]} o={3} />
  </group>
);
