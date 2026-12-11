import React from "react";
import * as THREE from "three";
import { mergeVertices } from "three/examples/jsm/utils/BufferGeometryUtils.js";
import { RoundedBoxGeometry } from "three/examples/jsm/geometries/RoundedBoxGeometry.js";

// 3-stufiger Toon-Verlauf (harte Licht/Schatten-Kanten)
const gradient = (() => {
  const d = new Uint8Array([70, 165, 255]);
  const t = new THREE.DataTexture(d, 3, 1, THREE.RedFormat);
  t.minFilter = t.magFilter = THREE.NearestFilter;
  t.needsUpdate = true;
  return t;
})();

const toonCache = new Map<string, THREE.Material>();
export const toon = (c: string) => {
  let m = toonCache.get(c);
  if (!m) {
    m = new THREE.MeshToonMaterial({ color: c, gradientMap: gradient });
    toonCache.set(c, m);
  }
  return m;
};
const basicCache = new Map<string, THREE.Material>();
export const basic = (c: string) => {
  let m = basicCache.get(c);
  if (!m) {
    m = new THREE.MeshBasicMaterial({ color: c, toneMapped: false });
    basicCache.set(c, m);
  }
  return m;
};

// Umrisslinie: Inverted Hull, Dicke in Bildschirm-Pixeln (mit Distanz-Abfall), Nebel-fähig
const outlineCache = new Map<number, THREE.ShaderMaterial>();
export const outlineMat = (px: number) => {
  let m = outlineCache.get(px);
  if (!m) {
    m = new THREE.ShaderMaterial({
      uniforms: THREE.UniformsUtils.merge([
        THREE.UniformsLib.fog,
        { uThick: { value: px }, uRes: { value: new THREE.Vector2(1080, 1920) }, uColor: { value: new THREE.Color("#120a10") } },
      ]),
      vertexShader: /* glsl */ `
        #include <fog_pars_vertex>
        uniform float uThick; uniform vec2 uRes;
        void main(){
          vec4 mvPosition = modelViewMatrix * vec4(position,1.0);
          vec4 clip = projectionMatrix * mvPosition;
          vec3 n = normalize(normalMatrix * normal);
          vec2 dir = (projectionMatrix * vec4(n,0.0)).xy;
          float l = length(dir); dir = l > 1e-5 ? dir / l : vec2(0.0);
          float px = uThick * clamp(7.0 / clip.w, 0.28, 1.3);
          clip.xy += dir * px * 2.0 / uRes * clip.w;
          gl_Position = clip;
          #include <fog_vertex>
        }`,
      fragmentShader: /* glsl */ `
        #include <fog_pars_fragment>
        uniform vec3 uColor;
        void main(){
          gl_FragColor = vec4(uColor,1.0);
          #include <colorspace_fragment>
          #include <fog_fragment>
        }`,
      side: THREE.BackSide,
      fog: true,
    });
    outlineCache.set(px, m);
  }
  return m;
};

export type GP = { g: THREE.BufferGeometry; og: THREE.BufferGeometry };
const geoCache = new Map<string, GP>();
const mk = (key: string, f: () => THREE.BufferGeometry): GP => {
  let r = geoCache.get(key);
  if (!r) {
    const g = f();
    let og = g.clone();
    og.deleteAttribute("normal");
    og.deleteAttribute("uv");
    og = mergeVertices(og, 1e-3);
    og.computeVertexNormals();
    r = { g, og };
    geoCache.set(key, r);
  }
  return r;
};
export const G = {
  sphere: (r: number, w = 24, h = 16) => mk(`s${r},${w}`, () => new THREE.SphereGeometry(r, w, h)),
  cap: (r: number, len: number) => mk(`c${r},${len}`, () => new THREE.CapsuleGeometry(r, len, 6, 14)),
  cyl: (rt: number, rb: number, h: number, seg = 22, open = false, ts = 0, tl = Math.PI * 2) =>
    mk(`y${rt},${rb},${h},${seg},${open},${ts},${tl}`, () => new THREE.CylinderGeometry(rt, rb, h, seg, 1, open, ts, tl)),
  cone: (r: number, h: number, seg = 18) => mk(`k${r},${h},${seg}`, () => new THREE.ConeGeometry(r, h, seg)),
  box: (w: number, h: number, d: number, r = 0.05) =>
    mk(`b${w},${h},${d},${r}`, () => new RoundedBoxGeometry(w, h, d, 3, Math.min(r, w / 2 - 1e-3, h / 2 - 1e-3, d / 2 - 1e-3))),
  torus: (R: number, tube: number, arc = Math.PI * 2) => mk(`t${R},${tube},${arc}`, () => new THREE.TorusGeometry(R, tube, 10, 28, arc)),
};

type V3 = [number, number, number];
export const P: React.FC<{
  g: GP; c: string; p?: V3; r?: V3; s?: V3 | number; o?: number; unlit?: boolean; noShadow?: boolean;
}> = ({ g, c, p, r, s, o = 5, unlit, noShadow }) => {
  const sc: V3 | undefined = typeof s === "number" ? [s, s, s] : s;
  return (
    <group position={p} rotation={r} scale={sc}>
      <mesh geometry={g.g} material={unlit ? basic(c) : toon(c)} castShadow={!noShadow} receiveShadow={!unlit} />
      {o > 0 ? <mesh geometry={g.og} material={outlineMat(o)} /> : null}
    </group>
  );
};

// Hilfsfunktionen
export const clamp = (x: number, a = 0, b = 1) => Math.min(b, Math.max(a, x));
export const smooth = (x: number) => { const t = clamp(x); return t * t * (3 - 2 * t); };
export const smoother = (x: number) => { const t = clamp(x); return t * t * t * (t * (t * 6 - 15) + 10); };
export const ramp = (t: number, a: number, b: number) => smooth((t - a) / (b - a));
export const lerp = (a: number, b: number, k: number) => a + (b - a) * k;
export const rng = (seed: number) => { let s = seed >>> 0; return () => { s = (s * 1664525 + 1013904223) >>> 0; return s / 4294967296; }; };
export const backOut = (x: number) => { const t = clamp(x); const c = 2.2; return 1 + (c + 1) * Math.pow(t - 1, 3) + c * Math.pow(t - 1, 2); };
