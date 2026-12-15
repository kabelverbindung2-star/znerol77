/* Gehirn: Zustand, Regeln und Speichern. Alles bleibt auf dem iPhone (AsyncStorage in Expo Go). */
import AsyncStorage from '@react-native-async-storage/async-storage';
import { useSyncExternalStore } from 'react';

export const RULES = { perMin: 1, daily: 50, pauschalMin: 10, maxUnclosed: 60 };
export const SHORTCUT_NAME = 'Gehirn Freigabe';
const KEY = 'gehirn.v1';

export type Day = { yt: number; opens: number; resist: number; end: number; apps?: Record<string, number>; focus?: number };
export type Settings = { goal: number; threshold: number; cooldown: number; hard: boolean };
export type AppEntry = { id: string; name: string };
export type State = {
  level: number;
  lastDay: string;
  days: Record<string, Day>;
  settings: Settings;
  pending: Partial<Settings> & { removeApps?: string[] };
  apps: AppEntry[];
  pass: Record<string, number>;
  genau: Record<string, boolean>;
  seen: { yt?: boolean; zu?: boolean };
  cards: { q: string; a: string }[];
  badges: Record<string, number>;
  fun: { taps?: number; msgs?: number };
  focusRun?: { start: number; end: number; min: number; day: string } | null;
  mToast?: string;
  onboarded?: boolean;
};

/* ---------- Hilfen ---------- */
export function dayStr(d = new Date()) {
  const p = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`;
}
export function daysBetween(a: string, b: string) {
  return Math.round((new Date(b + 'T12:00:00').getTime() - new Date(a + 'T12:00:00').getTime()) / 86400000);
}
export const clamp = (v: number, lo: number, hi: number) => Math.max(lo, Math.min(hi, v));
export const pick = <T,>(a: T[]): T => a[Math.floor(Math.random() * a.length)];
export const fmtNum = (v: number) => {
  const r = Math.round(v * 10) / 10;
  return (Number.isInteger(r) ? String(r) : r.toFixed(1)).replace('.', ',');
};
export const fmtPct = (v: number) => fmtNum(v) + ' %';
export function slug(n: string) {
  return n.toLowerCase().normalize('NFD').replace(/[̀-ͯ]/g, '').replace(/ß/g, 'ss').replace(/[^a-z0-9]+/g, '').slice(0, 24) || 'app';
}

function defaultState(): State {
  return {
    level: 100, lastDay: dayStr(), days: {}, pending: {},
    settings: { goal: 30, threshold: 20, cooldown: 15, hard: false },
    apps: [{ id: 'youtube', name: 'YouTube' }], pass: {}, genau: {}, seen: {}, cards: [], badges: {}, fun: {},
  };
}

/* ---------- Kleiner Speicher mit Abo (ohne Extra-Bibliothek) ---------- */
export let S: State = defaultState();
let version = 0;
const subs = new Set<() => void>();
let saveT: ReturnType<typeof setTimeout> | null = null;
export function emit() { version++; subs.forEach((f) => f()); }
export function save() {
  emit();
  if (saveT) clearTimeout(saveT);
  saveT = setTimeout(() => { AsyncStorage.setItem(KEY, JSON.stringify(S)).catch(() => {}); }, 150);
}
export function useStore() {
  useSyncExternalStore((cb) => { subs.add(cb); return () => subs.delete(cb); }, () => version);
  return S;
}
export async function loadState() {
  try {
    const raw = await AsyncStorage.getItem(KEY);
    const d = defaultState();
    if (raw) {
      const o = JSON.parse(raw);
      S = { ...d, ...o, settings: { ...d.settings, ...(o.settings || {}) } };
    }
  } catch { S = defaultState(); }
  rollover();
}

/* ---------- Toasts (kleine Hinweise unten) ---------- */
type ToastL = (msg: string, ms: number) => void;
let toastL: ToastL | null = null;
export function onToast(l: ToastL | null) { toastL = l; }
export function toast(msg: string, ms = 2600) { if (toastL) toastL(msg, ms); }

/* ---------- Regeln ---------- */
export function today(): Day {
  const k = dayStr();
  if (!S.days[k]) S.days[k] = { yt: 0, opens: 0, resist: 0, end: S.level };
  return S.days[k];
}
/* Neuer Tag: +50 % pro vergangenem Tag, gelockerte Einstellungen gelten ab jetzt */
export function rollover() {
  const t = dayStr();
  if (S.lastDay !== t) {
    const n = daysBetween(S.lastDay, t);
    if (n > 0) {
      const before = S.level;
      S.level = clamp(S.level + RULES.daily * n, 0, 100);
      if (S.level > before) setTimeout(() => toast(`Neuer Tag: +${fmtNum(S.level - before)} %`), 700);
      const rm = S.pending.removeApps || [];
      delete S.pending.removeApps;
      S.apps = S.apps.filter((a) => !rm.includes(a.id));
      Object.assign(S.settings, S.pending);
      S.pending = {};
    }
    S.lastDay = t;
  }
  today().end = S.level;
  save();
}
export function changeLevel(delta: number) {
  S.level = clamp(S.level + delta, 0, 100);
  today().end = S.level;
  save();
}
/* 1 Minute App (YouTube, Spiele …) = −1 % */
export function deductMinutes(min: number, app = 'youtube') {
  const d = today();
  d.yt += min;
  d.apps = d.apps || {};
  d.apps[app] = (d.apps[app] || 0) + min;
  changeLevel(-min * RULES.perMin);
}
export function appName(id: string) { const a = S.apps.find((x) => x.id === id); return a ? a.name : id; }

/* Wurde eine App beim letzten Mal nicht geschlossen gemeldet? Zeit bis jetzt zählen (max. 60 Min). */
export function settleOpenSessions() {
  for (const [id, ts] of Object.entries(S.pass)) {
    if (!S.genau[id]) continue;
    const min = clamp(Math.round((Date.now() - ts) / 60000), 0, RULES.maxUnclosed);
    delete S.pass[id];
    if (min > 0) deductMinutes(min, id);
  }
}
/* Kurzbefehl meldet: App wird geöffnet. Gibt den Blockier-Grund zurück (oder null). */
export function registerOpen(app: string) {
  if (!S.apps.some((a) => a.id === app)) S.apps.push({ id: app, name: app[0].toUpperCase() + app.slice(1) });
  settleOpenSessions();
  today().opens++;
  S.seen.yt = true;
  save();
}
export function cooldownSeconds() { return Math.round(S.settings.cooldown + (100 - S.level) * 0.45); }
export function isBlocked() { return S.settings.hard || S.level < S.settings.threshold || S.level <= 0; }
/* „Weiter“ gedrückt */
export function passApp(app: string) {
  S.pass[app] = Date.now();
  if (!S.genau[app]) deductMinutes(RULES.pauschalMin, app);
  save();
}
export function resist() { today().resist++; save(); }
/* Kurzbefehl meldet: App wurde geschlossen. Echte Minuten zählen. */
export function appClosed(app: string): string | null {
  S.seen.zu = true;
  const ts = S.pass[app];
  if (!ts) { save(); return null; }
  const min = clamp(Math.round((Date.now() - ts) / 60000), 0, 600);
  const wasPauschal = !S.genau[app];
  delete S.pass[app];
  S.genau[app] = true;
  deductMinutes(wasPauschal ? min - RULES.pauschalMin : min, app);
  return `${min} Min ${appName(app)} · Gehirn jetzt ${fmtPct(S.level)}`;
}

/* Strenger: sofort. Lockerer: erst ab morgen (gegen Schummeln). */
export function setSetting<K extends keyof Settings>(key: K, val: Settings[K], stricter: boolean) {
  if (stricter) { S.settings[key] = val; delete S.pending[key]; }
  else if (val !== S.settings[key]) { (S.pending as any)[key] = val; toast('Gilt ab morgen'); }
  else delete S.pending[key];
  save();
}
export function settingShown<K extends keyof Settings>(key: K): Settings[K] {
  return (key in S.pending ? (S.pending as any)[key] : S.settings[key]);
}

/* ---------- Stufen, Serien, Missionen, Abzeichen ---------- */
export function stage(l: number) { return l >= 80 ? 4 : l >= 60 ? 3 : l >= 40 ? 2 : l >= 20 ? 1 : 0; }
export const MOODS: [string, string][] = [
  ['Totaler Matsch', 'Dein Gehirn ist zu Brei geworden. Pause!'],
  ['Matschhirn', 'Es fängt an zu gammeln …'],
  ['Etwas weich', 'Müde und ein bisschen matschig.'],
  ['Hellwach', 'Läuft gut. Bleib dran.'],
  ['Genie-Modus', 'Frisch, schlau und gut gelaunt.'],
];
export const TALK = [
  ['Ich bin … Matsch …', 'Bitte … kein … YouTube …', 'Blubb.', 'Wo bin ich?', 'Zu … viele … Shorts …'],
  ['Mir ist so komisch …', 'Ich riech komisch, oder?', 'Fliegen mögen mich jetzt.', 'Ein Buch wär nice.'],
  ['Gähn …', 'Ich brauch frische Luft.', 'Bisschen müde heute.', 'Geht so.'],
  ['Hey du!', "Heute läuft's!", 'Was lernen wir heute?', 'Hihi, das kitzelt!'],
  ['Ich bin ein Genie!', 'E = mc²! Glaub ich.', 'Heute schaffen wir alles!', 'Ich fühl mich fantastisch!', 'Kitzel nicht!'],
];
export function streak() {
  let n = 0; const d = new Date();
  for (let i = 1; i < 400; i++) {
    d.setDate(d.getDate() - 1);
    const rec = S.days[dayStr(d)];
    if (!rec || rec.yt > S.settings.goal) break;
    n++;
  }
  return n;
}
export function bestStreak() {
  const keys = Object.keys(S.days).sort(); if (!keys.length) return 0;
  let best = 0, cur = 0; const d = new Date(keys[0] + 'T12:00:00'); const end = dayStr();
  while (dayStr(d) < end) { const r = S.days[dayStr(d)]; cur = r && r.yt <= S.settings.goal ? cur + 1 : 0; best = Math.max(best, cur); d.setDate(d.getDate() + 1); }
  return best;
}
export function totalResist() { return Object.values(S.days).reduce((a, r) => a + (r.resist || 0), 0); }
export function totalFocus() { return Object.values(S.days).reduce((a, r) => a + (r.focus || 0), 0); }

type Mission = { id: string; ic: string; t: () => string; v: (r: Day) => number; n: () => number; under?: boolean };
const underGoal = () => Math.max(5, Math.round(S.settings.goal / 2));
export const MISSIONS: Mission[] = [
  { id: 'resist1', ic: '💪', t: () => 'Drück heute einmal „Lieber nicht“, wenn die Wartezeit kommt.', v: (r) => r.resist || 0, n: () => 1 },
  { id: 'under', ic: '🧊', t: () => `Bleib heute unter ${underGoal()} Minuten in gezählten Apps.`, under: true, v: (r) => r.yt || 0, n: underGoal },
  { id: 'focus15', ic: '🎧', t: () => 'Mach heute 15 Minuten Fokus-Zeit.', v: (r) => r.focus || 0, n: () => 15 },
  { id: 'resist2', ic: '🦾', t: () => 'Widerstehe heute zweimal.', v: (r) => r.resist || 0, n: () => 2 },
  { id: 'focus25', ic: '🧠', t: () => 'Schaff heute eine Fokus-Zeit von 25 Minuten.', v: (r) => r.focus || 0, n: () => 25 },
  { id: 'under2', ic: '🌿', t: () => `Höchstens ${Math.max(5, Math.round(S.settings.goal / 3))} Minuten Apps heute. Schaffst du das?`, under: true, v: (r) => r.yt || 0, n: () => Math.max(5, Math.round(S.settings.goal / 3)) },
];
export function missionFor(day: string) { let h = 0; for (const c of day) h = (h * 31 + c.charCodeAt(0)) >>> 0; return MISSIONS[h % MISSIONS.length]; }
export function missionDone(day: string) {
  const r = S.days[day]; if (!r) return false; const m = missionFor(day);
  return m.under ? day < dayStr() && m.v(r) <= m.n() : m.v(r) >= m.n();
}
export function missionCount() { return Object.keys(S.days).filter(missionDone).length; }

export const BADGES: [string, string, string, string, () => boolean][] = [
  ['setup', '🛠️', 'Startklar', 'Wartezeit und Minuten-Messung funktionieren.', () => !!(S.seen.yt && S.seen.zu)],
  ['wait', '🧘', 'Erste Pause', 'Die Wartezeit zum ersten Mal gesehen.', () => !!S.seen.yt],
  ['resist', '💪', 'Stark', 'Einmal „Lieber nicht“ gedrückt.', () => totalResist() >= 1],
  ['resist10', '🦾', 'Eisern', '10-mal widerstanden.', () => totalResist() >= 10],
  ['s3', '🔥', '3er-Serie', '3 Tage hintereinander im Tagesziel.', () => bestStreak() >= 3],
  ['s7', '🏆', 'Wochen-Held', '7 Tage hintereinander im Tagesziel.', () => bestStreak() >= 7],
  ['zero', '🌱', 'App-frei', 'Ein ganzer Tag ohne gezählte Apps.', () => Object.entries(S.days).some(([k, r]) => k < dayStr() && r.yt === 0)],
  ['m1', '🎯', 'Auftrag erfüllt', 'Die erste Tagesmission geschafft.', () => missionCount() >= 1],
  ['m10', '🏅', 'Missions-Profi', '10 Tagesmissionen geschafft.', () => missionCount() >= 10],
  ['focus', '🎧', 'Konzentriert', 'Die erste Fokus-Zeit geschafft.', () => totalFocus() > 0],
  ['focus300', '🧘‍♂️', 'Fokus-Meister', 'Insgesamt 5 Stunden Fokus-Zeit.', () => totalFocus() >= 300],
  ['chat', '💬', 'Plaudertasche', '20 Nachrichten an Chatyashhehi geschrieben.', () => (S.fun.msgs || 0) >= 20],
];
export function checkBadges() {
  const fresh: string[] = [];
  for (const [id, , name, , test] of BADGES) {
    try { if (!S.badges[id] && test()) { S.badges[id] = Date.now(); fresh.push(name); } } catch { /* egal */ }
  }
  if (fresh.length) { save(); toast(`Abzeichen freigeschaltet: ${fresh.join(', ')}`, 3500); }
  return fresh;
}

/* ---------- Fokus-Zeit (läuft über Zeitstempel, auch wenn die App zu ist) ---------- */
export function focusStart(min: number) { S.focusRun = { start: Date.now(), end: Date.now() + min * 60000, min, day: dayStr() }; save(); }
export function focusCancel() { S.focusRun = null; save(); }
export function focusFinishIfDone(): boolean {
  const f = S.focusRun; if (!f || Date.now() < f.end) return false;
  const d = S.days[f.day] || today(); d.focus = (d.focus || 0) + f.min; S.focusRun = null; save(); checkBadges();
  return true;
}

/* ---------- Statistik ---------- */
export function lastDays(n: number) {
  const out: string[] = []; const d = new Date(); d.setDate(d.getDate() - (n - 1));
  for (let i = 0; i < n; i++) { out.push(dayStr(d)); d.setDate(d.getDate() + 1); }
  return out;
}
export function weekSums() {
  let sum = 0, prev = 0, has = false;
  const w = new Date();
  for (let i = 0; i < 7; i++) { const r = S.days[dayStr(w)]; sum += r ? r.yt : 0; w.setDate(w.getDate() - 1); }
  for (let i = 0; i < 7; i++) { const r = S.days[dayStr(w)]; if (r) { prev += r.yt; has = true; } w.setDate(w.getDate() - 1); }
  return { avg: Math.round(sum / 7), diff: Math.round(sum - prev), has };
}
