import timing from "../skript/timing.json";
type Line = { id: string; szene: string; text: string; sub: string; start: number; dur: number };
export const LINES = timing.lines as Line[];
export const TOTAL = timing.total;
const L = Object.fromEntries(LINES.map((l) => [l.id, l])) as Record<string, Line>;
export const T = {
  vogel: L.s2.start, feld: L.s3.start, bauern: L.s4.start, truck: L.s5.start, jagd: L.s6.start, jam: L.s7.start,
  panzer: L.s8.start, bilanz: L.s9.start, twist: L.s10.start, unddann: L.s10.start + 1.0, praemie: L.s11.start, ende: L.s12.start, end: TOTAL,
};
export const FPS = 30;
