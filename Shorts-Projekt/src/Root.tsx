import React from "react";
import { Composition } from "remotion";
import { Short } from "./Short";
import { TOTAL, FPS } from "./timing";

export const Root: React.FC = () => (
  <>
    <Composition id="Short" component={Short} durationInFrames={Math.ceil(TOTAL * FPS)} fps={FPS} width={1080} height={1920} defaultProps={{ audio: true, overlay: true }} />
    <Composition id="Stills" component={Short} durationInFrames={Math.ceil(TOTAL * FPS)} fps={FPS} width={1080} height={1920} defaultProps={{ audio: false, overlay: true }} />
    <Composition id="Grautest" component={Short} durationInFrames={Math.ceil(TOTAL * FPS)} fps={FPS} width={1080} height={1920} defaultProps={{ audio: false, overlay: false, grey: true }} />
  </>
);
