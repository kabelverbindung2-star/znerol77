import React from "react";
import { G, P, basic } from "./toon";

const OLIVE = "#5d7a2e";
const OLIVE_D = "#45601f";
export const LewisGun: React.FC<{ yaw?: number; pitch?: number; flash?: number; smoke?: number; t: number }> = ({ yaw = 0, pitch = 0, flash = 0, smoke = 0, t }) => (
  <group>
    <P g={G.cyl(0.04, 0.05, 0.9)} c="#2c2c30" p={[0, 0.45, 0]} />
    <group position={[0, 0.92, 0]} rotation={[0, yaw, pitch]}>
      <P g={G.cyl(0.085, 0.085, 0.75)} c="#33363d" p={[0.25, 0, 0]} r={[0, 0, Math.PI / 2]} />
      <P g={G.cyl(0.03, 0.03, 0.3)} c="#1d1f24" p={[0.75, 0, 0]} r={[0, 0, Math.PI / 2]} o={3} />
      <P g={G.cyl(0.21, 0.21, 0.06)} c="#2a2c31" p={[-0.05, 0.13, 0]} o={4} />
      <P g={G.box(0.4, 0.12, 0.08, 0.03)} c="#7a4a26" p={[-0.35, -0.05, 0]} r={[0, 0, -0.2]} o={4} />
      {flash > 0 ? (
        <group position={[0.95, 0, 0]} scale={flash} rotation={[t * 40, 0, 0]}>
          <mesh material={basic("#fff3a0")}><octahedronGeometry args={[0.22, 0]} /></mesh>
          <mesh material={basic("#ffb030")} scale={[1.8, 0.5, 0.5]}><octahedronGeometry args={[0.22, 0]} /></mesh>
        </group>
      ) : null}
      {smoke > 0
        ? [0, 1, 2, 3].map((i) => {
            const k = (smoke + i * 0.25) % 1;
            return <P key={i} g={G.sphere(0.12)} c="#cfc8d6" p={[0.75 + k * 0.2, k * 0.9, Math.sin(i * 2.1) * 0.15]} s={0.6 + k * 1.6} o={3} noShadow />;
          })
        : null}
    </group>
  </group>
);

export const Truck: React.FC<{ x: number; z: number; ry?: number; t: number; dist: number; gunYaw?: number; flash?: number; smoke?: number; children?: React.ReactNode }> = ({ x, z, ry = 0, t, dist, gunYaw = 0, flash = 0, smoke = 0, children }) => {
  const spin = -dist / 0.45;
  const shake = Math.sin(t * 40) * 0.01 * Math.min(1, Math.abs(dist) > 0 ? 1 : 0);
  return (
    <group position={[x, 0, z]} rotation={[0, ry, 0]}>
      {[2.0, -1.5].flatMap((wx) => [-1, 1].map((sd) => (
        <group key={`${wx}${sd}`} position={[wx, 0.45, sd * 0.85]} rotation={[0, 0, spin]}>
          <P g={G.cyl(0.45, 0.45, 0.3, 24)} c="#1e1e22" r={[Math.PI / 2, 0, 0]} />
          <P g={G.cyl(0.2, 0.2, 0.32, 12)} c="#b9b39a" r={[Math.PI / 2, 0, 0]} o={0} />
        </group>
      )))}
      <group position={[0, shake, 0]}>
        <P g={G.box(4.8, 0.25, 1.4, 0.05)} c="#2b2a26" p={[0.2, 0.75, 0]} />
        {/* Kotflügel */}
        {[2.0, -1.5].flatMap((wx) => [-1, 1].map((sd) => (
          <P key={`f${wx}${sd}`} g={G.cyl(0.58, 0.58, 0.36, 20, false, -Math.PI / 2, Math.PI)} c={OLIVE_D} p={[wx, 0.55, sd * 0.85]} r={[Math.PI / 2, 0, 0]} />
        )))}
        {/* Motorhaube + Kühler */}
        <P g={G.box(1.3, 0.7, 1.15, 0.15)} c={OLIVE} p={[2.25, 1.2, 0]} />
        <P g={G.box(0.12, 0.75, 1.05, 0.04)} c="#2a2a2a" p={[2.92, 1.18, 0]} />
        {[-1, 1].map((sd) => (
          <group key={sd} position={[2.95, 1.25, sd * 0.42]}>
            <P g={G.cyl(0.12, 0.12, 0.1)} c="#2a2a2a" r={[0, 0, Math.PI / 2]} o={3} />
            <mesh position={[0.06, 0, 0]} rotation={[0, 0, Math.PI / 2]} material={basic("#fff2b3")}><cylinderGeometry args={[0.09, 0.09, 0.02, 16]} /></mesh>
          </group>
        ))}
        {/* Fahrerhaus */}
        <P g={G.box(1.1, 1.25, 1.5, 0.12)} c={OLIVE} p={[1.1, 1.5, 0]} />
        <P g={G.box(0.05, 0.5, 1.2, 0.02)} c="#7fb6e8" p={[1.66, 1.75, 0]} o={3} />
        {[-1, 1].map((sd) => <P key={sd} g={G.box(0.6, 0.45, 0.05, 0.02)} c="#7fb6e8" p={[1.15, 1.75, sd * 0.76]} o={3} />)}
        <P g={G.box(1.25, 0.08, 1.6, 0.03)} c={OLIVE_D} p={[1.1, 2.15, 0]} />
        {/* Ladefläche */}
        <P g={G.box(2.7, 0.14, 1.75, 0.03)} c="#7a5a35" p={[-0.85, 0.95, 0]} />
        {[-1, 1].map((sd) => <P key={sd} g={G.box(2.7, 0.4, 0.07, 0.02)} c={OLIVE} p={[-0.85, 1.2, sd * 0.86]} />)}
        <P g={G.box(0.07, 0.4, 1.75, 0.02)} c={OLIVE} p={[-2.17, 1.2, 0]} />
        <P g={G.box(0.5, 0.3, 0.4, 0.03)} c="#6a4a26" p={[-1.7, 1.17, -0.5]} />
        <P g={G.box(0.5, 0.3, 0.4, 0.03)} c="#6a4a26" p={[-1.7, 1.17, 0.0]} />
        {/* Zwei Lewis-MGs */}
        <group position={[-0.25, 1.0, 0.45]}><LewisGun t={t} yaw={gunYaw} flash={flash} smoke={smoke} /></group>
        <group position={[-0.25, 1.0, -0.45]}><LewisGun t={t} yaw={gunYaw} flash={flash > 0 ? Math.max(0, Math.sin(t * 50 + 1)) * 1.1 : 0} smoke={smoke > 0 ? smoke * 0.8 : 0} /></group>
        {children}
      </group>
    </group>
  );
};
