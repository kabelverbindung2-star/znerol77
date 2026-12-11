import React from "react";
import { AbsoluteFill, Audio, staticFile, useCurrentFrame, useVideoConfig } from "remotion";
import { ThreeCanvas } from "@remotion/three";
import { loadFont } from "@remotion/fonts";
import { Scene } from "./three/Scene";
import { Subtitles } from "./overlay/Subtitles";
import { Cards } from "./overlay/Cards";

loadFont({ family: "Luckiest", url: staticFile("fonts/luckiest-guy-latin-400-normal.woff2") });

export const Short: React.FC<{ audio?: boolean; overlay?: boolean; grey?: boolean }> = ({ audio = true, overlay = true, grey = false }) => {
  const frame = useCurrentFrame();
  const { fps, width, height } = useVideoConfig();
  return (
    <AbsoluteFill style={{ background: "#000" }}>
      <ThreeCanvas width={width} height={height} shadows flat camera={{ fov: 36, position: [0, 2, 5] }} gl={{ antialias: true }}>
        <Scene frame={frame} fps={fps} grey={grey} />
      </ThreeCanvas>
      {/* leichte Vignette */}
      <AbsoluteFill style={{ background: "radial-gradient(ellipse at 50% 45%, rgba(0,0,0,0) 55%, rgba(20,6,30,0.35) 100%)" }} />
      {overlay ? <><Cards /><Subtitles /></> : null}
      {audio ? <Audio src={staticFile("mix.wav")} /> : null}
    </AbsoluteFill>
  );
};
