import React, { useMemo } from "react";
import * as THREE from "three";
import { G, P, rng, toon, basic } from "./toon";

const sky = new THREE.ShaderMaterial({
  side: THREE.BackSide, depthWrite: false, fog: false,
  uniforms: { top: { value: new THREE.Color("#2f6fe0") }, mid: { value: new THREE.Color("#7fb8ff") }, hor: { value: new THREE.Color("#ffb070") }, sunDir: { value: new THREE.Vector3(0.35, 0.12, -1).normalize() } },
  vertexShader: `varying vec3 vP; void main(){ vP = normalize(position); gl_Position = projectionMatrix * modelViewMatrix * vec4(position,1.0);}`,
  fragmentShader: `uniform vec3 top, mid, hor, sunDir; varying vec3 vP;
    void main(){ float h = vP.y; vec3 c = mix(hor, mid, smoothstep(-0.02, 0.22, h)); c = mix(c, top, smoothstep(0.22, 0.75, h));
      float s = max(dot(normalize(vP), sunDir), 0.0); c += vec3(1.0,0.75,0.4) * pow(s, 18.0) * 0.55;
      gl_FragColor = vec4(c,1.0);
      #include <colorspace_fragment>
    }`,
});

const groundH = (x: number, z: number) => {
  const d = Math.hypot(x * 0.8, z + 6);
  const k = THREE.MathUtils.smoothstep(d, 30, 70);
  return k * (Math.sin(x * 0.07) * 4 + Math.cos(z * 0.09 + 1) * 3 + 3) + Math.sin(x * 0.4) * Math.cos(z * 0.35) * 0.06;
};

const Ground: React.FC = () => {
  const geo = useMemo(() => {
    const g = new THREE.PlaneGeometry(400, 400, 160, 160);
    g.rotateX(-Math.PI / 2);
    const p = g.attributes.position;
    const col = new Float32Array(p.count * 3);
    const a = new THREE.Color("#e0873a"), b = new THREE.Color("#c4602e"), c = new THREE.Color("#d9a04a");
    const tmp = new THREE.Color();
    for (let i = 0; i < p.count; i++) {
      const x = p.getX(i), z = p.getZ(i);
      p.setY(i, groundH(x, z));
      const n = Math.sin(x * 0.21 + Math.cos(z * 0.17) * 2) * 0.5 + 0.5;
      const m = Math.sin(z * 0.13 + x * 0.05) * 0.5 + 0.5;
      tmp.copy(a).lerp(b, n * 0.6).lerp(c, m * 0.35);
      col.set([tmp.r, tmp.g, tmp.b], i * 3);
    }
    g.setAttribute("color", new THREE.BufferAttribute(col, 3));
    g.computeVertexNormals();
    return g;
  }, []);
  const mat = useMemo(() => { const m = (toon("#ffffff") as THREE.MeshToonMaterial).clone(); m.vertexColors = true; return m; }, []);
  return <mesh geometry={geo} material={mat} receiveShadow />;
};

// Weizenfeld: instanzierte Halme, wiegen sich im Wind
export const FIELD = { x0: -11, x1: 11, z0: -15, z1: -3 };
const Wheat: React.FC<{ t: number }> = ({ t }) => {
  const { mesh, data } = useMemo(() => {
    const r = rng(7);
    const N = 2600;
    const g = new THREE.ConeGeometry(0.07, 0.95, 5);
    g.translate(0, 0.47, 0);
    const m = new THREE.InstancedMesh(g, toon("#f6c544"), N);
    m.castShadow = false; m.receiveShadow = true;
    const data: { x: number; z: number; s: number; ph: number; c: number }[] = [];
    for (let i = 0; i < N; i++) data.push({ x: FIELD.x0 + r() * (FIELD.x1 - FIELD.x0), z: FIELD.z0 + r() * (FIELD.z1 - FIELD.z0), s: 0.7 + r() * 0.5, ph: r() * 6, c: r() });
    const cA = new THREE.Color("#f6c544"), cB = new THREE.Color("#e89a2c"), cC = new THREE.Color("#ffd970");
    data.forEach((d, i) => m.setColorAt(i, cA.clone().lerp(d.c < 0.5 ? cB : cC, Math.abs(d.c - 0.5) * 1.6)));
    return { mesh: m, data };
  }, []);
  const o = new THREE.Object3D();
  data.forEach((d, i) => {
    o.position.set(d.x, 0, d.z);
    o.rotation.set(Math.sin(t * 1.8 + d.x * 0.4 + d.ph * 0.3) * 0.13, 0, Math.cos(t * 1.5 + d.z * 0.3) * 0.08);
    o.scale.set(1, d.s, 1);
    o.updateMatrix();
    mesh.setMatrixAt(i, o.matrix);
  });
  mesh.instanceMatrix.needsUpdate = true;
  return <primitive object={mesh} />;
};

const Tree: React.FC<{ x: number; z: number; s: number; seed: number }> = ({ x, z, s, seed }) => {
  const r = rng(seed);
  return (
    <group position={[x, groundH(x, z) - 0.1, z]} scale={s}>
      <P g={G.cyl(0.14, 0.22, 2.4, 10)} c="#efe3cf" p={[0, 1.2, 0]} r={[0, 0, (r() - 0.5) * 0.2]} />
      <P g={G.cyl(0.07, 0.1, 1.2, 8)} c="#efe3cf" p={[0.35, 2.3, 0]} r={[0, 0, -0.6]} />
      {[0, 1, 2, 3].map((i) => (
        <P key={i} g={G.sphere(0.9, 14, 10)} c={i % 2 ? "#4f9a3a" : "#68b340"} p={[(r() - 0.5) * 1.6, 2.8 + r() * 0.8, (r() - 0.5) * 1.2]} s={[1.2, 0.75, 1]} o={5} />
      ))}
    </group>
  );
};

const Mesa: React.FC<{ x: number; z: number; w: number; h: number }> = ({ x, z, w, h }) => (
  <group position={[x, groundH(x, z) - 0.5, z]}>
    <P g={G.cyl(w * 0.8, w, h, 9)} c="#c8553a" p={[0, h / 2, 0]} o={8} />
    <P g={G.cyl(w * 0.82, w * 0.82, h * 0.12, 9)} c="#a8402e" p={[0, h * 0.75, 0]} o={0} />
  </group>
);

const Cloud: React.FC<{ x: number; y: number; z: number; s: number }> = ({ x, y, z, s }) => (
  <group position={[x, y, z]} scale={s}>
    {[[0, 0, 0, 1.4], [1.5, -0.2, 0, 1.1], [-1.5, -0.3, 0, 1], [0.6, 0.6, 0, 1], [-0.7, 0.5, 0.2, 0.9]].map(([a, b, c, r], i) => (
      <P key={i} g={G.sphere(r, 14, 10)} c="#fff1e6" p={[a, b, c]} o={6} noShadow />
    ))}
  </group>
);

export const World: React.FC<{ t: number }> = ({ t }) => {
  const trees = useMemo(() => {
    const r = rng(3);
    const out: [number, number, number][] = [];
    for (let i = 0; i < 26; i++) {
      const a = r() * Math.PI * 2, d = 18 + r() * 40;
      const x = Math.cos(a) * d, z = Math.sin(a) * d - 6;
      if (z > -1 && z < 20 && Math.abs(x) < 30) continue;
      out.push([x, z, 0.8 + r() * 0.8]);
    }
    out.push([-14, -2, 1.2], [15, -9, 1.1]);
    return out;
  }, []);
  return (
    <group>
      <mesh material={sky} scale={480}><sphereGeometry args={[1, 32, 16]} /></mesh>
      <mesh position={[150, 52, -420]} material={basic("#fff6c9")}><circleGeometry args={[26, 40]} /></mesh>
      <Ground />
      {/* Feldweg */}
      <mesh rotation={[-Math.PI / 2, 0, 0]} position={[0, 0.03, 5]} material={toon("#b85f35")} receiveShadow><planeGeometry args={[220, 3.2]} /></mesh>
      {/* Feldboden */}
      <mesh rotation={[-Math.PI / 2, 0, 0]} position={[0, 0.02, (FIELD.z0 + FIELD.z1) / 2]} material={toon("#a8642c")} receiveShadow><planeGeometry args={[FIELD.x1 - FIELD.x0 + 1, FIELD.z1 - FIELD.z0 + 1]} /></mesh>
      <Wheat t={t} />
      {/* Zaun */}
      {Array.from({ length: 13 }).map((_, i) => {
        const x = -12 + i * 2;
        return <P key={i} g={G.cyl(0.07, 0.08, 1.1, 8)} c="#7a4a2a" p={[x, 0.55, -2.2]} r={[0, 0, Math.sin(i * 3.7) * 0.06]} o={4} />;
      })}
      {[0.45, 0.85].map((y) => <P key={y} g={G.box(24, 0.07, 0.05, 0.02)} c="#8a5a32" p={[0, y, -2.2]} o={3} />)}
      {trees.map(([x, z, s], i) => <Tree key={i} x={x} z={z} s={s} seed={i + 11} />)}
      <Mesa x={-60} z={-110} w={18} h={14} />
      <Mesa x={-25} z={-130} w={12} h={10} />
      <Mesa x={45} z={-120} w={22} h={16} />
      <Mesa x={90} z={-60} w={14} h={11} />
      <Mesa x={-95} z={-40} w={16} h={12} />
      <Cloud x={-30} y={38} z={-120} s={5} />
      <Cloud x={35} y={45} z={-140} s={6} />
      <Cloud x={70} y={30} z={-90} s={4} />
      <Cloud x={-80} y={28} z={-60} s={4} />
      {/* Steine */}
      {[[3, 7.5], [-6, 8.5], [13, 2.5], [-12, 4], [14, 6.5]].map(([x, z], i) => <P key={i} g={G.sphere(0.35, 10, 8)} c="#9a5a3a" p={[x, 0.1, z]} s={[1.3, 0.6, 1]} o={4} />)}
    </group>
  );
};
