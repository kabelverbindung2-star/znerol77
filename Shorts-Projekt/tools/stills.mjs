// Rendert Standbilder an gegebenen Sekunden: node tools/stills.mjs <ausgabeordner> 1.5 4.3 ...
import { bundle } from "@remotion/bundler";
import { renderStill, selectComposition } from "@remotion/renderer";
import path from "node:path";
import fs from "node:fs";
const [out, ...secs] = process.argv.slice(2);
fs.mkdirSync(out, { recursive: true });
const root = path.resolve(path.dirname(new URL(import.meta.url).pathname), "..");
const serveUrl = await bundle({ entryPoint: path.join(root, "src/index.ts"), publicDir: path.join(root, "public") });
const browserExecutable = "/opt/pw-browsers/chromium_headless_shell-1243/chrome-headless-shell-linux64/chrome-headless-shell";
const chromiumOptions = { gl: "swangle" };
const composition = await selectComposition({ serveUrl, id: process.env.COMP || "Stills", browserExecutable, chromiumOptions });
for (const s of secs) {
  const frame = Math.min(composition.durationInFrames - 1, Math.round(parseFloat(s) * 30));
  const t0 = Date.now();
  await renderStill({ serveUrl, composition, frame, output: path.join(out, `f${String(frame).padStart(4, "0")}.png`), browserExecutable, chromiumOptions });
  console.log("frame", frame, ((Date.now() - t0) / 1000).toFixed(1) + "s");
}
