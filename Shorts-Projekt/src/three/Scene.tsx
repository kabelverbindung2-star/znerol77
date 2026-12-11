import React, { useMemo } from "react";
import * as THREE from "three";
import { useThree } from "@react-three/fiber";
import { T } from "../timing";
import { World } from "./World";
import { Emu, EmuProps } from "./Emu";
import { Person, MAJOR, FARMER, FARMER2, FARMER3, MoneyBag } from "./Person";
import { Truck } from "./Truck";
import { G, P, clamp, lerp, ramp, rng, smoother, basic } from "./toon";
import { Mood } from "./Face";

type V = [number, number, number];
type Key = { t: number; p: V; l: V; f?: number };

// ---------- Kamera: Catmull-Rom-Fahrt durch Keyframes, weich ausgeglichen ----------
// Monotone kubische Hermite-Interpolation je Achse (Fritsch-Butland): weich, aber ohne Überschwingen
const mono = (ts: number[], ys: number[], t: number) => {
  const n = ts.length;
  if (t <= ts[0]) return ys[0];
  if (t >= ts[n - 1]) return ys[n - 1];
  let i = 0;
  while (t > ts[i + 1]) i++;
  const d = (k: number) => (ys[k + 1] - ys[k]) / (ts[k + 1] - ts[k]);
  const m = (k: number) => {
    if (k === 0 || k === n - 1) return 0;
    const a = d(k - 1), b = d(k);
    if (a * b <= 0) return 0;
    const h0 = ts[k] - ts[k - 1], h1 = ts[k + 1] - ts[k];
    return (3 * (h0 + h1)) / ((2 * h1 + h0) / a + (h1 + 2 * h0) / b);
  };
  const h = ts[i + 1] - ts[i], u = (t - ts[i]) / h;
  const u2 = u * u, u3 = u2 * u;
  return (2 * u3 - 3 * u2 + 1) * ys[i] + (u3 - 2 * u2 + u) * h * m(i) + (-2 * u3 + 3 * u2) * ys[i + 1] + (u3 - u2) * h * m(i + 1);
};
export const sample = (K: Key[], t: number) => {
  const ts = K.map((k) => k.t);
  const v = (k: "p" | "l") => [0, 1, 2].map((j) => mono(ts, K.map((q) => q[k][j]), t)) as V;
  return { p: v("p"), l: v("l"), f: mono(ts, K.map((q) => q.f ?? 44), t) };
};

// LKW-Weg
const truckX = (t: number) => {
  if (t < T.twist - 0.1) return lerp(-40, -5, 1 - Math.pow(1 - clamp((t - (T.truck - 0.4)) / 3.4), 3));
  return lerp(-5, 55, Math.pow(clamp((t - T.twist + 0.1) / 2.4), 2));
};
const TZ = 5;
const GUN_YAW = 1.15;

export const cameraKeys = (): Key[] => [
  // Hook: Emu im Weizen, Ranfahrt von weiter hinten, Punch-in bei "Gegen Vögel"
  { t: 0, p: [1.8, 2.35, 3.0], l: [0.55, 1.05, -3.1], f: 40 },
  { t: T.vogel - 0.1, p: [1.05, 2.25, 0.1], l: [0.55, 1.2, -3.1], f: 40 },
  { t: T.vogel + 0.3, p: [0.8, 2.25, -0.9], l: [0.55, 1.4, -3.1], f: 40 },
  { t: T.feld, p: [0.7, 2.2, -0.6], l: [0.5, 1.75, -3.4], f: 42 },
  // Feld: Kran nach oben, ganze Herde
  { t: T.feld + 1.3, p: [-1.5, 8.5, 7.5], l: [0, 0.3, -8], f: 46 },
  { t: T.bauern - 0.6, p: [1.5, 6.8, 5.8], l: [2.5, 0.6, -7], f: 46 },
  // Bauer am Zaun (Zwischenkey: Blick schon auf dem Bauern)
  { t: T.bauern, p: [4.2, 4.0, -1.5], l: [6.6, 1.4, -1.5], f: 44 },
  { t: T.bauern + 0.6, p: [5.7, 1.85, -4.7], l: [6.95, 1.45, -1.15], f: 42 },
  { t: T.truck - 0.35, p: [5.55, 1.8, -4.4], l: [6.95, 1.5, -1.15], f: 42 },
  // LKW kommt
  { t: T.truck + 1.1, p: [-17, 2.8, 14.5], l: [truckX(T.truck + 1.1), 1.4, TZ], f: 44 },
  { t: T.truck + 2.3, p: [-5.5, 2.2, 12.5], l: [truckX(T.truck + 2.3) - 0.5, 1.6, TZ], f: 44 },
  { t: T.jagd - 0.7, p: [-1.7, 1.5, 9.6], l: [-5.7, 2.2, TZ], f: 44 },
  { t: T.jagd, p: [-1.5, 1.6, 9.3], l: [-5.7, 2.3, TZ], f: 44 },
  // Jagd: über den LKW aufs Feld
  { t: T.jagd + 1.2, p: [-9.5, 6.2, 12], l: [0.5, 0.4, -6], f: 46 },
  { t: T.jam - 0.55, p: [-8.8, 5.6, 11], l: [1.0, 0.4, -6.5], f: 46 },
  // Ladehemmung: nah an den Major (Zwischenkey: Blick zuerst auf den Major)
  { t: T.jam + 0.2, p: [-8.6, 4.4, 7.0], l: [-5.95, 2.2, 5], f: 45 },
  { t: T.jam + 0.65, p: [-7.7, 3.0, 2.6], l: [-5.95, 2.45, 5], f: 44 },
  { t: T.panzer - 0.55, p: [-7.55, 2.95, 2.75], l: [-5.95, 2.45, 5], f: 44 },
  // "Wie Panzer": Untersicht, Emu marschiert auf die Kamera zu
  { t: T.panzer + 0.2, p: [0.5, 2.6, 4.0], l: [4.5, 1.6, 2.5], f: 46 },
  { t: T.panzer + 0.95, p: [9.35, 0.4, 4.6], l: [9.0, 1.65, 0.2], f: 46 },
  { t: T.bilanz - 0.3, p: [9.25, 0.45, 4.5], l: [9.0, 1.9, 1.6], f: 46 },
  // Bilanz: Major traurig auf Munitionskisten
  { t: T.bilanz + 0.7, p: [0.2, 1.95, 11.4], l: [-2.6, 1.6, 7.4], f: 42 },
  { t: T.twist - 0.3, p: [-5.2, 1.85, 11.6], l: [-2.7, 1.6, 7.4], f: 42 },
  // Armee zieht ab (hohe Kamera, damit der LKW die Emus nicht verdeckt)
  { t: T.twist + 0.7, p: [-6, 3.0, 13.5], l: [truckX(T.twist + 0.7), 1.8, TZ], f: 46 },
  { t: T.unddann + 0.3, p: [3.2, 4.6, 11.0], l: [6.6, 1.3, 0.2], f: 46 },
  { t: T.praemie - 0.3, p: [3.0, 4.4, 10.8], l: [6.6, 1.3, 0.2], f: 46 },
  // Prämie: Bauern marschieren
  { t: T.praemie + 0.5, p: [-1.8, 1.9, 8.2], l: [-5.2, 1.35, 2.0], f: 44 },
  { t: T.praemie + 2.6, p: [1.6, 2.0, 8.2], l: [-0.6, 1.35, 2.0], f: 44 },
  { t: T.ende - 0.4, p: [5.4, 2.0, 7.0], l: [6.6, 1.55, 0.4], f: 44 },
  // Ende: Face-off, dann Kran nach oben – Figuren bleiben im oberen Bildteil
  { t: T.ende + 0.5, p: [3.5, 1.9, 7.0], l: [3.45, 1.65, 1.5], f: 42 },
  { t: T.ende + 1.9, p: [3.5, 1.95, 6.6], l: [3.45, 1.7, 1.5], f: 42 },
  { t: T.end, p: [3.0, 6.5, 15.5], l: [4.5, 0.0, -4], f: 46 },
];

// ---------- Herde ----------
const herd = (() => {
  const r = rng(42);
  const out: { fx: number; fz: number; gx: number; gz: number; seed: number }[] = [];
  for (let i = 0; i < 14; i++) {
    const fx = -9 + r() * 18, fz = -13 + r() * 8.5;
    if (Math.abs(fx - 0.5) < 1.5 && fz > -6) { i--; continue; }
    out.push({ fx, fz, gx: 4.6 + (i % 5) * 1.05 + r() * 0.3, gz: -1.1 + Math.floor(i / 5) * 1.05 + r() * 0.25, seed: i * 3 + 1 });
  }
  return out;
})();

const herdEmu = (h: (typeof herd)[0], i: number, t: number): EmuProps | null => {
  if (t < T.jagd + 0.2) return { x: h.fx, z: h.fz, ry: Math.sin(h.seed) * 1.5, t, gait: "peck", seed: h.seed, e: { mood: "happy" } };
  if (t < T.bilanz) {
    const ts = T.jagd + 0.2 + (i % 5) * 0.06;
    const dx = h.fx - (-5), dz = h.fz - TZ;
    const a = Math.atan2(dx, dz) + Math.sin(h.seed * 7) * 0.7;
    const k = Math.max(0, t - ts);
    const d = k * k * 3 + k * 4;
    return { x: h.fx + Math.sin(a) * d, z: h.fz + Math.cos(a) * d, ry: a, t, gait: "run", speed: 1.1, seed: h.seed, e: { mood: "shock" } };
  }
  if (t < T.twist) return null;
  const nervous = t > T.praemie + 1.0;
  if (!nervous) return { x: h.gx, z: h.gz, ry: Math.sin(h.seed) * 0.6, t, gait: t > T.twist + 0.4 ? "hop" : "idle", seed: h.seed, e: { mood: "happy" } };
  return { x: h.gx, z: h.gz, ry: -Math.PI / 2 + Math.sin(h.seed) * 0.25, t, gait: "idle", seed: h.seed, e: { mood: "nervous", look: [-0.6, 0] }, sweat: ramp(t, T.praemie + 1, T.praemie + 1.5) };
};

// ---------- Held-Emu ----------
const hero = (t: number): EmuProps | null => {
  if (t < T.jagd + 0.2) {
    const up = t > T.vogel - 0.15;
    return {
      x: 0.5, z: -3.6, ry: 0.15, t, gait: up ? "idle" : "peck", seed: 0,
      e: { mood: up ? "smug" : "neutral", look: up ? [0.4, 0.1] : [0, -0.4] },
      neckYaw: up ? 0.35 * ramp(t, T.vogel - 0.15, T.vogel + 0.25) : 0, beak: up ? 0 : Math.max(0, Math.sin(t * 9)) * 0.6,
    };
  }
  if (t < T.panzer - 0.2) {
    const k = Math.max(0, t - T.jagd - 0.2);
    return { x: 0.5 + k * 2.5, z: -3.6 - k * k * 2 - k * 3, ry: Math.PI * 0.85, t, gait: "run", seed: 0, e: { mood: "shock" } };
  }
  if (t < T.bilanz) {
    const k = clamp((t - T.panzer) / (T.bilanz - T.panzer));
    return { x: 9, z: lerp(-1.4, 2.0, k), ry: 0, t, gait: "walk", speed: 0.75, seed: 0, e: { mood: "cool", look: [0, 0.15] }, neckPitch: -0.15 };
  }
  if (t < T.twist) {
    const k = clamp((t - T.bilanz - 1.2) / 3.5);
    return { x: lerp(1.5, -1.2, k), z: 4.2, ry: -Math.PI / 2, t, gait: k > 0 && k < 1 ? "walk" : "idle", seed: 0, e: { mood: "smug", look: [0.6, 0] }, neckYaw: k >= 1 ? 1.0 : 0.6 };
  }
  if (t < T.ende - 0.4) return { x: 4.4, z: 1.4, ry: -Math.PI / 2, t, gait: t < T.praemie + 1 ? "hop" : "idle", seed: 0, e: { mood: t < T.praemie + 1 ? "happy" : "nervous", look: [-0.5, 0] }, sweat: ramp(t, T.praemie + 1, T.praemie + 1.6) };
  return { x: 4.4, z: 1.4, ry: -Math.PI / 2 + 0.3, t, gait: "idle", seed: 0, e: { mood: "nervous", look: [-0.7, 0.1] }, sweat: 1, neckYaw: 0.5, beak: t > T.ende + 1.2 && t < T.ende + 1.6 ? 0.5 : 0 };
};

const talk = (t: number, a: number, b: number) => (t > a && t < b ? Math.max(0, Math.sin(t * 22)) : 0);

const greyMat = new THREE.MeshLambertMaterial({ color: "#bfbfbf" });
export const Scene: React.FC<{ frame: number; fps: number; grey?: boolean }> = ({ frame, fps, grey }) => {
  const t = frame / fps;
  const { camera, scene } = useThree();
  scene.overrideMaterial = grey ? greyMat : null;
  const K = useMemo(cameraKeys, []);
  const cam = sample(K, t);
  const firing = t > T.jagd && t < T.jam;
  const shakeAmt = firing ? 0.035 : t > T.jam && t < T.jam + 0.3 ? 0.06 : 0;
  const sh: V = [Math.sin(t * 61) * shakeAmt, Math.sin(t * 53 + 1) * shakeAmt, 0];
  const pc = camera as THREE.PerspectiveCamera;
  // sanfter Dauer-Orbit um das Blickziel, damit die Kamera nie stillsteht
  const orb = 0.075 * Math.sin(t * 0.75) + 0.03 * Math.sin(t * 1.9 + 1);
  const ox = cam.p[0] - cam.l[0], oz = cam.p[2] - cam.l[2];
  const push = 1 - 0.035 * Math.sin(t * 0.55);
  cam.p[0] = cam.l[0] + (ox * Math.cos(orb) - oz * Math.sin(orb)) * push;
  cam.p[2] = cam.l[2] + (ox * Math.sin(orb) + oz * Math.cos(orb)) * push;
  pc.position.set(cam.p[0] + sh[0], cam.p[1] + sh[1], cam.p[2]);
  pc.lookAt(cam.l[0], cam.l[1], cam.l[2]);
  pc.fov = cam.f; pc.near = 0.1; pc.far = 1200;
  pc.updateProjectionMatrix();

  const lt = useMemo(() => new THREE.Object3D(), []);
  lt.position.set(...cam.l);
  lt.updateMatrixWorld();

  const tx = truckX(t);
  const dist = tx + 40;
  const flash = firing ? (Math.sin(t * 47) > 0.1 ? 0.8 + 0.4 * Math.abs(Math.sin(t * 91)) : 0) : 0;
  const smoke = t > T.jam ? ((t - T.jam) * 0.9) % 1 + 0.001 : 0;
  const gunYaw = firing || (t > T.jam && t < T.bilanz) ? GUN_YAW * ramp(t, T.jagd - 0.3, T.jagd + 0.2) : 0;
  const majorMood: Mood = t < T.truck + 2.6 ? "proud" : t < T.jagd ? "proud" : t < T.jam ? "angry" : t < T.bilanz ? "shock" : "sad";
  const majorOnTruck = t < T.bilanz || t > T.twist;
  const majorRy = t > T.twist ? Math.PI / 2 + 1.2 : lerp(Math.PI / 2, Math.PI / 2 + GUN_YAW, ramp(t, T.jagd - 0.3, T.jagd + 0.2));

  // Funken am "Panzer-Emu"
  const sparks: React.ReactNode[] = [];
  if (t > T.panzer + 0.3 && t < T.bilanz - 0.2) {
    const hp = hero(t)!;
    for (let i = 0; i < 3; i++) {
      const fi = Math.floor(t * 7) + i * 13;
      const r = rng(fi);
      const life = (t * 7) % 1;
      if (r() < 0.55) continue;
      sparks.push(
        <group key={i} position={[hp.x + (r() - 0.5) * 1.0, 0.9 + r() * 1.1, hp.z + 0.3 + r() * 0.3]} scale={0.25 + (1 - life) * 0.3} rotation={[0, 0, r() * 3]}>
          <mesh material={basic("#fff5a0")}><octahedronGeometry args={[0.3, 0]} /></mesh>
          <mesh material={basic("#ffb030")} scale={[2.2, 0.35, 0.35]}><octahedronGeometry args={[0.3, 0]} /></mesh>
        </group>,
      );
    }
  }
  // Staubwolken hinter rennenden Emus
  const dust: React.ReactNode[] = [];
  if (t > T.jagd && t < T.panzer + 0.5) {
    herd.forEach((h, i) => {
      const e = herdEmu(h, i, t);
      if (!e || e.gait !== "run") return;
      for (let j = 0; j < 2; j++) {
        const k = ((t * 3 + j * 0.5 + i * 0.13) % 1);
        dust.push(<P key={`${i}-${j}`} g={G.sphere(0.3, 10, 8)} c="#e6b48a" p={[e.x - Math.sin(e.ry!) * (0.6 + k), 0.2 + k * 0.4, e.z - Math.cos(e.ry!) * (0.6 + k)]} s={0.5 + k * 1.2} o={3} noShadow />);
      }
    });
  }

  const flagUp = t > T.twist;
  const hp = hero(t);
  return (
    <>
      <fog attach="fog" args={["#ffc79c", 40, 190]} />
      <hemisphereLight args={["#6fa8ff", "#6a5ae0", 1.65]} />
      <primitive object={lt} />
      <directionalLight
        color="#ffcc8a" intensity={2.95} position={[cam.l[0] - 7, cam.l[1] + 11, cam.l[2] + 9]} target={lt}
        castShadow shadow-mapSize={[2048, 2048]} shadow-bias={-0.0006} shadow-normalBias={0.02}
        shadow-camera-left={-14} shadow-camera-right={14} shadow-camera-top={14} shadow-camera-bottom={-14} shadow-camera-near={1} shadow-camera-far={60}
      />
      <directionalLight color="#ff9450" intensity={1.1} position={[cam.l[0] + 6, cam.l[1] + 5, cam.l[2] - 12]} target={lt} />
      <World t={t} />
      {hp ? <Emu {...hp} /> : null}
      {herd.map((h, i) => {
        const e = herdEmu(h, i, t);
        if (!e) return null;
        if (Math.hypot(e.x, e.z + 6) > 60) return null;
        return <Emu key={i} {...e} />;
      })}
      {/* LKW + Major */}
      <Truck x={tx} z={TZ} t={t} dist={dist} gunYaw={gunYaw} flash={flash} smoke={t > T.jam && t < T.bilanz ? smoke : 0}>
        {majorOnTruck ? (
          <Person
            x={-1.05} y={1.02} z={0} ry={majorRy} t={t} look={MAJOR} seed={5}
            e={{ mood: t > T.twist ? "sad" : majorMood, look: t > T.jam && t < T.bilanz ? [0.5, 0.3] : [0, 0], talk: t > T.truck + 2.2 && t < T.jagd ? 0 : 0 }}
            armL={t > T.jagd && t < T.jam ? [-1.2, 0.2] : t > T.jam && t < T.bilanz ? [-0.2, 2.4] : flagUp ? [-2.6, 0.2] : [0, 0.15]}
            armR={t > T.jagd && t < T.jam ? [-1.2, 0.2] : t > T.jam && t < T.bilanz ? [-0.2, 2.4] : [0.0, 0.15]}
            holdL={flagUp ? (
              <group rotation={[0, 0, 0]}>
                <P g={G.cyl(0.025, 0.025, 1.3, 8)} c="#8a5a2a" p={[0, -0.1, 0]} o={3} />
                <mesh position={[0, -0.55, 0.3]} rotation={[0, Math.PI / 2 + Math.sin(t * 6) * 0.25, 0]} material={basic("#ffffff")}><planeGeometry args={[0.6, 0.4]} /></mesh>
              </group>
            ) : undefined}
            headTilt={t > T.jam && t < T.bilanz ? 0.1 * Math.sin(t * 20) : 0}
          />
        ) : null}
      </Truck>
      {/* Bilanz: Major sitzt auf Munitionskisten */}
      {!majorOnTruck ? (
        <group>
          <P g={G.box(1.0, 0.45, 0.7, 0.04)} c="#6e4c28" p={[-2.6, 0.23, 7.3]} />
          <P g={G.box(0.95, 0.42, 0.65, 0.04)} c="#7a5530" p={[-2.6, 0.67, 7.3]} r={[0, 0.15, 0]} />
          <P g={G.box(0.9, 0.4, 0.6, 0.04)} c="#6e4c28" p={[-3.8, 0.2, 7.0]} r={[0, -0.4, 0]} />
          {Array.from({ length: 34 }).map((_, i) => {
            const r = rng(100 + i);
            return <P key={i} g={G.cyl(0.035, 0.035, 0.16, 8)} c="#e8b23a" p={[-2.2 + (r() - 0.5) * 1.6, 0.04 + r() * 0.06, 8.1 + (r() - 0.5) * 0.9]} r={[Math.PI / 2, r() * 3, r()]} o={2} noShadow />;
          })}
          <Person x={-2.6} y={0.38} z={7.35} ry={0.25} t={t} look={MAJOR} seed={5} sit e={{ mood: "sad", look: [0, -0.5] }} armL={[-0.6, 0.1]} armR={[-0.6, 0.1]} headTilt={0.12} lean={0.12} />
        </group>
      ) : null}
      {/* Bauer 1 */}
      {t < T.truck + 0.5 ? (
        <Person x={7} z={-1.15} ry={Math.PI + 0.25} t={t} look={FARMER} seed={9}
          e={{ mood: "angry", talk: talk(t, T.bauern, T.bauern + 1.3) }}
          armR={[-2.8 + Math.sin(t * 14) * 0.35, 0.3]} armL={[0, 0.3]} />
      ) : null}
      {t > T.praemie - 0.9 ? (
        <group>
          {[FARMER, FARMER2, FARMER3].map((lk, i) => {
            const walkK = clamp((t - T.praemie + 0.8) / 4.2);
            const endX = 2.5 - i * 1.15;
            const x = t > T.ende - 0.4 ? endX : lerp(-8 - i * 1.3, endX, walkK);
            const walking = walkK > 0 && walkK < 1 && t < T.ende - 0.4;
            return (
              <Person key={i} x={x} z={1.55 + (i % 2) * 0.9 - (i === 2 ? 0.3 : 0)} ry={Math.PI / 2 + (i === 0 && t > T.ende - 0.4 ? -0.15 : 0)} t={t} look={lk} seed={9 + i * 4}
                walk={walking ? 1 : 0} e={{ mood: i === 0 ? "smug" : "proud" }}
                armR={i === 0 ? [-2.7, 0.2] : [0, 0.15]} holdR={i === 0 ? <MoneyBag s={1} /> : i === 1 ? <MoneyBag s={0.7} /> : undefined} />
            );
          })}
        </group>
      ) : null}
      {sparks}
      {dust}
    </>
  );
};
