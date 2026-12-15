/* Das Gehirn-Maskottchen: 5 Stufen von Genie bis Matsch. Eigener Stil. */
import React, { useEffect, useRef, useState } from 'react';
import { Animated, Easing, Pressable } from 'react-native';
import Svg, { Circle, Ellipse, G, Path, Text as SvgText } from 'react-native-svg';
import { stage } from './store';

function lerpColor(a: string, b: string, t: number) {
  const h = (c: string) => [1, 3, 5].map((i) => parseInt(c.slice(i, i + 2), 16));
  const A = h(a), B = h(b);
  return '#' + A.map((v, i) => Math.round(v + (B[i] - v) * t).toString(16).padStart(2, '0')).join('');
}
/* Farbverlauf: gesund rosa → müde beige → matschig grün */
export function brainFill(l: number) {
  const stops: [number, string][] = [[0, '#7f9b4a'], [25, '#a8bd62'], [50, '#e9c29a'], [75, '#ff9cbf'], [100, '#ff7eb3']];
  for (let i = 1; i < stops.length; i++) {
    if (l <= stops[i][0]) {
      const [l0, c0] = stops[i - 1], [l1, c1] = stops[i];
      return lerpColor(c0, c1, (l - l0) / (l1 - l0));
    }
  }
  return stops[stops.length - 1][1];
}
export const HERO_BG: [string, string][] = [
  ['#4a5d2a', '#2e3a1a'], ['#8aa14a', '#56662c'], ['#f3c98b', '#d99a5b'], ['#ffb3d0', '#ff7aa8'], ['#ff8ac0', '#a35cff'],
];

export default function Brain({ level, size = 200, onPress }: { level: number; size?: number; onPress?: () => void }) {
  const st = stage(level);
  const fill = brainFill(level), dk = lerpColor(fill, '#000000', 0.28), ink = '#2b1d2e';
  const melt = st <= 1 ? (st === 0 ? 1 : 0.5) : 0;
  const [blink, setBlink] = useState(false);
  const bob = useRef(new Animated.Value(0)).current;
  const squish = useRef(new Animated.Value(1)).current;

  useEffect(() => {
    const loop = Animated.loop(Animated.sequence([
      Animated.timing(bob, { toValue: 1, duration: st <= 1 ? 2600 : 1600, easing: Easing.inOut(Easing.sin), useNativeDriver: true }),
      Animated.timing(bob, { toValue: 0, duration: st <= 1 ? 2600 : 1600, easing: Easing.inOut(Easing.sin), useNativeDriver: true }),
    ]));
    loop.start();
    let alive = true;
    const blinkLoop = () => {
      if (!alive) return;
      setTimeout(() => { if (!alive) return; setBlink(true); setTimeout(() => { setBlink(false); blinkLoop(); }, 130); }, 2500 + Math.random() * 3000);
    };
    blinkLoop();
    return () => { alive = false; loop.stop(); };
  }, [st, bob]);

  const press = () => {
    squish.setValue(0.86);
    Animated.spring(squish, { toValue: 1, friction: 3, tension: 160, useNativeDriver: true }).start();
    onPress?.();
  };

  const body = `M40 112 C18 104 18 70 42 62 C40 36 70 24 88 36 C98 20 126 22 134 38 C158 30 182 52 172 76 C192 90 186 122 162 128 C${160 - melt * 6} ${150 + melt * 18} 120 ${150 + melt * 14} 104 ${144 + melt * 10} C88 ${156 + melt * 16} 52 ${152 + melt * 14} ${48 - melt * 4} 130 C40 128 38 120 40 112 Z`;

  let eyes: React.ReactNode;
  if (blink && st > 0) {
    eyes = <G stroke={ink} strokeWidth={4} strokeLinecap="round"><Path d="M68 93 h20 M112 93 h20" /></G>;
  } else if (st === 0) {
    eyes = <G stroke={ink} strokeWidth={4} fill="none" strokeLinecap="round"><Path d="M70 92 q8 -10 14 0 q-6 8 -10 2" /><Path d="M116 92 q8 -10 14 0 q-6 8 -10 2" /></G>;
  } else if (st === 1) {
    eyes = (
      <G>
        <Ellipse cx={78} cy={94} rx={9} ry={6} fill={ink} /><Ellipse cx={122} cy={94} rx={9} ry={6} fill={ink} />
        <Path d="M66 86 h24 M110 86 h24" stroke={fill} strokeWidth={9} />
        <Path d="M66 87 h24 M110 87 h24" stroke={ink} strokeWidth={3} strokeLinecap="round" />
      </G>
    );
  } else if (st === 2) {
    eyes = (
      <G>
        <Circle cx={78} cy={94} r={9} fill="#fff" stroke={ink} strokeWidth={2} /><Circle cx={122} cy={94} r={9} fill="#fff" stroke={ink} strokeWidth={2} />
        <Circle cx={79} cy={97} r={5} fill={ink} /><Circle cx={121} cy={97} r={5} fill={ink} />
        <Path d="M68 88 q10 -4 20 0 M112 88 q10 -4 20 0" stroke={ink} strokeWidth={3} fill="none" strokeLinecap="round" />
      </G>
    );
  } else {
    eyes = (
      <G>
        <Circle cx={78} cy={92} r={11} fill="#fff" stroke={ink} strokeWidth={2} /><Circle cx={122} cy={92} r={11} fill="#fff" stroke={ink} strokeWidth={2} />
        <Circle cx={80} cy={93} r={6.5} fill={ink} /><Circle cx={124} cy={93} r={6.5} fill={ink} />
        <Circle cx={82.5} cy={90} r={2.2} fill="#fff" /><Circle cx={126.5} cy={90} r={2.2} fill="#fff" />
      </G>
    );
  }
  const mouths = [
    <G key="m0"><Path d="M84 122 q8 -8 16 0 q8 8 16 0" stroke={ink} strokeWidth={4} fill="none" strokeLinecap="round" /><Path d="M108 124 q2 14 0 22" stroke="#bfe3a0" strokeWidth={5} strokeLinecap="round" /></G>,
    <G key="m1"><Path d="M86 124 q14 -10 28 0" stroke={ink} strokeWidth={4} fill="none" strokeLinecap="round" /><Path d="M110 122 q2 10 0 16" stroke="#d6efc0" strokeWidth={4} strokeLinecap="round" /></G>,
    <Path key="m2" d="M88 120 h24" stroke={ink} strokeWidth={4} strokeLinecap="round" />,
    <Path key="m3" d="M86 116 q14 12 28 0" stroke={ink} strokeWidth={4} fill="none" strokeLinecap="round" />,
    <G key="m4"><Path d="M84 112 q16 22 32 0 z" fill={ink} /><Path d="M92 120 q8 6 16 0" fill="#ff5c8a" /></G>,
  ];

  const translateY = bob.interpolate({ inputRange: [0, 1], outputRange: [0, st <= 1 ? 3 : -5] });
  return (
    <Pressable onPress={press} hitSlop={10} accessibilityLabel="Gehirn antippen">
      <Animated.View style={{ transform: [{ translateY }, { scale: squish }] }}>
        <Svg width={size} height={size * 0.9} viewBox="0 0 200 180">
          <Path d={body} fill={fill} stroke={dk} strokeWidth={3} />
          <G fill="none" stroke={dk} strokeWidth={3} strokeLinecap="round" opacity={0.55}>
            <Path d="M100 34 C94 52 108 60 100 78" />
            <Path d="M58 64 C70 62 76 72 72 82" /><Path d="M142 60 C132 62 128 72 134 80" />
            <Path d="M44 100 C54 96 62 102 60 112" /><Path d="M160 98 C150 96 144 104 148 112" />
          </G>
          {melt ? (
            <G fill={fill} stroke={dk} strokeWidth={3}>
              <Path d={`M70 ${150 + melt * 12} q4 ${16 * melt} 8 0`} /><Path d={`M128 ${150 + melt * 10} q4 ${22 * melt} 8 0`} />
            </G>
          ) : null}
          {eyes}
          {mouths[st]}
          {st >= 3 ? <G><Circle cx={60} cy={110} r={8} fill="#ff4f8b" opacity={0.35} /><Circle cx={140} cy={110} r={8} fill="#ff4f8b" opacity={0.35} /></G> : null}
          {st === 4 ? (
            <G fill="#ffd60a">
              <Path d="M178 34 l4 10 10 4 -10 4 -4 10 -4 -10 -10 -4 10 -4z" /><Path d="M26 40 l3 7 7 3 -7 3 -3 7 -3 -7 -7 -3 7 -3z" />
            </G>
          ) : null}
          {st === 2 ? <Path d="M150 70 q6 10 0 14 q-6 -4 0 -14z" fill="#7cc4ff" /> : null}
          {st <= 1 ? (
            <G>
              <Circle cx={172} cy={56} r={3.5} fill={ink} /><Ellipse cx={170} cy={52} rx={3} ry={2} fill="#fff" opacity={0.8} />
              <Circle cx={30} cy={70} r={3} fill={ink} /><Ellipse cx={28} cy={66} rx={3} ry={2} fill="#fff" opacity={0.8} />
            </G>
          ) : null}
          {st === 0 ? (
            <G>
              <G fill="#6b8a3a" opacity={0.6}><Circle cx={64} cy={76} r={5} /><Circle cx={138} cy={118} r={6} /><Circle cx={116} cy={54} r={4} /></G>
              <SvgText x={150} y={40} fontSize={16} fontWeight="700" fill={ink} opacity={0.6}>z</SvgText>
            </G>
          ) : null}
        </Svg>
      </Animated.View>
    </Pressable>
  );
}
