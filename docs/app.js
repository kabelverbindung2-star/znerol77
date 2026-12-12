'use strict';
/* Gehirn – persönliche Web-App. Alle Daten bleiben lokal auf dem Gerät. */

const SHORTCUT_NAME = 'Gehirn Freigabe';
const KEY = 'gehirn.v1';
const $ = (id) => document.getElementById(id);
const STANDALONE = window.navigator.standalone === true || matchMedia('(display-mode: standalone)').matches;

/* ---------------- Hilfen ---------------- */
function dayStr(d = new Date()) {
  const p = (n) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`;
}
function daysBetween(a, b) {
  const da = new Date(a + 'T12:00:00'), db = new Date(b + 'T12:00:00');
  return Math.round((db - da) / 86400000);
}
const clamp = (v, lo, hi) => Math.max(lo, Math.min(hi, v));
const pick = (a) => a[Math.floor(Math.random() * a.length)];
const fmtNum = (v) => (Math.round(v * 10) / 10).toLocaleString('de-DE');
const fmtPct = (v) => fmtNum(v) + '\u00a0%';
let toastT;
function toast(msg, ms = 2600) {
  const t = $('toast'); t.textContent = msg; t.hidden = false;
  clearTimeout(toastT); toastT = setTimeout(() => (t.hidden = true), ms);
}
/* Fehlerprotokoll: hilft beim Finden von Problemen, bleibt nur auf dem iPhone */
const ERR_KEY = 'errlog.v1';
function logErr(msg, where) {
  try {
    const l = JSON.parse(localStorage.getItem(ERR_KEY) || '[]');
    l.push({ t: Date.now(), m: String(msg).slice(0, 300), w: String(where || '').slice(0, 120) });
    localStorage.setItem(ERR_KEY, JSON.stringify(l.slice(-25)));
  } catch { /* egal */ }
}
window.addEventListener('error', (e) => logErr(e.message, (e.filename || '').split('/').pop() + ':' + (e.lineno || '')));
window.addEventListener('unhandledrejection', (e) => logErr(e.reason && (e.reason.message || e.reason), 'Promise'));
function esc(s) { return String(s).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c])); }

/* ---------------- Zustand ---------------- */
const RULES = { perMin: 1, daily: 50, pauschalMin: 10, maxUnclosed: 60 };
function defaultState() {
  return {
    level: 100, lastDay: dayStr(), days: {}, passStart: null, pending: {},
    settings: { goal: 30, threshold: 20, cooldown: 15, hard: false, mode: 'pauschal' },
    cards: [],
  };
}
let S;
try { S = Object.assign(defaultState(), JSON.parse(localStorage.getItem(KEY) || 'null') || {}); }
catch { S = defaultState(); }
S.settings = Object.assign(defaultState().settings, S.settings);
S.pending = S.pending || {};
S.seen = S.seen || {};
S.apps = S.apps || [{ id: 'youtube', name: 'YouTube' }];
S.pass = S.pass || {}; S.genau = S.genau || {};
if (S.passStart) { S.pass.youtube = S.passStart; delete S.passStart; }
if (S.settings.mode === 'genau') S.genau.youtube = true;
function save() { try { localStorage.setItem(KEY, JSON.stringify(S)); } catch { /* Speicher nicht verfügbar */ } }
function today() {
  const k = dayStr();
  if (!S.days[k]) S.days[k] = { yt: 0, opens: 0, resist: 0, end: S.level };
  return S.days[k];
}

/* Neuer Tag: +50 % pro vergangenem Tag, gelockerte Einstellungen gelten ab jetzt */
function rollover() {
  const t = dayStr();
  if (S.lastDay !== t) {
    const n = daysBetween(S.lastDay, t);
    if (n > 0) {
      const before = S.level;
      S.level = clamp(S.level + RULES.daily * n, 0, 100);
      if (S.level > before) setTimeout(() => toast(`Neuer Tag: +${fmtNum(S.level - before)} %`), 600);
      const rm = S.pending.removeApps || []; delete S.pending.removeApps;
      S.apps = S.apps.filter((a) => !rm.includes(a.id));
      Object.assign(S.settings, S.pending); S.pending = {};
    }
    S.lastDay = t;
  }
  today().end = S.level;
  save();
}
function changeLevel(delta) {
  S.level = clamp(S.level + delta, 0, 100);
  today().end = S.level;
  save();
}
/* 1 Minute App (YouTube, Spiele …) = −1 % */
function deductMinutes(min, app = 'youtube') {
  const d = today(); d.yt += min; d.apps = d.apps || {}; d.apps[app] = (d.apps[app] || 0) + min;
  const pen = min * RULES.perMin;
  changeLevel(-pen);
  return pen;
}

/* ---------------- Gehirn-Maskottchen ---------------- */
function lerpColor(a, b, t) {
  const h = (c) => [1, 3, 5].map((i) => parseInt(c.slice(i, i + 2), 16));
  const A = h(a), B = h(b);
  return '#' + A.map((v, i) => Math.round(v + (B[i] - v) * t).toString(16).padStart(2, '0')).join('');
}
/* Farbverlauf: gesund rosa → müde beige → matschig grün */
function brainFill(l) {
  const stops = [[0, '#7f9b4a'], [25, '#a8bd62'], [50, '#e9c29a'], [75, '#ff9cbf'], [100, '#ff7eb3']];
  for (let i = 1; i < stops.length; i++) {
    if (l <= stops[i][0]) {
      const [l0, c0] = stops[i - 1], [l1, c1] = stops[i];
      return lerpColor(c0, c1, (l - l0) / (l1 - l0));
    }
  }
  return stops[stops.length - 1][1];
}
function stage(l) { return l >= 80 ? 4 : l >= 60 ? 3 : l >= 40 ? 2 : l >= 20 ? 1 : 0; }
function drawBrain(svg, l) {
  const st = stage(l);
  const fill = brainFill(l), dark = lerpColor(fill, '#000000', 0.28), ink = '#2b1d2e';
  const id = svg.id || 'b';
  // Körper: Hirnlappen (bei Matsch nach unten "geschmolzen")
  const melt = st <= 1 ? (st === 0 ? 1 : 0.5) : 0;
  const body = `
    <g fill="${fill}" stroke="${dark}" stroke-width="3">
      <path d="M40 112 C18 104 18 70 42 62 C40 36 70 24 88 36 C98 20 126 22 134 38 C158 30 182 52 172 76 C192 90 186 122 162 128
               C${160 - melt * 6} ${150 + melt * 18} ${120} ${150 + melt * 14} 104 ${144 + melt * 10}
               C${88} ${156 + melt * 16} ${52} ${152 + melt * 14} ${48 - melt * 4} 130 C40 128 38 120 40 112 Z"/>
    </g>
    <g fill="none" stroke="${dark}" stroke-width="3" stroke-linecap="round" opacity=".55">
      <path d="M100 34 C94 52 108 60 100 78"/>
      <path d="M58 64 C70 62 76 72 72 82"/><path d="M142 60 C132 62 128 72 134 80"/>
      <path d="M44 100 C54 96 62 102 60 112"/><path d="M160 98 C150 96 144 104 148 112"/>
    </g>
    ${melt ? `<g fill="${fill}" stroke="${dark}" stroke-width="3">
      <path d="M70 ${150 + melt * 12} q4 ${16 * melt} 8 0" /><path d="M128 ${150 + melt * 10} q4 ${22 * melt} 8 0"/>
    </g>` : ''}`;
  // Augen
  let eyes;
  if (st === 0) {
    eyes = `<g stroke="${ink}" stroke-width="4" fill="none" stroke-linecap="round">
      <path d="M70 92 q8 -10 14 0 q-6 8 -10 2"/><path d="M116 92 q8 -10 14 0 q-6 8 -10 2"/></g>`;
  } else if (st === 1) {
    eyes = `<g class="blink"><ellipse cx="78" cy="94" rx="9" ry="6" fill="${ink}"/><ellipse cx="122" cy="94" rx="9" ry="6" fill="${ink}"/></g>
      <path d="M66 86 h24 M110 86 h24" stroke="${fill}" stroke-width="9"/>
      <path d="M66 87 h24 M110 87 h24" stroke="${ink}" stroke-width="3" stroke-linecap="round"/>`;
  } else if (st === 2) {
    eyes = `<g class="blink"><circle cx="78" cy="94" r="9" fill="#fff" stroke="${ink}" stroke-width="2"/><circle cx="122" cy="94" r="9" fill="#fff" stroke="${ink}" stroke-width="2"/>
      <circle cx="79" cy="97" r="5" fill="${ink}"/><circle cx="121" cy="97" r="5" fill="${ink}"/></g>
      <path d="M68 88 q10 -4 20 0 M112 88 q10 -4 20 0" stroke="${ink}" stroke-width="3" fill="none" stroke-linecap="round"/>`;
  } else {
    eyes = `<g class="blink"><circle cx="78" cy="92" r="11" fill="#fff" stroke="${ink}" stroke-width="2"/><circle cx="122" cy="92" r="11" fill="#fff" stroke="${ink}" stroke-width="2"/>
      <circle cx="80" cy="93" r="6.5" fill="${ink}"/><circle cx="124" cy="93" r="6.5" fill="${ink}"/>
      <circle cx="82.5" cy="90" r="2.2" fill="#fff"/><circle cx="126.5" cy="90" r="2.2" fill="#fff"/></g>`;
  }
  // Mund
  const mouths = [
    `<path d="M84 122 q8 -8 16 0 q8 8 16 0" stroke="${ink}" stroke-width="4" fill="none" stroke-linecap="round"/>
     <path d="M108 124 q2 14 0 22" stroke="#bfe3a0" stroke-width="5" stroke-linecap="round" class="drool"/>`,
    `<path d="M86 124 q14 -10 28 0" stroke="${ink}" stroke-width="4" fill="none" stroke-linecap="round"/>
     <path d="M110 122 q2 10 0 16" stroke="#d6efc0" stroke-width="4" stroke-linecap="round" class="drool"/>`,
    `<path d="M88 120 h24" stroke="${ink}" stroke-width="4" stroke-linecap="round"/>`,
    `<path d="M86 116 q14 12 28 0" stroke="${ink}" stroke-width="4" fill="none" stroke-linecap="round"/>`,
    `<path d="M84 112 q16 22 32 0 z" fill="${ink}"/><path d="M92 120 q8 6 16 0" fill="#ff5c8a"/>`,
  ];
  // Extras je nach Zustand
  let extra = '';
  if (st >= 3) extra += `<circle cx="60" cy="110" r="8" fill="#ff4f8b" opacity=".35"/><circle cx="140" cy="110" r="8" fill="#ff4f8b" opacity=".35"/>`;
  if (st === 4) extra += `<g class="spark" fill="#ffd60a"><path d="M178 34 l4 10 10 4 -10 4 -4 10 -4 -10 -10 -4 10 -4z"/><path d="M26 40 l3 7 7 3 -7 3 -3 7 -3 -7 -7 -3 7 -3z"/></g>`;
  if (st === 2) extra += `<path d="M150 70 q6 10 0 14 q-6 -4 0 -14z" fill="#7cc4ff" class="sweat"/>`;
  if (st <= 1) extra += `<g class="fly"><circle cx="172" cy="56" r="3.5" fill="${ink}"/><ellipse cx="170" cy="52" rx="3" ry="2" fill="#fff" opacity=".8"/></g>
    <g class="fly f2"><circle cx="30" cy="70" r="3" fill="${ink}"/><ellipse cx="28" cy="66" rx="3" ry="2" fill="#fff" opacity=".8"/></g>`;
  if (st === 0) extra += `<g fill="#6b8a3a" opacity=".6"><circle cx="64" cy="76" r="5"/><circle cx="138" cy="118" r="6"/><circle cx="116" cy="54" r="4"/></g>
    <text x="150" y="40" font-size="16" font-weight="700" fill="${ink}" opacity=".6" class="zz">z</text>`;
  svg.innerHTML = `<g class="bodywrap st${st}">${body}${eyes}${mouths[st]}${extra}</g>`;
  svg.dataset.stage = st;
}
const MOODS = [
  ['Totaler Matsch', 'Dein Gehirn ist zu Brei geworden. Pause!'],
  ['Matschhirn', 'Es fängt an zu gammeln …'],
  ['Etwas weich', 'Müde und ein bisschen matschig.'],
  ['Hellwach', 'Läuft gut. Bleib dran.'],
  ['Genie-Modus', 'Frisch, schlau und gut gelaunt.'],
];
function moodText(l) { return MOODS[stage(l)][0]; }
function moodSub(l) { return MOODS[stage(l)][1]; }
function levelColor(l) { return l >= 60 ? 'var(--green)' : l >= 30 ? 'var(--orange)' : 'var(--red)'; }
function heroBg(l) {
  const st = stage(l);
  return ['linear-gradient(160deg,#4a5d2a,#2e3a1a)', 'linear-gradient(160deg,#8aa14a,#56662c)', 'linear-gradient(160deg,#f3c98b,#d99a5b)',
    'linear-gradient(160deg,#ffb3d0,#ff7aa8)', 'linear-gradient(160deg,#ff8ac0,#a35cff)'][st];
}
const CIRC = 2 * Math.PI * 52;
function setRing(el, frac, color) {
  el.style.strokeDasharray = CIRC;
  el.style.strokeDashoffset = CIRC * (1 - clamp(frac, 0, 1));
  if (color) el.style.stroke = color;
}

/* ---------------- Ansicht Gehirn ---------------- */
function streak() {
  let n = 0; const d = new Date();
  for (let i = 1; i < 400; i++) {
    d.setDate(d.getDate() - 1);
    const rec = S.days[dayStr(d)];
    if (!rec || rec.yt > S.settings.goal) break;
    n++;
  }
  return n;
}
function renderGehirn() {
  const l = S.level, d = today();
  $('today-date').textContent = new Date().toLocaleDateString('de-DE', { weekday: 'long', day: 'numeric', month: 'long' });
  drawBrain($('brain'), l);
  $('hero').style.background = heroBg(l);
  $('levelbar').style.width = l + '%';
  $('level').textContent = fmtPct(l);
  $('mood').textContent = moodText(l);
  $('mood-sub').textContent = moodSub(l);
  $('st-yt').textContent = `${Math.round(d.yt)} Min`;
  $('st-opens').textContent = d.opens;
  $('st-resist').textContent = d.resist;
  const g = S.settings.goal;
  $('goal-txt').textContent = `${Math.round(d.yt)} von ${g} Min`;
  $('goalbar').style.width = (g ? clamp(d.yt / g * 100, 0, 100) : 100) + '%';
  $('goalbar').style.background = d.yt > g ? 'var(--red)' : 'var(--green)';
  showDelta(l);
  renderBadges();
  renderMission();
  const s = streak();
  $('streak').textContent = s ? `${s} ${s === 1 ? 'Tag' : 'Tage'} in Folge im Ziel` : '';
  const notExact = S.apps.filter((a) => !S.genau[a.id]).map((a) => a.name);
  $('measure-note').textContent = !notExact.length
    ? 'Gemessen wird automatisch: vom Öffnen bis zum Schließen der App.'
    : `Noch keine genaue Messung für ${notExact.join(', ')}: dort zählt jedes Öffnen pauschal 10 Minuten.`;
  $('st-apps').innerHTML = S.apps.map((a) => `<div class="cell zoomable" data-app="${esc(a.id)}"><span>${esc(a.name)}</span><b>${Math.round((d.apps && d.apps[a.id]) || 0)} Min</b></div>`).join('');
  const cols = []; const dt = new Date(); dt.setDate(dt.getDate() - 13);
  const maxYt = Math.max(30, ...Object.values(S.days).map((x) => x.yt));
  const WD = ['So', 'Mo', 'Di', 'Mi', 'Do', 'Fr', 'Sa'];
  for (let i = 0; i < 14; i++) {
    const rec = S.days[dayStr(dt)];
    const yt = rec ? Math.round(rec.yt) : 0;
    cols.push(`<div class="col zoomable${i === 13 ? ' today' : ''}" data-day="${dayStr(dt)}">${yt ? `<div class="val">${yt}</div>` : ''}<div class="yt" style="height:${(yt / maxYt) * 70}%"></div>${rec ? `<div class="lv" style="bottom:${14 + rec.end * 0.78}%"></div>` : ''}<div class="d">${i === 13 ? 'Heute' : WD[dt.getDay()]}</div></div>`);
    dt.setDate(dt.getDate() + 1);
  }
  $('chart').innerHTML = cols.join('');
  // Statistik
  let sum = 0; const w = new Date();
  for (let i = 0; i < 7; i++) { const r = S.days[dayStr(w)]; sum += r ? r.yt : 0; w.setDate(w.getDate() - 1); }
  $('st-avg').textContent = `${Math.round(sum / 7)} Min`;
  { let prev = 0, has = false; const w2 = new Date(); w2.setDate(w2.getDate() - 7);
    for (let i = 0; i < 7; i++) { const r = S.days[dayStr(w2)]; if (r) { prev += r.yt; has = true; } w2.setDate(w2.getDate() - 1); }
    const diff = Math.round(sum - prev);
    $('st-week').textContent = !has ? 'noch keine Daten' : diff === 0 ? 'gleich' : diff < 0 ? `${-diff} Min weniger 👍` : `${diff} Min mehr`;
    $('st-week').style.color = !has || diff === 0 ? '' : diff < 0 ? 'var(--green)' : 'var(--red)'; }
  $('st-best').textContent = `${bestStreak()} ${bestStreak() === 1 ? 'Tag' : 'Tage'}`;
  $('st-resist-all').textContent = Object.values(S.days).reduce((a, r) => a + (r.resist || 0), 0);
  // Einrichtung
  const okYt = !!S.seen.yt, okZu = !!S.seen.zu;
  $('setup-card').hidden = okYt && okZu;
  $('measure-note').hidden = !(okYt && okZu) && !Object.keys(S.genau).length;
  $('setup-yt').innerHTML = `<i class="dot${okYt ? ' ok' : ''}"></i>Wartezeit vor Apps ${okYt ? 'funktioniert' : 'noch nicht eingerichtet'}`;
  $('setup-zu').innerHTML = `<i class="dot${okZu ? ' ok' : ''}"></i>Echte Minuten messen ${okZu ? 'funktioniert' : 'noch nicht eingerichtet'}`;
}

/* Tagesmission: jeden Tag eine kleine Aufgabe. Ändert keine Prozente, zählt nur für Abzeichen. */
const MISSIONS = [
  { id: 'resist1', ic: '💪', t: () => 'Drück heute einmal „Lieber nicht“, wenn die Wartezeit kommt.', v: (r) => r.resist || 0, n: () => 1 },
  { id: 'under', ic: '🧊', t: () => `Bleib heute unter ${underGoal()} Minuten in gezählten Apps.`, under: true, v: (r) => r.yt || 0, n: () => underGoal() },
  { id: 'focus15', ic: '🎧', t: () => 'Mach heute 15 Minuten Fokus-Zeit.', v: (r) => r.focus || 0, n: () => 15 },
  { id: 'resist2', ic: '🦾', t: () => 'Widerstehe heute zweimal.', v: (r) => r.resist || 0, n: () => 2 },
  { id: 'focus25', ic: '🧠', t: () => 'Schaff heute eine Fokus-Zeit von 25 Minuten.', v: (r) => r.focus || 0, n: () => 25 },
  { id: 'under2', ic: '🌿', t: () => `Höchstens ${Math.max(5, Math.round(S.settings.goal / 3))} Minuten Apps heute. Schaffst du das?`, under: true, v: (r) => r.yt || 0, n: () => Math.max(5, Math.round(S.settings.goal / 3)) },
];
function underGoal() { return Math.max(5, Math.round(S.settings.goal / 2)); }
function missionFor(day) { let h = 0; for (const c of day) h = (h * 31 + c.charCodeAt(0)) >>> 0; return MISSIONS[h % MISSIONS.length]; }
function missionDone(day) {
  const r = S.days[day]; if (!r) return false; const m = missionFor(day);
  return m.under ? (day < dayStr() && m.v(r) <= m.n()) : m.v(r) >= m.n();
}
function missionCount() { return Object.keys(S.days).filter(missionDone).length; }
function renderMission() {
  const day = dayStr(), m = missionFor(day), r = today(), v = m.v(r), n = m.n();
  $('mission-ic').textContent = m.ic; $('mission-t').textContent = m.t();
  const cnt = missionCount(); $('mission-n').textContent = cnt ? `${cnt} geschafft` : '';
  let pct, st, ok = false;
  if (m.under) {
    pct = clamp(100 - (v / n) * 100, 0, 100); ok = v <= n;
    st = ok ? `Läuft gut: ${Math.round(v)} von ${n} Min. Zählt um Mitternacht.` : `Leider drüber (${Math.round(v)} Min). Morgen gibt es eine neue Mission.`;
  } else {
    pct = clamp((v / n) * 100, 0, 100); ok = v >= n;
    st = ok ? 'Geschafft! 🎉' : `${Math.round(v)} von ${n}${m.id.startsWith('focus') ? ' Min' : ''}`;
  }
  $('mission-bar').style.width = pct + '%'; $('mission-bar').style.background = ok ? 'var(--green)' : (m.under ? 'var(--red)' : 'var(--blue)');
  $('mission-s').textContent = st; $('mission').classList.toggle('done', ok && !m.under);
  S.mToast = S.mToast || '';
  if (ok && !m.under && S.mToast !== day) { S.mToast = day; save(); setTimeout(() => toast(`Tagesmission geschafft! ${m.ic}`, 3200), 400); }
  const fs = Object.values(S.days).reduce((a, x) => a + (x.focus || 0), 0);
  $('focus-sum').textContent = fs ? `Insgesamt ${Math.round(fs)} Min` : '';
}
/* Fokus-Zeit: Handy weglegen. Zeit läuft über Zeitstempel, auch wenn die App zu ist. */
let focusTick = null;
function focusState() { return S.focusRun || null; }
function focusOpen() {
  $('focus').hidden = false; drawBrain($('focus-m'), Math.max(S.level, 60));
  focusRender();
  if (!focusTick) focusTick = setInterval(focusRender, 1000);
}
function focusClose() { $('focus').hidden = true; clearInterval(focusTick); focusTick = null; }
function focusRender() {
  const f = focusState();
  $('focus-pick').hidden = !!f; $('focus-go').hidden = !!f; $('focus-tip').hidden = false;
  $('focus-stop').textContent = f ? 'Abbrechen' : 'Schließen';
  if (!f) { const m = +($('focus-pick').querySelector('.on') || { dataset: { m: 25 } }).dataset.m; $('focus-time').textContent = `${m}:00`; $('focus-k').textContent = 'Fokus-Zeit'; return; }
  const left = f.end - Date.now();
  if (left <= 0) return focusFinish();
  const s = Math.ceil(left / 1000);
  $('focus-time').textContent = `${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`;
  $('focus-k').textContent = 'Fokus läuft …';
  $('focus-tip').textContent = 'Leg das Handy weg. Du kannst die App ruhig schließen, die Zeit läuft weiter.';
}
function focusFinish() {
  const f = focusState(); if (!f) return;
  const d = S.days[f.day] || today(); d.focus = (d.focus || 0) + f.min; delete S.focusRun; save();
  $('focus-k').textContent = 'Geschafft! 🎉'; $('focus-time').textContent = `+${f.min} Min`;
  $('focus-pick').hidden = true; $('focus-go').hidden = true; $('focus-stop').textContent = 'Fertig';
  $('focus-tip').textContent = 'Stark! Deine Fokus-Zeit ist gespeichert.';
  clearInterval(focusTick); focusTick = null;
  try { if (voiceCfg().auto) speak('Geschafft! Deine Fokus-Zeit ist vorbei.'); } catch { /* egal */ }
  checkBadges(); if (!$('view-gehirn').hidden) renderGehirn();
}
$('btn-focus').onclick = focusOpen;
$('focus-pick').onclick = (e) => { const b = e.target.closest('button'); if (!b) return; $('focus-pick').querySelectorAll('button').forEach((x) => x.classList.toggle('on', x === b)); focusRender(); };
$('focus-go').onclick = () => {
  const m = +($('focus-pick').querySelector('.on') || { dataset: { m: 25 } }).dataset.m;
  S.focusRun = { start: Date.now(), end: Date.now() + m * 60000, min: m, day: dayStr() }; save(); focusRender();
};
$('focus-stop').onclick = () => {
  if (focusState()) { delete S.focusRun; save(); toast('Fokus abgebrochen. Nächstes Mal klappt’s!'); }
  focusClose(); if (!$('view-gehirn').hidden) renderGehirn();
};
document.addEventListener('visibilitychange', () => { if (!document.hidden && focusState()) focusOpen(); });
setTimeout(() => { if (focusState()) focusOpen(); }, 300);
$('mission').onclick = (e) => openDetail(e.currentTarget, 'Tagesmission', `<p class="txt">${esc(missionFor(dayStr()).t())}</p><p class="foot">Jeden Tag gibt es eine neue Mission. Sie ändert nichts an deinen Prozenten, aber für geschaffte Missionen gibt es Abzeichen.</p><div class="group list"><div class="cell"><span>Geschafft insgesamt</span><b>${missionCount()}</b></div></div>`);

function bestStreak() {
  const keys = Object.keys(S.days).sort(); if (!keys.length) return 0;
  let best = 0, cur = 0; const d = new Date(keys[0] + 'T12:00:00'); const end = dayStr();
  while (dayStr(d) < end) { const r = S.days[dayStr(d)]; cur = r && r.yt <= S.settings.goal ? cur + 1 : 0; best = Math.max(best, cur); d.setDate(d.getDate() + 1); }
  return best;
}
let shownLevel = null;
function showDelta(l) {
  if (shownLevel !== null && Math.abs(l - shownLevel) >= 0.5) {
    const el = $('delta'); const diff = l - shownLevel;
    el.textContent = (diff > 0 ? '+' : '−') + fmtNum(Math.abs(diff)) + ' %';
    el.hidden = true; void el.offsetWidth; el.hidden = false;
    clearTimeout(showDelta.t); showDelta.t = setTimeout(() => (el.hidden = true), 2300);
  }
  shownLevel = l;
}

/* ---------------- Gehirn antippen ---------------- */
const TALK = [
  ['Ich bin … Matsch …', 'Bitte … kein … YouTube …', 'Blubb.', 'Wo bin ich?', 'Zu … viele … Shorts …'],
  ['Mir ist so komisch …', 'Ich riech komisch, oder?', 'Fliegen mögen mich jetzt.', 'Ein Buch wär nice.'],
  ['Gähn …', 'Ich brauch frische Luft.', 'Bisschen müde heute.', 'Geht so.'],
  ['Hey du!', 'Heute läuft\'s!', 'Was lernen wir heute?', 'Hihi, das kitzelt!'],
  ['Ich bin ein Genie!', 'E = mc²! Glaub ich.', 'Heute schaffen wir alles!', 'Ich fühl mich fantastisch!', 'Kitzel nicht!'],
];
let speechT;
$('brain').addEventListener('click', () => {
  const svg = $('brain'); svg.classList.remove('squish'); void svg.getBoundingClientRect(); svg.classList.add('squish');
  S.fun = S.fun || {}; S.fun.taps = (S.fun.taps || 0) + 1; save();
  const line = pick(TALK[stage(S.level)]);
  const sp = $('speech'); sp.textContent = line; sp.hidden = true; void sp.offsetWidth; sp.hidden = false;
  clearTimeout(speechT); speechT = setTimeout(() => (sp.hidden = true), 2400);
  checkBadges();
});

/* ---------------- Abzeichen ---------------- */
const BADGES = [
  ['setup', '🛠️', 'Startklar', 'Wartezeit und Minuten-Messung funktionieren.', () => S.seen.yt && S.seen.zu],
  ['wait', '🧘', 'Erste Pause', 'Die Wartezeit zum ersten Mal gesehen.', () => !!S.seen.yt],
  ['resist', '💪', 'Stark', 'Einmal „Lieber nicht“ gedrückt.', () => totalResist() >= 1],
  ['resist10', '🦾', 'Eisern', '10-mal widerstanden.', () => totalResist() >= 10],
  ['s3', '🔥', '3er-Serie', '3 Tage hintereinander im Tagesziel.', () => bestStreak() >= 3],
  ['s7', '🏆', 'Wochen-Held', '7 Tage hintereinander im Tagesziel.', () => bestStreak() >= 7],
  ['zero', '🌱', 'App-frei', 'Ein ganzer Tag ohne gezählte Apps.', () => Object.entries(S.days).some(([k, r]) => k < dayStr() && r.yt === 0 && r.opens >= 0)],
  ['m1', '🎯', 'Auftrag erfüllt', 'Die erste Tagesmission geschafft.', () => missionCount() >= 1],
  ['m10', '🏅', 'Missions-Profi', '10 Tagesmissionen geschafft.', () => missionCount() >= 10],
  ['focus', '🎧', 'Konzentriert', 'Die erste Fokus-Zeit geschafft.', () => Object.values(S.days).some((x) => x.focus)],
  ['focus300', '🧘‍♂️', 'Fokus-Meister', 'Insgesamt 5 Stunden Fokus-Zeit.', () => Object.values(S.days).reduce((a, x) => a + (x.focus || 0), 0) >= 300],
  ['chat', '💬', 'Plaudertasche', '20 Nachrichten an Chatyashhehi geschrieben.', () => (S.fun && S.fun.msgs) >= 20],
];
function totalResist() { return Object.values(S.days).reduce((a, r) => a + (r.resist || 0), 0); }
function checkBadges() {
  S.badges = S.badges || {}; const fresh = [];
  for (const [id, , name, , test] of BADGES) { try { if (!S.badges[id] && test()) { S.badges[id] = Date.now(); fresh.push(name); } } catch { /* egal */ } }
  if (fresh.length) { save(); toast(`Abzeichen freigeschaltet: ${fresh.join(', ')}`, 3500); }
  return fresh;
}
function renderBadges() {
  const fresh = checkBadges();
  const n = Object.keys(S.badges || {}).length;
  $('badge-count').textContent = `${n} von ${BADGES.length}`;
  $('badges').innerHTML = BADGES.map(([id, ico, name]) => {
    const on = S.badges[id];
    return `<div class="badge zoomable ${on ? 'on' : 'off'}${fresh.includes(name) ? ' new' : ''}" data-b="${id}"><i>${ico}</i>${esc(name)}</div>`;
  }).join('');
}


/* ---------------- Detail-Karten (antippen → groß) ---------------- */
let detailFrom = null;
function openDetail(fromEl, title, html) {
  const bg = $('detail'), card = $('detail-card'); $('detail-body').onclick = null;
  $('detail-title').textContent = title; $('detail-body').innerHTML = html; $('detail-body').scrollTop = 0;
  const r = fromEl ? fromEl.getBoundingClientRect() : { top: innerHeight / 2, left: innerWidth / 2, width: 0, height: 0 };
  detailFrom = r;
  Object.assign(card.style, { transition: 'none', top: r.top + 'px', left: r.left + 'px', width: r.width + 'px', height: r.height + 'px' });
  bg.hidden = false; bg.classList.remove('open');
  void card.offsetWidth;
  const top = Math.max(20, parseInt(getComputedStyle(document.documentElement).getPropertyValue('--safe-t')) || 0) + 30;
  const w = Math.min(innerWidth - 20, 560);
  card.style.transition = '';
  requestAnimationFrame(() => {
    bg.classList.add('open');
    Object.assign(card.style, { top: top + 'px', left: (innerWidth - w) / 2 + 'px', width: w + 'px', height: innerHeight - top - 10 + 'px' });
  });
}
function closeDetail() {
  const bg = $('detail'), card = $('detail-card'), r = detailFrom;
  bg.classList.remove('open');
  if (r) Object.assign(card.style, { top: r.top + 'px', left: r.left + 'px', width: r.width + 'px', height: r.height + 'px' });
  setTimeout(() => (bg.hidden = true), 380);
}
$('detail-close').onclick = closeDetail;
$('detail').addEventListener('click', (e) => { if (e.target === $('detail')) closeDetail(); });

function lastDays(n) { const out = []; const d = new Date(); d.setDate(d.getDate() - (n - 1)); for (let i = 0; i < n; i++) { out.push(dayStr(d)); d.setDate(d.getDate() + 1); } return out; }
function fmtDay(k, long) { return new Date(k + 'T12:00:00').toLocaleDateString('de-DE', long ? { weekday: 'long', day: 'numeric', month: 'long' } : { weekday: 'short', day: 'numeric' }); }
function barsHtml(keys, val) {
  const vals = keys.map(val); const max = Math.max(10, ...vals);
  return `<div class="d-bars">${keys.map((k, i) => `<div>${vals[i] ? Math.round(vals[i]) : ''}<i style="height:${vals[i] / max * 80}%;animation-delay:${i * 0.03}s"></i>${new Date(k + 'T12:00:00').toLocaleDateString('de-DE', { weekday: 'narrow' })}</div>`).join('')}</div>`;
}
const cellsHtml = (rows) => `<div class="group list">${rows.map(([a, b]) => `<div class="cell"><span>${esc(a)}</span><b>${esc(b)}</b></div>`).join('')}</div>`;

function detailBrain(el) {
  const l = S.level, st = stage(l);
  const next = clamp(l + RULES.daily, 0, 100);
  const html = `<div class="d-hero" style="background:${heroBg(l)}"><svg id="d-m" class="mascot" viewBox="0 0 200 180"></svg><div class="d-big">${fmtPct(l)}</div><div>${esc(moodText(l))} · ${esc(moodSub(l))}</div></div>
    <h2 class="sec-h">Alle Stufen</h2><div class="d-stages">${[95, 70, 50, 30, 8].map((v, i) => `<div class="d-stage${stage(v) === st ? ' on' : ''}"><svg class="mascot" viewBox="0 0 200 180" data-l="${v}"></svg>${esc(MOODS[stage(v)][0])}</div>`).join('')}</div>
    ${cellsHtml([['Morgen früh', fmtPct(next)], ['Bis zur Sperre', l > S.settings.threshold ? `noch ${Math.floor(l - S.settings.threshold)} Minuten` : 'gesperrt'], ['Bis Matsch (unter 40 %)', l >= 40 ? `noch ${Math.floor(l - 39)} Minuten` : 'schon matschig']])}
    <p class="foot">1 Minute in einer gezählten App = −1 %. Jeder neue Tag +50 %, höchstens 100 %.</p>`;
  openDetail(el, 'Dein Gehirn', html);
  drawBrain($('d-m'), l);
  document.querySelectorAll('#detail-body .d-stage svg').forEach((s) => drawBrain(s, +s.dataset.l));
}
function detailDay(el, k) {
  const r = S.days[k] || { yt: 0, opens: 0, resist: 0, end: null };
  const appRows = S.apps.map((a) => [a.name, `${Math.round((r.apps && r.apps[a.id]) || 0)} Min`]);
  const html = `<div class="d-center"><div class="d-big">${Math.round(r.yt)} Min</div><div class="d-sub">${esc(fmtDay(k, true))}</div></div>
    ${r.end !== null && r.end !== undefined ? `<div class="d-hero" style="background:${heroBg(r.end)};margin-top:8px"><svg id="d-m" class="mascot" viewBox="0 0 200 180" style="max-width:140px"></svg><div>Gehirn am Abend: <b>${fmtPct(r.end)}</b></div></div>` : ''}
    <h2 class="sec-h">Apps</h2>${cellsHtml(appRows)}
    ${cellsHtml([['Geöffnet', String(r.opens || 0)], ['Widerstanden', String(r.resist || 0)], ['Tagesziel', r.yt <= S.settings.goal ? 'geschafft ✓' : `${Math.round(r.yt - S.settings.goal)} Min drüber`]])}`;
  openDetail(el, k === dayStr() ? 'Heute' : fmtDay(k), html);
  if ($('d-m')) drawBrain($('d-m'), r.end);
}
function detailApp(el, id) {
  const keys = lastDays(14);
  const vals = keys.map((k) => (S.days[k] && S.days[k].apps && S.days[k].apps[id]) || 0);
  const sum7 = vals.slice(-7).reduce((a, b) => a + b, 0);
  const html = `<div class="d-center"><div class="d-big">${Math.round(vals[13])} Min</div><div class="d-sub">heute in ${esc(appName(id))}</div></div>
    <h2 class="sec-h">Letzte 14 Tage</h2><div class="group pad">${barsHtml(keys, (k) => (S.days[k] && S.days[k].apps && S.days[k].apps[id]) || 0)}</div>
    ${cellsHtml([['Diese Woche', `${Math.round(sum7)} Min`], ['Ø pro Tag', `${Math.round(sum7 / 7)} Min`], ['Gehirn-Kosten diese Woche', `−${Math.round(sum7)}\u00a0%`], ['Messung', S.genau[id] ? 'genau (Öffnen bis Schließen)' : 'pauschal 10 Min pro Öffnen']])}`;
  openDetail(el, appName(id), html);
}
function detailStats(el) {
  const keys = lastDays(30);
  const tot = keys.reduce((a, k) => a + ((S.days[k] && S.days[k].yt) || 0), 0);
  const html = `<div class="d-center"><div class="d-big">${Math.round(tot / 60 * 10) / 10} Std</div><div class="d-sub">in den letzten 30 Tagen</div></div>
    <div class="group pad">${barsHtml(keys.slice(-14), (k) => (S.days[k] && S.days[k].yt) || 0)}</div>
    ${cellsHtml([['Ø pro Tag (30 Tage)', `${Math.round(tot / 30)} Min`], ['Beste Serie im Ziel', `${bestStreak()} Tage`], ['Aktuelle Serie', `${streak()} Tage`], ['Insgesamt widerstanden', String(totalResist())], ['Abzeichen', `${Object.keys(S.badges || {}).length} von ${BADGES.length}`]])}`;
  openDetail(el, 'Statistik', html);
}
function detailBadge(el, id) {
  const d = BADGES.find((x) => x[0] === id); const when = S.badges && S.badges[id];
  const html = `<div class="d-badge" style="${when ? '' : 'filter:grayscale(1);opacity:.35'}">${d[1]}</div><div class="d-center"><div class="d-big" style="font-size:32px">${esc(d[2])}</div><div class="d-sub">${esc(d[3])}</div>
    <p>${when ? `Freigeschaltet am ${esc(new Date(when).toLocaleDateString('de-DE', { day: 'numeric', month: 'long', year: 'numeric' }))} 🎉` : 'Noch nicht freigeschaltet.'}</p></div>`;
  openDetail(el, 'Abzeichen', html);
}
// Antippen verteilen
document.addEventListener('click', (e) => {
  if (!$('detail').hidden) return;
  const t = e.target;
  if (t.closest('#brain')) return; // Gehirn selbst redet
  const hero = t.closest('#hero'); if (hero) return detailBrain(hero);
  const col = t.closest('#chart .col'); if (col) return detailDay(col, col.dataset.day);
  const app = t.closest('#st-apps .cell'); if (app) return detailApp(app, app.dataset.app);
  const tc = t.closest('#today-list .cell'); if (tc) return detailDay(tc, dayStr());
  const sc = t.closest('.stats .cell'); if (sc) return detailStats(sc);
  const bd = t.closest('#badges .badge'); if (bd) return detailBadge(bd, bd.dataset.b);
  const rl = t.closest('#rules-list .cell'); if (rl) return detailBrain(rl);
});

/* ---------------- Begrüßung ---------------- */
function openOnboarding() {
  drawBrain($('ob-m1'), 100); drawBrain($('ob-m2'), 35); drawBrain($('ob-m3'), 75);
  const sl = $('ob-slides'), dots = [...$('ob-dots').children];
  let idx = 0;
  const set = (i) => { idx = i; dots.forEach((d, j) => d.classList.toggle('on', j === i)); $('ob-next').textContent = i === 2 ? 'Zur Anleitung' : 'Weiter'; };
  sl.onscroll = () => set(Math.round(sl.scrollLeft / sl.clientWidth));
  const done = (toGuide) => { S.onboarded = true; save(); $('onboard').hidden = true; if (toGuide) location.href = 'anleitung.html'; };
  $('ob-next').onclick = () => { if (idx < 2) sl.scrollTo({ left: (idx + 1) * sl.clientWidth, behavior: 'smooth' }), set(idx + 1); else done(true); };
  $('ob-skip').onclick = () => done(false);
  set(0); $('onboard').hidden = false;
}

/* ---------------- Dialog ---------------- */
function ask({ title, text = '', placeholder = '', type = 'text', value = '', second = null }) {
  return new Promise((resolve) => {
    $('dlg-title').textContent = title; $('dlg-text').textContent = text;
    const i = $('dlg-input'), i2 = $('dlg-input2');
    i.type = type; i.placeholder = placeholder; i.value = value;
    i.inputMode = type === 'number' || type === 'password' ? 'numeric' : 'text';
    i2.hidden = !second;
    if (second) { i2.type = type; i2.placeholder = second; i2.value = ''; i2.inputMode = i.inputMode; }
    $('dialog').hidden = false; setTimeout(() => i.focus(), 50);
    const done = (v) => { $('dialog').hidden = true; $('dlg-ok').onclick = $('dlg-cancel').onclick = null; resolve(v); };
    $('dlg-ok').onclick = () => done(second ? [i.value, i2.value] : i.value);
    $('dlg-cancel').onclick = () => done(null);
  });
}

/* ---------------- Wartezeit ---------------- */
const FACTS = [
  ['Wie viele Nervenzellen hat ein Gehirn ungefähr?', 'Etwa 86 Milliarden.'],
  ['Wie viel Energie des Körpers verbraucht das Gehirn?', 'Rund 20 %, obwohl es nur ca. 2 % des Körpergewichts ausmacht.'],
  ['Was hilft dem Gedächtnis beim Lernen am meisten?', 'Schlaf. Im Schlaf wird Gelerntes gefestigt.'],
  ['Hauptstadt von Australien?', 'Canberra, nicht Sydney.'],
  ['Wie viele Knochen hat ein erwachsener Mensch?', '206.'],
  ['Was ist schneller, Licht oder Schall?', 'Licht, etwa 900.000-mal schneller.'],
  ['Größter Planet unseres Sonnensystems?', 'Jupiter.'],
  ['Warum fällt Aufhören bei kurzen Videos so schwer?', 'Jedes neue Video kann einen kleinen Belohnungs-Kick auslösen. Das Gehirn will den nächsten.'],
  ['Wie lange braucht eine neue Gewohnheit ungefähr?', 'Im Schnitt etwa zwei Monate, je nach Person sehr unterschiedlich.'],
];
let cdTimer = null;
function cooldownSeconds() { return Math.round(S.settings.cooldown + (100 - S.level) * 0.45); }
function showCard() {
  const pool = S.cards.length ? S.cards.map((c) => [c.q, c.a]) : FACTS;
  const [q, a] = pool[Math.floor(Math.random() * pool.length)];
  $('cd-card').innerHTML = `<div class="q">${esc(q)}</div><div class="a" hidden>${esc(a)}</div><button class="btn tinted">Antwort zeigen</button>`;
  const btn = $('cd-card').querySelector('button');
  btn.onclick = () => { btn.hidden = true; $('cd-card').querySelector('.a').hidden = false; };
}
let breathT = null;
function startBreath() {
  clearInterval(breathT); let inhale = true; $('cd-breath').textContent = 'Einatmen …';
  breathT = setInterval(() => { inhale = !inhale; $('cd-breath').textContent = inhale ? 'Einatmen …' : 'Ausatmen …'; }, 4000);
}
function startCount(sec, onDone) {
  clearInterval(cdTimer); $('cd-unit').hidden = false;
  let left = sec; $('cd-count').textContent = left; setRing($('cd-ring'), 1, 'var(--blue)');
  cdTimer = setInterval(() => {
    left--; $('cd-count').textContent = Math.max(0, left);
    setRing($('cd-ring'), left / sec);
    if (left <= 0) { clearInterval(cdTimer); $('cd-breath').textContent = 'Fertig. Du entscheidest.'; clearInterval(breathT); onDone(); }
  }, 1000);
}
/* Apps, die gezählt werden (eigene Liste) */
function appName(id) { const a = S.apps.find((x) => x.id === id); return a ? a.name : id; }
function slug(n) { return n.toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, '').replace(/ß/g, 'ss').replace(/[^a-z0-9]+/g, '').slice(0, 24) || 'app'; }
let cdApp = 'youtube';
/* Wurde eine App beim letzten Mal nicht ordentlich geschlossen gemeldet? Dann Zeit bis jetzt zählen (max. 60 Min). */
function settleOpenSessions() {
  for (const [id, ts] of Object.entries(S.pass)) {
    if (!S.genau[id]) continue;
    const min = clamp(Math.round((Date.now() - ts) / 60000), 0, RULES.maxUnclosed);
    delete S.pass[id];
    if (min > 0) deductMinutes(min, id);
  }
}
function openCooldown(app = 'youtube') {
  cdApp = app;
  settleOpenSessions();
  const d = today(); d.opens++; save();
  const name = appName(app);
  const l = S.level, blocked = S.settings.hard || l < S.settings.threshold || l <= 0;
  drawBrain($('cd-brain'), l);
  $('cooldown').hidden = false; startBreath();
  $('cd-go').textContent = `Weiter zu ${name}`;
  $('cd-go').disabled = true; $('cd-go').hidden = blocked;
  $('cd-emerg').hidden = true;
  $('cd-no').textContent = blocked ? 'Okay' : 'Lieber nicht';
  showCard();
  if (blocked) {
    clearInterval(cdTimer);
    $('cd-title').textContent = S.settings.hard ? `${name} ist gesperrt` : 'Dein Gehirn braucht Pause';
    $('cd-sub').textContent = S.settings.hard
      ? 'Du hast die Komplett-Sperre eingeschaltet.'
      : `Gehirn bei ${fmtPct(l)}, unter deiner Grenze von ${S.settings.threshold} %. Morgen gibt es +50\u00a0%.`;
    $('cd-count').textContent = 'Stopp'; $('cd-unit').hidden = true; clearInterval(breathT); $('cd-breath').textContent = ''; setRing($('cd-ring'), 0);
    if (!S.settings.hard && l > 0) $('cd-emerg').hidden = false;
    return;
  }
  $('cd-title').textContent = 'Kurz durchatmen';
  $('cd-sub').textContent = `Gehirn bei ${fmtPct(l)}. Jede Minute ${name} kostet 1\u00a0%.` + (!S.genau[app] ? ' Ohne Schließen-Automation zählt das Öffnen 10 Minuten.' : '');
  startCount(cooldownSeconds(), () => { $('cd-go').disabled = false; });
}
function closeCooldown() { clearInterval(cdTimer); clearInterval(breathT); $('cooldown').hidden = true; renderGehirn(); }
$('cd-go').onclick = () => {
  S.pass[cdApp] = Date.now();
  if (!S.genau[cdApp]) deductMinutes(RULES.pauschalMin, cdApp);
  save(); closeCooldown();
  location.href = 'shortcuts://run-shortcut?name=' + encodeURIComponent(SHORTCUT_NAME + ' ' + appName(cdApp));
};
$('cd-no').onclick = () => { today().resist++; save(); closeCooldown(); };
$('cd-emerg').onclick = () => {
  $('cd-emerg').hidden = true;
  $('cd-title').textContent = 'Notfall-Freigabe';
  $('cd-sub').textContent = 'Wenn du nach 2 Minuten immer noch willst, darfst du.';
  startCount(120, () => { $('cd-go').hidden = false; $('cd-go').disabled = false; });
};

/* App wurde geschlossen: echte Minuten zählen */
function appClosed(app = 'youtube') {
  const ts = S.pass[app]; if (!ts) return;
  const min = clamp(Math.round((Date.now() - ts) / 60000), 0, 600);
  const wasPauschal = !S.genau[app];
  delete S.pass[app]; S.genau[app] = true;
  // Beim ersten Mal war schon pauschal abgezogen: nur die Differenz verrechnen
  const delta = wasPauschal ? min - RULES.pauschalMin : min;
  deductMinutes(delta, app);
  save(); renderGehirn();
  toast(`${min} Min ${appName(app)} · Gehirn jetzt ${fmtPct(S.level)}`, 4000);
}

/* ---------------- Einstellungen ---------------- */
function renderMehr() {
  renderStorage();
  const v = (k) => (k in S.pending ? S.pending[k] : S.settings[k]);
  $('set-goal').value = v('goal');
  $('set-threshold').value = v('threshold');
  $('set-cooldown').value = v('cooldown');
  $('set-hard').checked = v('hard');
  renderApps();
  $('card-list').innerHTML = S.cards.map((c, i) => `<div class="cell"><span>${esc(c.q)} <b>· ${esc(c.a)}</b></span><button class="del" data-i="${i}">Löschen</button></div>`).join('');
  $('card-list').hidden = !S.cards.length;
}
/* Strenger: sofort. Lockerer: erst ab morgen (gegen Schummeln). */
function setSetting(key, val, stricter) {
  if (stricter) { S.settings[key] = val; delete S.pending[key]; }
  else if (val !== S.settings[key]) { S.pending[key] = val; toast('Gilt ab morgen'); }
  else delete S.pending[key];
  save(); renderMehr();
}
function bindNum(id, key, lo, hi, stricterIfLower) {
  $(id).onchange = () => {
    const raw = Number($(id).value);
    if (!isFinite(raw)) return renderMehr();
    const val = clamp(Math.round(raw), lo, hi);
    setSetting(key, val, stricterIfLower ? val <= S.settings[key] : val >= S.settings[key]);
  };
}
bindNum('set-goal', 'goal', 0, 600, true);
bindNum('set-threshold', 'threshold', 0, 100, false);
bindNum('set-cooldown', 'cooldown', 3, 300, false);
$('set-hard').onchange = () => setSetting('hard', $('set-hard').checked, $('set-hard').checked);
function renderApps() {
  $('app-list').innerHTML = S.apps.map((a) => `<div class="cell"><span>${esc(a.name)}</span>${S.apps.length > 1 ? `<button class="del" data-app="${esc(a.id)}">Entfernen</button>` : '<b>Standard</b>'}</div>`).join('');
}
$('btn-addapp').onclick = () => {
  const n = $('app-new').value.trim(); if (!n) return toast('Namen der App eintragen');
  const id = slug(n);
  if (S.apps.some((a) => a.id === id)) return toast('Die App ist schon drin');
  S.apps.push({ id, name: n.slice(0, 30) }); save(); $('app-new').value = ''; renderApps();
  toast(`${n} hinzugefügt. Jetzt die Kurzbefehle einrichten.`, 3500);
};
$('app-list').onclick = async (e) => {
  const id = e.target.dataset.app; if (!id) return;
  const v = await ask({ title: `${appName(id)} entfernen?`, text: 'Die App wird dann ab morgen nicht mehr gezählt. Tippe JA.', placeholder: 'JA' });
  if (v && v.trim().toUpperCase() === 'JA') { S.pending.removeApps = [...(S.pending.removeApps || []), id]; save(); toast('Wird ab morgen entfernt'); }
};
$('btn-addcard').onclick = () => {
  const q = $('card-q').value.trim(), a = $('card-a').value.trim();
  if (!q || !a) return toast('Frage und Antwort ausfüllen');
  S.cards.push({ q, a }); save(); $('card-q').value = $('card-a').value = ''; renderMehr();
};
$('card-list').onclick = (e) => { const i = e.target.dataset.i; if (i !== undefined) { S.cards.splice(+i, 1); save(); renderMehr(); } };
$('btn-test-yt').onclick = () => openCooldown(S.apps[0] ? S.apps[0].id : 'youtube');

/* ---------------- Mappe: Fotos, Notizen, Malen (offen oder geheim) ---------------- */
const META_KEY = 'tresor.meta';
const ITER = 310000;
let vaultKey = null, idleT = null, failCount = 0, failUntil = 0;
let mode = 'open', kind = 'photo', current = null; // current = geöffnetes Element
const urls = [];
const te = new TextEncoder(), td = new TextDecoder();
const b64 = (buf) => { let s = ''; const a = new Uint8Array(buf); for (let i = 0; i < a.length; i += 0x8000) s += String.fromCharCode.apply(null, a.subarray(i, i + 0x8000)); return btoa(s); };
const unb64 = (s) => Uint8Array.from(atob(s), (c) => c.charCodeAt(0)).buffer;
const newId = () => Date.now().toString(36) + Math.random().toString(36).slice(2, 7);

function db() {
  return new Promise((res, rej) => {
    const r = indexedDB.open('mappe', 1);
    r.onupgradeneeded = () => r.result.createObjectStore('items', { keyPath: 'id' });
    r.onsuccess = () => res(r.result); r.onerror = () => rej(r.error);
  });
}
async function tx(m, fn) {
  const d = await db();
  return new Promise((res, rej) => {
    const t = d.transaction('items', m); const req = fn(t.objectStore('items'));
    t.oncomplete = () => res(req && req.result); t.onerror = () => rej(t.error);
  });
}
const allItems = () => tx('readonly', (st) => st.getAll());
const getItem = (id) => tx('readonly', (st) => st.get(id));
const putItem = (p) => tx('readwrite', (st) => st.put(p));
// Löschen = endgültig: erst Inhalt mit Nullen überschreiben, dann den Eintrag entfernen. Kein Papierkorb, keine Kopie.
async function delItem(id) {
  try { const it = await getItem(id); if (it) { await tx('readwrite', (st) => st.put({ id, kind: 'x', t: 0, main: { d: new ArrayBuffer(16) } })); } } catch { /* egal */ }
  return tx('readwrite', (st) => st.delete(id));
}

async function deriveKey(pin, salt, iter = ITER) {
  const base = await crypto.subtle.importKey('raw', te.encode(pin), 'PBKDF2', false, ['deriveKey']);
  return crypto.subtle.deriveKey({ name: 'PBKDF2', salt, iterations: iter, hash: 'SHA-256' }, base, { name: 'AES-GCM', length: 256 }, false, ['encrypt', 'decrypt']);
}
async function encWith(key, data) {
  const iv = crypto.getRandomValues(new Uint8Array(12));
  return { iv, d: await crypto.subtle.encrypt({ name: 'AES-GCM', iv }, key, data) };
}
const decWith = (key, p) => crypto.subtle.decrypt({ name: 'AES-GCM', iv: p.iv }, key, p.d);
/* Verpacken: geheim = verschlüsselt, offen = unverändert */
async function pack(sec, buf, key = vaultKey) { return sec ? encWith(key, buf) : { d: buf }; }
async function unpack(p, key = vaultKey) { return p.iv ? decWith(key, p) : p.d; }
const packText = (sec, s) => pack(sec, te.encode(s).buffer);
const unpackText = async (p) => (p ? td.decode(await unpack(p)) : '');

const getMeta = () => { try { return JSON.parse(localStorage.getItem(META_KEY) || 'null'); } catch { return null; } };
async function makeMeta(pin) {
  const salt = crypto.getRandomValues(new Uint8Array(16));
  const key = await deriveKey(pin, salt);
  const c = await encWith(key, te.encode('tresor-ok'));
  return { meta: { v: 1, salt: b64(salt), iter: ITER, iv: b64(c.iv), check: b64(c.d) }, key };
}
async function keyFromPin(pin, meta) {
  const key = await deriveKey(pin, new Uint8Array(unb64(meta.salt)), meta.iter);
  try { const r = await decWith(key, { iv: new Uint8Array(unb64(meta.iv)), d: unb64(meta.check) }); return td.decode(r) === 'tresor-ok' ? key : null; }
  catch { return null; }
}

function closeOverlays() { ['viewer', 'editor', 'paint'].forEach((id) => ($(id).hidden = true)); $('viewer-img').src = ''; for (const m of ['viewer-vid', 'viewer-audio']) { $(m).pause(); $(m).removeAttribute('src'); $(m).load(); } current = null; }
function lockVault() {
  if (!vaultKey) return;
  if (current && current.sec) closeOverlays();
  if (pc) pcClose();
  if (!$('camov').hidden && mode === 'sec') camClose();
  vaultKey = null; renderTresor();
}
function touchIdle() { clearTimeout(idleT); if (vaultKey) idleT = setTimeout(lockVault, 3 * 60 * 1000); }
/* Sofort sperren, sobald man die App verlässt. Beim Foto-/Datei-Auswählen nicht (sonst ginge das Speichern schief). */
let pickUntil = 0;
async function leaveLock() {
  if (!vaultKey && !(chatSavedSec)) return;
  if (Date.now() < pickUntil) return;
  try { if (!$('editor').hidden) await saveEditor(); if (!$('viewer').hidden) await saveViewerNote(); } catch { /* egal */ }
  lockVault();
  if (chatSavedSec) { chatLog = []; chatSavedId = null; chatSavedSec = false; try { renderChat(); } catch { /* egal */ } }
}
function privacyCover(on) { $('privacy-cover').hidden = !on; }
document.addEventListener('visibilitychange', () => { if (document.hidden) { if (vaultKey || chatSavedSec) privacyCover(true); leaveLock(); } else privacyCover(false); });
window.addEventListener('pagehide', () => { leaveLock(); });
window.addEventListener('blur', () => { if ((vaultKey || chatSavedSec) && Date.now() >= pickUntil && $('camov').hidden) privacyCover(true); });
document.addEventListener('pointerdown', () => { if (!document.hidden) privacyCover(false); }, true); // falls iOS nach einer Abfrage kein focus schickt
window.addEventListener('focus', () => privacyCover(false));
document.addEventListener('click', (e) => { if (e.target.closest('label') && e.target.closest('label').querySelector('input[type=file]')) pickUntil = Date.now() + 120000; }, true);
document.addEventListener('change', (e) => { if (e.target.type === 'file') pickUntil = Date.now() + 3000; }, true);
['click', 'touchstart'].forEach((ev) => document.addEventListener(ev, touchIdle, { passive: true }));

/* Runterziehen = Neuladen (Safari) würde die geheime Mappe sperren: oben am Rand abfangen. Der Schlüssel wird absichtlich NIE gespeichert. */
let ptrY = 0;
document.addEventListener('touchstart', (e) => { ptrY = e.touches[0].clientY; }, { passive: true });
document.addEventListener('touchmove', (e) => {
  if (!document.body.classList.contains('vault-full') && $('pc').hidden) return;
  if (e.touches.length !== 1 || e.touches[0].clientY <= ptrY) return; // nur nach unten ziehen
  for (let el = e.target; el && el !== document.body; el = el.parentElement) { if (el.scrollTop > 0) return; } // innen scrollen geht weiter
  if ((document.scrollingElement || document.documentElement).scrollTop > 0) return;
  if (e.cancelable) e.preventDefault();
}, { passive: false });
$('btn-mode').onclick = () => { mode = mode === 'open' ? 'sec' : 'open'; renderTresor(); };
$('vault-more').onclick = (e) => { openDetail(e.currentTarget, 'Geheime Mappe', '<div class="group list"><button id="vm-pin" class="cell btn-cell" type="button">Code ändern</button></div>'); $('vm-pin').onclick = () => { closeDetail(); $('btn-changepin').click(); }; };
$('vault-x').onclick = () => { if (pc) pcClose(); closeOverlays(); vaultKey = null; mode = 'open'; $('pin').value = ''; renderTresor(); toast('Geheime Mappe gesperrt'); };
/* Mehrere Mappen: frei benennbar. Alte Sachen ohne Mappe liegen in „Allgemein“, es geht nichts verloren. */
const FOLDER_KEY = 'mappe.folders';
function folders() { let l = []; try { l = JSON.parse(localStorage.getItem(FOLDER_KEY) || '[]'); } catch { l = []; } if (!l.some((f) => f.id === 'main')) l.unshift({ id: 'main', name: 'Allgemein' }); return l; }
function saveFolders(l) { try { localStorage.setItem(FOLDER_KEY, JSON.stringify(l)); } catch { /* egal */ } }
const folderName = (id) => (folders().find((f) => f.id === (id || 'main')) || { name: 'Allgemein' }).name;
let curFolder = 'all', forceFolder = null;
const saveFolderId = () => forceFolder || (curFolder === 'all' ? 'main' : curFolder);
async function newFolder() {
  const n = await ask({ title: 'Neue Mappe', text: 'Wie soll die Mappe heißen?', placeholder: 'z. B. Schule, Urlaub, Ideen' });
  if (!n || !n.trim()) return null;
  const l = folders(); const f = { id: newId(), name: n.trim().slice(0, 30) }; l.push(f); saveFolders(l); return f.id;
}
function renderFolders() {
  const l = folders();
  $('folders').innerHTML = [['all', 'Alle'], ...l.map((f) => [f.id, '📁 ' + f.name]), ['+', '＋ Neue Mappe']].map(([id, n]) => `<button type="button" data-f="${esc(id)}"${id === curFolder ? ' class="on"' : ''}>${esc(n)}</button>`).join('');
  $('folder-more').hidden = curFolder === 'all';
}
$('folders').onclick = async (e) => {
  const b = e.target.closest('button'); if (!b) return;
  if (b.dataset.f === '+') { const id = await newFolder(); if (id) curFolder = id; } else curFolder = b.dataset.f;
  renderFolders(); renderList();
};
$('folder-more').onclick = (e) => {
  const f = folders().find((x) => x.id === curFolder); if (!f) return;
  openDetail(e.currentTarget, '📁 ' + f.name, `<div class="group list"><button id="fo-ren" class="cell btn-cell" type="button">Umbenennen</button>${f.id === 'main' ? '' : '<button id="fo-del" class="cell btn-cell danger" type="button">Mappe löschen</button>'}</div><p class="foot">Beim Löschen einer Mappe bleibt der Inhalt erhalten: Er kommt nach „Allgemein“.</p>`);
  $('fo-ren').onclick = async () => { const n = await ask({ title: 'Umbenennen', placeholder: 'Name', value: f.name }); if (!n || !n.trim()) return; const l = folders(); l.find((x) => x.id === f.id).name = n.trim().slice(0, 30); saveFolders(l); closeDetail(); renderFolders(); };
  const d = $('fo-del'); if (d) d.onclick = async () => {
    if (d.dataset.sure !== '1') { d.dataset.sure = '1'; d.textContent = 'Wirklich löschen? Nochmal tippen'; return; }
    for (const it of (await allItems()).filter((x) => x.folder === f.id)) { it.folder = 'main'; await putItem(it); }
    saveFolders(folders().filter((x) => x.id !== f.id)); curFolder = 'all'; closeDetail(); renderFolders(); renderList(); toast('Mappe gelöscht, Inhalt liegt jetzt in „Allgemein“');
  };
};
function pickFolder(title = 'In welche Mappe?', from = null) {
  return new Promise((resolve) => {
    let done = false; const fin = (v) => { if (done) return; done = true; clearInterval(w); resolve(v); };
    openDetail(from, title, `<div class="group list">${folders().map((f) => `<button type="button" class="cell btn-cell" data-pf="${esc(f.id)}">📁 ${esc(f.name)}</button>`).join('')}<button type="button" class="cell btn-cell" data-pf="+">＋ Neue Mappe …</button></div>`);
    $('detail-body').onclick = async (e) => {
      const b = e.target.closest('[data-pf]'); if (!b) return;
      let id = b.dataset.pf; if (id === '+') { id = await newFolder(); if (!id) return; }
      fin(id); closeDetail();
    };
    const w = setInterval(() => { if ($('detail').hidden || !$('detail').classList.contains('open')) fin(null); }, 400);
  });
}
async function moveToFolder(item, from) {
  const id = await pickFolder('Verschieben in …', from); if (!id || !item) return;
  item.folder = id; if (!item.isNew) await putItem(item); toast('In „' + folderName(id) + '“'); renderList();
}
$('kinds').onclick = (e) => { const k = e.target.closest('button'); if (k) { kind = k.dataset.k; renderTresor(); } };

async function renderTresor() {
  const meta = getMeta(), sec = mode === 'sec';
  $('btn-mode').querySelector('span').textContent = sec ? 'Geheim' : 'Offen';
  $('btn-mode').querySelector('use').setAttribute('href', sec ? '#i-lock' : '#i-unlock');
  $('btn-mode').classList.toggle('sec', sec);
  document.querySelectorAll('#kinds button').forEach((b) => b.classList.toggle('on', b.dataset.k === kind));
  $('tresor-setup').hidden = !sec || !!meta;
  $('tresor-lock').hidden = !sec || !meta || !!vaultKey;
  const open = !sec || !!vaultKey;
  $('tresor-open').hidden = !open;
  $('sec-banner').hidden = !(sec && vaultKey);
  $('btn-changepin').hidden = !vaultKey;
  $('tresor-safari').hidden = STANDALONE;
  const full = sec; // Geheim = Vollbild: nur diese Mappe, keine Tabs, keine anderen Mappen, ✕ zum Verlassen
  document.body.classList.toggle('vault-full', full && !$('view-tresor').hidden);
  $('vault-x').hidden = !full; $('btn-mode').hidden = full; $('vault-more').hidden = !(full && vaultKey);
  $('tresor-h').textContent = full ? 'Geheime Mappe' : 'Mappe';
  for (const k of ['photo', 'note', 'drawing', 'chat', 'audio']) $('act-' + k).hidden = k !== kind;
  $('pc-new').hidden = !sec; $('chat-hint').textContent = sec ? 'Privat-Chat: nur die KI auf deinem iPhone, nie online, verschlüsselt. Löschen = sofort für immer weg.' : 'Im Chat oben auf 💾 tippen, um einen Chat hier zu speichern. Antippen = weiterchatten. Löschen = sofort für immer weg.';
  if (open) await renderList();
}
async function renderList() {
  urls.forEach((u) => URL.revokeObjectURL(u)); urls.length = 0;
  const sec = mode === 'sec';
  let list;
  renderFolders();
  try { list = (await allItems()).filter((x) => x.kind === kind && !!x.sec === sec && (sec || curFolder === 'all' || (x.folder || 'main') === curFolder)).sort((a, b) => (!!b.pin - !!a.pin) || b.t - a.t); }
  catch { $('tresor-info').textContent = 'Speicher nicht verfügbar. In Safari: privates Surfen ausschalten.'; return; }
  const q = kind === 'note' ? $('note-search').value.trim().toLowerCase() : '';
  const names = { audio: ['Aufnahme', 'Aufnahmen'], photo: ['Foto/Video', 'Fotos/Videos'], note: ['Notiz', 'Notizen'], drawing: ['Bild', 'Bilder'], chat: ['Chat', 'Chats'] }[kind];
  $('tresor-info').textContent = list.length ? `${list.length} ${list.length === 1 ? names[0] : names[1]}${sec ? ' – verschlüsselt' : ''}` : `Noch keine ${names[1]}.`;
  const grid = $('grid'), nl = $('notelist'); grid.innerHTML = ''; nl.innerHTML = '';
  viewOrder = list.map((x) => x.id);
  const E = { photo: ['Noch keine Fotos', 'Tippe auf „Foto aufnehmen“. Die Fotos landen nur hier, nicht in deiner Fotos-App.'],
    note: ['Noch keine Notizen', 'Schreib deine erste Notiz. Mit Listen, Häkchen und Tabellen.'],
    drawing: ['Noch keine Zeichnungen', 'Mal was! Oder öffne ein Foto und tippe auf „Bemalen“.'],
    audio: ['Noch keine Aufnahmen', 'Tippe auf „Aufnahme starten“. Sprachnotizen und Töne landen nur hier.'],
    chat: ['Noch keine Chats', 'Tippe im Chat oben auf 💾, dann landet der Chat hier.'] }[kind];
  $('empty').hidden = !!list.length;
  if (!list.length) { drawBrain($('empty-m'), sec ? 75 : 95); $('empty-t').textContent = E[0]; $('empty-s').textContent = E[1]; $('tresor-info').textContent = ''; }
  for (const p of list) {
    try {
      if (kind === 'audio') {
        const div = document.createElement('div'); div.className = 'notecard'; div.dataset.media = p.id;
        div.innerHTML = `<b>🎙️ ${esc(p.title || 'Aufnahme')}</b><span>${new Date(p.t).toLocaleString('de-DE', { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' })} · ${fmtDur(p.dur)} · ${fmtSize(p.size)}</span>`;
        nl.appendChild(div);
      } else if (kind === 'chat') {
        const c = JSON.parse(await unpackText(p.main));
        const div = document.createElement('div'); div.className = 'notecard'; if (p.priv) div.dataset.pchat = p.id; else div.dataset.chat = p.id;
        div.innerHTML = `<b>${p.priv ? '🔒' : '💬'} ${esc(c.title || 'Chat')}</b><span>${new Date(p.t).toLocaleString('de-DE', { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' })} · ${(c.log || []).length} Nachrichten</span><button type="button" class="chat-del" data-chatdel="${p.id}">Löschen</button>`;
        nl.appendChild(div);
      } else if (kind === 'note') {
        const n = JSON.parse(await unpackText(p.main));
        const tmp = document.createElement('div'); tmp.innerHTML = n.html || '';
        if (q && !((n.title || '') + ' ' + tmp.textContent).toLowerCase().includes(q)) continue;
        const div = document.createElement('div'); div.className = 'notecard'; div.dataset.id = p.id;
        div.innerHTML = `<b>${p.pin ? '📌 ' : ''}${esc(n.title || 'Ohne Titel')}</b><span>${new Date(p.t).toLocaleDateString('de-DE')} · ${esc((tmp.textContent || '').slice(0, 60))}</span>`;
        nl.appendChild(div);
      } else {
        const u = URL.createObjectURL(new Blob([await unpack(p.thumb)], { type: 'image/jpeg' })); urls.push(u);
        const img = document.createElement('img'); img.src = u; img.dataset.id = p.id;
        if (p.media === 'video') { const c = document.createElement('div'); c.className = 'gvid'; c.dataset.id = p.id; c.appendChild(img); const bd = document.createElement('span'); bd.textContent = '▶ ' + fmtDur(p.dur); c.appendChild(bd); grid.appendChild(c); }
        else grid.appendChild(img);
      }
    } catch { /* beschädigt */ }
  }
}

/* ---- Bilder ---- */
function loadImage(src) {
  return new Promise((res, rej) => {
    const u = src instanceof Blob ? URL.createObjectURL(src) : src; const img = new Image();
    img.onload = () => { if (src instanceof Blob) URL.revokeObjectURL(u); res(img); };
    img.onerror = () => rej(new Error('Bild konnte nicht gelesen werden'));
    img.src = u;
  });
}
function toJpeg(src, w, h, max, q) {
  const s = Math.min(1, max / Math.max(w, h));
  const c = document.createElement('canvas'); c.width = Math.round(w * s); c.height = Math.round(h * s);
  const g = c.getContext('2d'); g.fillStyle = '#fff'; g.fillRect(0, 0, c.width, c.height);
  g.drawImage(src, 0, 0, c.width, c.height);
  return new Promise((res) => c.toBlob((b) => res(b), 'image/jpeg', q));
}
function thumbOf(src, w, h) {
  const c = document.createElement('canvas'); c.width = c.height = 300; const m = Math.min(w, h);
  const g = c.getContext('2d'); g.fillStyle = '#fff'; g.fillRect(0, 0, 300, 300);
  g.drawImage(src, (w - m) / 2, (h - m) / 2, m, m, 0, 0, 300, 300);
  return new Promise((res) => c.toBlob((b) => res(b), 'image/jpeg', 0.8));
}
async function saveImage(k, src, w, h, existing) {
  const sec = existing ? !!existing.sec : mode === 'sec';
  const full = await (await toJpeg(src, w, h, 2400, 0.88)).arrayBuffer();
  const th = await (await thumbOf(src, w, h)).arrayBuffer();
  const item = existing || { id: newId(), t: Date.now(), kind: k, sec, folder: saveFolderId() };
  item.main = await pack(sec, full); item.thumb = await pack(sec, th);
  await putItem(item);
  return item;
}
const MEDIA_MAX = 150 * 1024 * 1024; // mehr schafft ein iPhone XS beim Verschlüsseln kaum
const fmtDur = (s) => (s ? `${Math.floor(s / 60)}:${String(Math.round(s % 60)).padStart(2, '0')}` : '');
const fmtSize = (b) => (b ? (b > 1048576 ? `${(b / 1048576).toFixed(1)} MB` : `${Math.max(1, Math.round(b / 1024))} KB`) : '');
function videoInfo(file) { // Dauer + Vorschaubild aus dem Video holen
  return new Promise((res) => {
    const v = document.createElement('video'); const u = URL.createObjectURL(file); let done = false;
    const fin = (thumb) => { if (done) return; done = true; URL.revokeObjectURL(u); res({ dur: isFinite(v.duration) ? v.duration : 0, thumb }); };
    v.muted = true; v.playsInline = true; v.preload = 'auto'; v.src = u;
    v.onloadeddata = () => { try { v.currentTime = Math.min(0.5, (v.duration || 1) / 3); } catch { fin(null); } };
    v.onseeked = async () => { try { fin(await thumbOf(v, v.videoWidth, v.videoHeight)); } catch { fin(null); } };
    v.onerror = () => fin(null); setTimeout(() => fin(null), 8000);
  });
}
function placeholderThumb(icon) {
  const c = document.createElement('canvas'); c.width = c.height = 300; const g = c.getContext('2d');
  g.fillStyle = '#2c2c2e'; g.fillRect(0, 0, 300, 300); g.font = '120px system-ui'; g.textAlign = 'center'; g.textBaseline = 'middle'; g.fillText(icon, 150, 160);
  return new Promise((r) => c.toBlob(r, 'image/jpeg', 0.8));
}
async function saveMedia(file, media, extra = {}) {
  if (file.size > MEDIA_MAX) throw new Error(`zu groß (${fmtSize(file.size)}, höchstens 150 MB). Nimm lieber kurze Clips auf.`);
  const sec = mode === 'sec';
  let dur = extra.dur || 0, th = null;
  if (media === 'video') { const vi = await videoInfo(file); dur = vi.dur; th = vi.thumb; }
  if (!th) th = await placeholderThumb(media === 'video' ? '🎬' : '🎙️');
  const item = { id: newId(), t: Date.now(), kind: media === 'audio' ? 'audio' : 'photo', media, mime: file.type || (media === 'video' ? 'video/mp4' : 'audio/mp4'), dur, size: file.size, sec, folder: saveFolderId(), title: extra.title || '' };
  item.main = await pack(sec, await file.arrayBuffer()); item.thumb = await pack(sec, await th.arrayBuffer());
  await putItem(item); return item;
}
async function addFiles(files) {
  let n = 0, v = 0;
  for (const f of files) {
    try {
      if ((f.type || '').startsWith('video/')) { toast('Video wird gespeichert …', 8000); await saveMedia(f, 'video'); v++; }
      else { const img = await loadImage(f); await saveImage('photo', img, img.naturalWidth, img.naturalHeight); n++; }
    } catch (e) { toast('Fehler: ' + e.message, 4000); }
  }
  if (n || v) toast([n ? `${n} Foto${n === 1 ? '' : 's'}` : '', v ? `${v} Video${v === 1 ? '' : 's'}` : ''].filter(Boolean).join(' und ') + ' gespeichert');
  renderList();
}
$('camvid').onchange = (e) => { addFiles([...e.target.files]); e.target.value = ''; };
$('audiopick').onchange = async (e) => {
  const fs = [...e.target.files]; e.target.value = '';
  for (const f of fs) { try { const d = await audioDur(f); await saveMedia(f, 'audio', { dur: d, title: f.name.replace(/\.[^.]+$/, '') }); } catch (er) { toast('Fehler: ' + er.message, 4000); } }
  renderList();
};
function audioDur(file) { return new Promise((res) => { const a = document.createElement('audio'); const u = URL.createObjectURL(file); a.preload = 'metadata'; a.src = u; a.onloadedmetadata = () => { res(isFinite(a.duration) ? a.duration : 0); URL.revokeObjectURL(u); }; a.onerror = () => res(0); setTimeout(() => res(0), 5000); }); }
/* Audio aufnehmen (Mikrofon). Läuft nur, solange die App offen ist. */
let rec = null;
$('rec-btn').onclick = async () => {
  if (rec) { rec.mr.stop(); return; }
  if (!navigator.mediaDevices || !window.MediaRecorder) { toast('Aufnehmen geht in diesem Browser nicht. Nimm Safari.', 4000); return; }
  let stream; try { stream = await navigator.mediaDevices.getUserMedia({ audio: true }); } catch { toast('Kein Zugriff aufs Mikrofon. Erlaube es in den iPhone-Einstellungen › Safari › Mikrofon.', 5000); return; }
  const type = ['audio/mp4', 'audio/webm;codecs=opus', 'audio/webm'].find((t) => MediaRecorder.isTypeSupported && MediaRecorder.isTypeSupported(t)) || '';
  const mr = new MediaRecorder(stream, type ? { mimeType: type } : undefined); const chunks = []; const t0 = Date.now();
  rec = { mr, t0 }; pickUntil = Date.now() + 3600000; // während der Aufnahme nicht sperren
  mr.ondataavailable = (ev) => { if (ev.data && ev.data.size) chunks.push(ev.data); };
  const tick = setInterval(() => { $('rec-state').textContent = `● Aufnahme läuft: ${fmtDur((Date.now() - t0) / 1000)}`; }, 500);
  $('rec-state').hidden = false; $('rec-btn').textContent = '■ Aufnahme stoppen'; $('rec-btn').classList.add('rec-on');
  mr.onstop = async () => {
    clearInterval(tick); stream.getTracks().forEach((tr) => tr.stop()); pickUntil = 0;
    const dur = (Date.now() - t0) / 1000; rec = null;
    $('rec-state').hidden = true; $('rec-btn').textContent = '🎙️ Aufnahme starten'; $('rec-btn').classList.remove('rec-on');
    const blob = new Blob(chunks, { type: mr.mimeType || type || 'audio/mp4' });
    if (!blob.size) { toast('Die Aufnahme ist leer.'); return; }
    const name = await ask({ title: 'Aufnahme speichern', text: `${fmtDur(dur)} Minuten. Gib ihr einen Namen (oder leer lassen).`, placeholder: 'z. B. Idee für Song' });
    if (name === null) { toast('Aufnahme verworfen'); return; }
    try { await saveMedia(new File([blob], 'aufnahme', { type: blob.type }), 'audio', { dur, title: name.trim() || 'Aufnahme ' + new Date().toLocaleTimeString('de-DE', { hour: '2-digit', minute: '2-digit' }) }); toast('Aufnahme gespeichert'); renderList(); }
    catch (er) { toast('Fehler: ' + er.message, 4000); }
  };
  mr.start(1000);
};
/* Eigene Kamera der App: Bilder gehen direkt in die Mappe, nie in die Fotos-App. Ohne Kamera-Erlaubnis: iOS-Kamera als Ersatz. */
let camS = null, camFacing = 'environment', camMode = 'photo', camRec = null, camCb = null, camTick = null;
function camStop() { try { if (camRec && camRec.state !== 'inactive') { camRec.ondataavailable = null; camRec.onstop = null; camRec.stop(); } } catch { /* egal */ } camRec = null; clearInterval(camTick); if (camS) camS.getTracks().forEach((t) => t.stop()); camS = null; $('cam-v').srcObject = null; }
function camClose() { camStop(); $('camov').hidden = true; camCb = null; $('cam-shot').classList.remove('rec'); $('cam-time').textContent = ''; }
async function camStart() {
  camStop(); $('cam-err').hidden = true;
  const want = (simple) => ({ video: simple ? { facingMode: camFacing } : { facingMode: camFacing, width: { ideal: 1920 }, height: { ideal: 1080 } }, audio: camMode === 'video' });
  try { camS = await navigator.mediaDevices.getUserMedia(want(false)); }
  catch (e) { if (e && (e.name === 'NotAllowedError' || e.name === 'SecurityError')) throw e; camS = await navigator.mediaDevices.getUserMedia(want(true)); } // manche iPhones mögen die Größenwünsche nicht
  const v = $('cam-v'); v.setAttribute('playsinline', ''); v.setAttribute('webkit-playsinline', ''); v.muted = true; v.autoplay = true;
  v.srcObject = camS; v.classList.toggle('mirror', camFacing === 'user'); try { await v.play(); } catch { /* startet meist trotzdem */ }
  const tr = camS.getVideoTracks()[0]; const cap = tr && tr.getCapabilities ? tr.getCapabilities() : {};
  $('cam-torch').hidden = !cap.torch; $('cam-torch').classList.remove('on');
  setTimeout(() => { if (!$('camov').hidden && camS && !v.videoWidth) camError({ name: 'NoPicture' }); }, 6000);
}
function camError(e) {
  const n = (e && e.name) || '';
  logErr(`Kamera: ${n} ${(e && e.message) || ''}`.trim(), 'Kamera');
  camStop();
  $('cam-err-t').textContent = {
    NotAllowedError: 'Die App darf die Kamera nicht benutzen. Erlauben: Einstellungen › Apps › Safari › Kamera › „Erlauben“ (oder beim nächsten Mal „Erlauben“ tippen). Oder nimm die iPhone-Kamera:',
    NotReadableError: 'Die Kamera wird gerade von einer anderen App benutzt. Schließ die andere App, oder nimm die iPhone-Kamera:',
    NoMedia: 'Dieser Browser lässt die App-Kamera nicht zu (z. B. Comet). In Safari geht sie. Hier kannst du die iPhone-Kamera nehmen:',
    NoPicture: 'Die Kamera zeigt kein Bild. Nimm die iPhone-Kamera:',
  }[n] || `Die App-Kamera ging nicht (${n || 'unbekannt'}). Nimm die iPhone-Kamera:`;
  $('cam-err').hidden = false;
}
async function openCamera(dest, cb) {
  camCb = cb; camMode = 'photo';
  $('cam-mode').querySelectorAll('button').forEach((b) => b.classList.toggle('on', b.dataset.m === 'photo'));
  $('cam-dest').textContent = dest; $('camov').hidden = false; $('cam-err').hidden = true;
  if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) { camError({ name: 'NoMedia' }); return; }
  try { await camStart(); } catch (e) { camError(e); }
}
$('cam-alt').onclick = () => { pickUntil = Date.now() + 120000; };
$('cam-alt').onchange = (e) => { const f = e.target.files[0]; e.target.value = ''; pickUntil = Date.now() + 3000; const cb = camCb; camClose(); if (f && cb) cb(f, (f.type || '').startsWith('video/')); };
$('cam-x').onclick = camClose;
$('cam-flip').onclick = async () => { if (camRec) return; camFacing = camFacing === 'environment' ? 'user' : 'environment'; try { await camStart(); } catch (e) { camError(e); } };
$('cam-torch').onclick = async () => { const tr = camS && camS.getVideoTracks()[0]; if (!tr) return; const on = !$('cam-torch').classList.contains('on'); try { await tr.applyConstraints({ advanced: [{ torch: on }] }); $('cam-torch').classList.toggle('on', on); } catch { toast('Licht geht hier nicht.'); } };
$('cam-mode').onclick = async (e) => { const b = e.target.closest('button'); if (!b || camRec || b.dataset.m === camMode) return; camMode = b.dataset.m; $('cam-mode').querySelectorAll('button').forEach((x) => x.classList.toggle('on', x === b)); try { await camStart(); } catch (e) { camError(e); } };
$('cam-shot').onclick = () => {
  const v = $('cam-v'); if (!camS || !v.videoWidth) { toast('Die Kamera ist noch nicht bereit.'); return; }
  if (camMode === 'photo') {
    const c = document.createElement('canvas'); c.width = v.videoWidth; c.height = v.videoHeight; const g = c.getContext('2d');
    if (camFacing === 'user') { g.translate(c.width, 0); g.scale(-1, 1); }
    g.drawImage(v, 0, 0);
    $('cam-flash').hidden = false; setTimeout(() => ($('cam-flash').hidden = true), 150);
    c.toBlob((blob) => { const cb = camCb; camClose(); if (cb && blob) cb(blob, false); }, 'image/jpeg', 0.92);
    return;
  }
  if (!window.MediaRecorder) { toast('Video geht hier nicht.'); return; }
  if (camRec) { camRec.stop(); return; }
  const type = ['video/mp4', 'video/webm;codecs=vp8,opus', 'video/webm'].find((t) => MediaRecorder.isTypeSupported && MediaRecorder.isTypeSupported(t)) || '';
  const mr = new MediaRecorder(camS, type ? { mimeType: type } : undefined); const chunks = []; const t0 = Date.now();
  mr.ondataavailable = (ev) => { if (ev.data && ev.data.size) chunks.push(ev.data); };
  mr.onstop = () => { const blob = new Blob(chunks, { type: mr.mimeType || type || 'video/mp4' }); const cb = camCb; camRec = null; camClose(); if (cb && blob.size) cb(blob, true); };
  mr.start(1000); camRec = mr; $('cam-shot').classList.add('rec');
  camTick = setInterval(() => { const s = Math.round((Date.now() - t0) / 1000); $('cam-time').textContent = fmtDur(s) || '0:00'; if (s >= 300) mr.stop(); }, 500);
};
document.addEventListener('visibilitychange', () => { if (document.hidden && !$('camov').hidden) camClose(); });
const camDest = () => (mode === 'sec' ? '🔒 speichert verschlüsselt in: Geheime Mappe' : `speichert in: ${folderName(saveFolderId())}`);
$('cam-btn').onclick = () => openCamera(camDest(), (blob, isVid) => {
  const f = new File([blob], isVid ? 'video.' + (/webm/.test(blob.type) ? 'webm' : 'mp4') : 'foto.jpg', { type: blob.type });
  addFiles([f]);
});
$('cam').onchange = (e) => { addFiles([...e.target.files]); e.target.value = ''; };
$('filepick').onchange = (e) => { addFiles([...e.target.files]); e.target.value = ''; };

let viewOrder = [];
async function openViewer(id) {
  const p = await getItem(id); if (!p) return;
  const i = viewOrder.indexOf(id);
  $('viewer-pos').textContent = viewOrder.length > 1 && i >= 0 ? `${i + 1} / ${viewOrder.length}` : '';
  current = p; $('viewer-wrap').classList.remove('zoom');
  const media = p.media || 'image';
  const u = URL.createObjectURL(new Blob([await unpack(p.main)], { type: p.mime || 'image/jpeg' })); urls.push(u);
  $('viewer-img').hidden = media !== 'image'; $('viewer-vid').hidden = media !== 'video'; $('viewer-aud').hidden = media !== 'audio';
  $('viewer-vid').pause(); $('viewer-audio').pause();
  if (media === 'image') $('viewer-img').src = u;
  if (media === 'video') $('viewer-vid').src = u;
  if (media === 'audio') $('viewer-audio').src = u;
  $('viewer-paint').hidden = media !== 'image'; $('viewer-explain').hidden = media === 'audio';
  $('viewer-note').value = await unpackText(p.note);
  $('viewer-move').textContent = p.sec ? 'Nach offen' : 'Geheim machen';
  $('viewer').hidden = false;
}
$('viewer-share').onclick = async () => {
  if (!current) return;
  const ext = { video: (current.mime || '').includes('mp4') ? 'mp4' : 'mov', audio: (current.mime || '').includes('webm') ? 'webm' : 'm4a' }[current.media] || 'jpg';
  const file = new File([await unpack(current.main)], `${current.media || 'foto'}-${new Date(current.t).toISOString().slice(0, 10)}.${ext}`, { type: current.mime || 'image/jpeg' });
  if (navigator.canShare && navigator.canShare({ files: [file] })) { try { await navigator.share({ files: [file] }); } catch { /* abgebrochen */ } return; }
  const a = document.createElement('a'); a.href = URL.createObjectURL(file); a.download = file.name; a.click();
};
/* Doppeltippen = Zoom (dann mit dem Finger verschieben), nochmal doppeltippen = zurück */
let lastTap = 0;
function viewerZoom(x, y) {
  const w = $('viewer-wrap'), on = !w.classList.contains('zoom');
  w.classList.toggle('zoom', on);
  if (on) { const im = $('viewer-img'); requestAnimationFrame(() => { w.scrollLeft = (x / w.clientWidth) * im.clientWidth - w.clientWidth / 2; w.scrollTop = (y / w.clientHeight) * im.clientHeight - w.clientHeight / 2; }); }
}
$('viewer-wrap').addEventListener('dblclick', (e) => viewerZoom(e.offsetX, e.offsetY));
let swX = null;
$('viewer-wrap').addEventListener('touchstart', (e) => { swX = e.touches.length === 1 ? e.touches[0].clientX : null; }, { passive: true });
$('viewer-wrap').addEventListener('touchend', async (e) => {
  const now = Date.now(); const t = e.changedTouches[0];
  if (now - lastTap < 300) { lastTap = 0; swX = null; const r = $('viewer-wrap').getBoundingClientRect(); e.preventDefault(); viewerZoom(t.clientX - r.left, t.clientY - r.top); return; }
  lastTap = now;
  if ($('viewer-wrap').classList.contains('zoom')) { swX = null; return; }
  if (swX === null) return; const dx = e.changedTouches[0].clientX - swX; swX = null;
  if (Math.abs(dx) < 50 || !current) return;
  const i = viewOrder.indexOf(current.id), j = i + (dx < 0 ? 1 : -1);
  if (i < 0 || j < 0 || j >= viewOrder.length) return;
  await saveViewerNote(); openViewer(viewOrder[j]);
});
$('grid').onclick = (e) => { const el = e.target.closest('[data-id]'); if (el) openViewer(el.dataset.id); };
async function saveViewerNote() {
  if (!current) return;
  const txt = $('viewer-note').value;
  const old = await unpackText(current.note);
  if (txt !== old) { current.note = txt ? await packText(current.sec, txt) : null; await putItem(current); }
}
$('viewer-close').onclick = async () => { await saveViewerNote(); closeOverlays(); };
$('viewer-del').onclick = async () => {
  const v = await ask({ title: 'Löschen?', text: 'Es ist danach endgültig weg. Tippe JA.', placeholder: 'JA' });
  if (v && v.trim().toUpperCase() === 'JA') { await delItem(current.id); closeOverlays(); renderList(); toast('Gelöscht'); }
};
$('viewer-paint').onclick = async () => {
  await saveViewerNote();
  const p = current; const blob = new Blob([await unpack(p.main)], { type: 'image/jpeg' });
  $('viewer').hidden = true;
  // Foto bemalen = neues Bild im Bereich "Malen", Original bleibt
  openPaint(blob, p.kind === 'drawing' ? p : null, !!p.sec);
};

/* ---- Verschieben zwischen offen und geheim ---- */
async function moveItem(p) {
  const toSec = !p.sec;
  if (!vaultKey) {
    toast(getMeta() ? 'Erst den geheimen Bereich öffnen (oben rechts auf „Offen“ tippen)' : 'Erst einen Code anlegen (oben rechts auf „Offen“ tippen)', 3500);
    return false;
  }
  for (const f of ['main', 'thumb', 'note']) if (p[f]) p[f] = await pack(toSec, await unpack(p[f]));
  p.sec = toSec; await putItem(p);
  toast(toSec ? 'In den geheimen Bereich verschoben' : 'In den offenen Bereich verschoben');
  return true;
}
$('viewer-move').onclick = async () => { await saveViewerNote(); if (await moveItem(current)) { closeOverlays(); renderList(); } };

/* ---- Notizen (wie Word) ---- */
async function openEditor(id) {
  let p = id ? await getItem(id) : null, n = { title: '', html: '' };
  if (p) n = JSON.parse(await unpackText(p.main));
  current = p || { id: newId(), t: Date.now(), kind: 'note', sec: mode === 'sec', isNew: true, folder: saveFolderId() };
  $('ed-title').value = n.title || '';
  $('ed-body').innerHTML = n.html || '';
  $('ed-move').textContent = current.sec ? 'Nach offen' : 'Geheim machen';
  $('ed-pin').textContent = current.pin ? '📌 Lösen' : '📌 Anheften';
  $('editor').hidden = false;
  if (!p) setTimeout(() => $('ed-title').focus(), 50);
}
async function saveEditor() {
  const p = current; if (!p || p.kind !== 'note') return;
  const title = $('ed-title').value.trim(), html = $('ed-body').innerHTML;
  if (p.isNew && !title && !$('ed-body').textContent.trim() && !html.includes('<table')) return; // leer: nicht speichern
  delete p.isNew; p.t = p.t || Date.now();
  p.main = await packText(p.sec, JSON.stringify({ title, html }));
  await putItem(p);
}
$('btn-newnote').onclick = () => openEditor(null);
$('note-search').oninput = () => renderList();
// Notiz automatisch speichern, damit nichts verloren geht
let autoT = null;
$('ed-body').addEventListener('input', () => { clearTimeout(autoT); autoT = setTimeout(saveEditor, 1500); });
$('ed-title').addEventListener('input', () => { clearTimeout(autoT); autoT = setTimeout(saveEditor, 1500); });
$('notelist').onclick = async (e) => {
  const del = e.target.closest('[data-chatdel]');
  if (del) {
    if (del.dataset.sure !== '1') { del.dataset.sure = '1'; del.textContent = 'Für immer löschen?'; del.classList.add('sure'); setTimeout(() => { del.dataset.sure = ''; del.textContent = 'Löschen'; del.classList.remove('sure'); }, 3500); return; }
    const id = del.dataset.chatdel;
    await delItem(id); if (chatSavedId === id) chatSavedId = null; if (pc && pc.id === id) pcClose(); renderList(); toast('Chat endgültig gelöscht'); return;
  }
  const pch = e.target.closest('[data-pchat]'); if (pch) { pcOpen(pch.dataset.pchat); return; }
  const ch = e.target.closest('[data-chat]'); if (ch) { openSavedChat(ch.dataset.chat); return; }
  const md = e.target.closest('[data-media]'); if (md) { viewOrder = [...$('notelist').querySelectorAll('[data-media]')].map((x) => x.dataset.media); openViewer(md.dataset.media); return; }
  const c = e.target.closest('.notecard'); if (c) openEditor(c.dataset.id);
};
$('ed-close').onclick = async () => { await saveEditor(); closeOverlays(); renderList(); };
$('ed-hand').onclick = async () => { await saveEditor(); const n = current; await openPaint(null, null, n.sec); const c = $('pt-canvas'); c.width = 1080; c.height = 720; paintBase(); noteDraw = n; };
$('ed-folder').onclick = async (e) => { await saveEditor(); await moveToFolder(current, e.currentTarget); };
$('viewer-folder').onclick = (e) => moveToFolder(current, e.currentTarget);
$('ed-pin').onclick = async () => {
  const p = current; if (!p) return;
  p.pin = !p.pin; if (p.isNew) { await saveEditor(); } else await putItem(p);
  if (p.isNew) { toast('Schreib erst etwas in die Notiz.'); p.pin = false; return; }
  $('ed-pin').textContent = p.pin ? '📌 Lösen' : '📌 Anheften'; toast(p.pin ? 'Angeheftet: steht jetzt oben' : 'Gelöst');
};
$('ed-pdf').onclick = async () => { await saveEditor(); notePdf($('ed-title').value.trim() || 'Notiz', $('ed-body')); };
$('ed-del').onclick = async () => {
  const v = await ask({ title: 'Notiz löschen?', text: 'Sie ist danach endgültig weg. Tippe JA.', placeholder: 'JA' });
  if (v && v.trim().toUpperCase() === 'JA') { if (!current.isNew) await delItem(current.id); closeOverlays(); renderList(); }
};
$('ed-move').onclick = async () => {
  await saveEditor();
  if (current.isNew) { toast('Schreib erst etwas'); return; }
  if (await moveItem(current)) { closeOverlays(); renderList(); }
};
function cellOfSelection() {
  const s = getSelection(); if (!s.rangeCount) return null;
  let n = s.anchorNode; if (n && n.nodeType === 3) n = n.parentNode;
  return n && n.closest ? n.closest('td') : null;
}
let savedRange = null;
$('ed-body').addEventListener('blur', () => { const s = getSelection(); if (s.rangeCount) savedRange = s.getRangeAt(0); });
function restoreRange() { $('ed-body').focus(); if (savedRange) { const s = getSelection(); s.removeAllRanges(); s.addRange(savedRange); } }
$('ed-tools').addEventListener('mousedown', (e) => e.preventDefault()); // Auswahl behalten
$('ed-tools').onclick = async (e) => {
  const b = e.target.closest('button'); if (!b) return;
  const c = b.dataset.c; if (!c) return;
  if (c === 'table') {
    const r = await ask({ title: 'Tabelle einfügen', text: 'Wie viele Zeilen und Spalten?', type: 'number', placeholder: 'Zeilen (z. B. 3)', value: '3', second: 'Spalten (z. B. 3)' });
    if (!r) return;
    const rows = clamp(parseInt(r[0]) || 3, 1, 50), cols = clamp(parseInt(r[1]) || 3, 1, 10);
    const tr = '<tr>' + '<td><br></td>'.repeat(cols) + '</tr>';
    restoreRange();
    document.execCommand('insertHTML', false, '<table>' + tr.repeat(rows) + '</table><p><br></p>');
    return;
  }
  if (c === 'row' || c === 'col') {
    const td = cellOfSelection();
    if (!td) { toast('Tippe zuerst in eine Tabellen-Zelle'); return; }
    const row = td.parentNode, table = td.closest('table');
    if (c === 'row') { const nr = row.cloneNode(true); nr.querySelectorAll('td').forEach((x) => (x.innerHTML = '<br>')); row.after(nr); }
    else { const idx = [...row.children].indexOf(td); table.querySelectorAll('tr').forEach((tr) => { const n = document.createElement('td'); n.innerHTML = '<br>'; tr.children[idx].after(n); }); }
    return;
  }
  restoreRange();
  if (c === 'h2') document.execCommand('formatBlock', false, 'h2');
  else if (c === 'check') document.execCommand('insertHTML', false, '<div>☐ </div>');
  else if (c === 'hl') document.execCommand('hiliteColor', false, '#fff176');
  else document.execCommand(c, false, null);
};
// Kästchen abhaken durch Antippen
$('ed-body').addEventListener('click', (e) => {
  const sel = getSelection(); const n = sel.anchorNode;
  if (n && n.nodeType === 3 && sel.anchorOffset <= 1 && /^[☐☑]/.test(n.textContent)) {
    n.textContent = (n.textContent[0] === '☐' ? '☑' : '☐') + n.textContent.slice(1);
  }
});

/* ---- Malen ---- */
const COLORS = ['#111111', '#e53935', '#fb8c00', '#fdd835', '#43a047', '#1e88e5', '#8e24aa', '#ff8fb8', '#ffffff'];
let pctx, pColor = COLORS[0], pSize = 4, pEraser = false, pUndo = [], pBg = null, pEdit = null, pSec = false, drawing = false, last = null;
$('pt-colors').innerHTML = COLORS.map((c, i) => `<button class="swatch${i ? '' : ' on'}" data-col="${c}" style="background:${c}"></button>`).join('');
$('pt-colors').onclick = (e) => {
  const c = e.target.dataset.col; if (!c) return;
  pColor = c; pEraser = false; $('pt-eraser').classList.remove('on');
  document.querySelectorAll('.swatch').forEach((s) => s.classList.toggle('on', s.dataset.col === c));
};
document.querySelectorAll('[data-s]').forEach((b) => (b.onclick = () => {
  pSize = +b.dataset.s; document.querySelectorAll('[data-s]').forEach((x) => x.classList.toggle('on', x === b));
}));
$('pt-eraser').onclick = () => { pEraser = !pEraser; $('pt-eraser').classList.toggle('on', pEraser); };
function paintBase() {
  const c = $('pt-canvas'); pctx.globalCompositeOperation = 'source-over';
  pctx.fillStyle = '#fff'; pctx.fillRect(0, 0, c.width, c.height);
  if (pBg) pctx.drawImage(pBg, 0, 0, c.width, c.height);
}
async function openPaint(bgBlob, editItem, sec) {
  pEdit = editItem; pSec = sec; pUndo = [];
  const c = $('pt-canvas'); pctx = c.getContext('2d');
  pBg = bgBlob ? await loadImage(bgBlob) : null;
  let w = 1080, h = 1440;
  if (pBg) { const s = Math.min(1, 1600 / Math.max(pBg.naturalWidth, pBg.naturalHeight)); w = Math.round(pBg.naturalWidth * s); h = Math.round(pBg.naturalHeight * s); }
  c.width = w; c.height = h;
  paintBase();
  current = { sec, kind: 'drawing' };
  $('paint').hidden = false;
}
function pPos(e) { const c = $('pt-canvas'), r = c.getBoundingClientRect(); return { x: (e.clientX - r.left) * c.width / r.width, y: (e.clientY - r.top) * c.height / r.height, k: c.width / r.width }; }
const cv = $('pt-canvas');
cv.addEventListener('pointerdown', (e) => {
  e.preventDefault(); cv.setPointerCapture(e.pointerId);
  if (pUndo.length >= 8) pUndo.shift();
  pUndo.push(pctx.getImageData(0, 0, cv.width, cv.height));
  drawing = true; last = pPos(e);
  pctx.beginPath(); pctx.arc(last.x, last.y, (pEraser ? pSize * 2 : pSize) * last.k / 2, 0, 7);
  pctx.fillStyle = pEraser ? '#fff' : pColor; pctx.fill();
});
cv.addEventListener('pointermove', (e) => {
  if (!drawing) return; e.preventDefault();
  const p = pPos(e);
  pctx.strokeStyle = pEraser ? '#fff' : pColor; pctx.lineWidth = (pEraser ? pSize * 2 : pSize) * p.k;
  pctx.lineCap = pctx.lineJoin = 'round';
  pctx.beginPath(); pctx.moveTo(last.x, last.y); pctx.lineTo(p.x, p.y); pctx.stroke();
  last = p;
});
['pointerup', 'pointercancel', 'pointerleave'].forEach((ev) => cv.addEventListener(ev, () => (drawing = false)));
$('pt-undo').onclick = () => { const d = pUndo.pop(); if (d) pctx.putImageData(d, 0, 0); };
$('pt-clear').onclick = () => { pUndo.push(pctx.getImageData(0, 0, cv.width, cv.height)); paintBase(); };
let noteDraw = null; // Notiz, in die gerade von Hand gezeichnet wird
$('pt-close').onclick = () => { if (noteDraw) { current = noteDraw; noteDraw = null; $('paint').hidden = true; return; } closeOverlays(); };
$('pt-save').onclick = async () => {
  if (noteDraw) { // Handschrift in die Notiz einfügen
    const s = Math.min(1, 1000 / cv.width); const c2 = document.createElement('canvas'); c2.width = Math.round(cv.width * s); c2.height = Math.round(cv.height * s);
    c2.getContext('2d').drawImage(cv, 0, 0, c2.width, c2.height);
    current = noteDraw; noteDraw = null; $('paint').hidden = true;
    restoreRange();
    document.execCommand('insertHTML', false, `<img class="hand" src="${c2.toDataURL('image/jpeg', 0.82)}" alt="Handschrift"><br>`);
    await saveEditor(); toast('Handschrift eingefügt');
    return;
  }
  const m = mode; mode = pSec ? 'sec' : 'open';
  await saveImage('drawing', cv, cv.width, cv.height, pEdit);
  mode = m; closeOverlays();
  kind = 'drawing'; renderTresor(); toast('Zeichnung gesichert');
};
$('btn-newdraw').onclick = () => openPaint(null, null, mode === 'sec');

/* ---- Code ---- */
$('btn-setpin').onclick = async () => {
  const p1 = $('pin1').value, p2 = $('pin2').value;
  if (!/^\d{6,}$/.test(p1)) return ($('setup-msg').textContent = 'Mindestens 6 Ziffern.');
  if (p1 !== p2) return ($('setup-msg').textContent = 'Die Codes stimmen nicht überein.');
  $('setup-msg').textContent = '';
  const { meta, key } = await makeMeta(p1);
  localStorage.setItem(META_KEY, JSON.stringify(meta));
  vaultKey = key; $('pin1').value = $('pin2').value = '';
  touchIdle(); renderTresor(); toast('Geheimer Bereich angelegt');
};
async function tryUnlock() {
  const now = Date.now();
  if (now < failUntil) { $('lock-msg').textContent = `Bitte ${Math.ceil((failUntil - now) / 1000)} s warten.`; return; }
  const pin = $('pin').value; if (!pin) return;
  $('lock-msg').textContent = '…';
  let key = await keyFromPin(pin, getMeta());
  const pend = (() => { try { return JSON.parse(localStorage.getItem(META_KEY + '.neu') || 'null'); } catch { return null; } })();
  if (pend) { // ein Code-Wechsel wurde unterbrochen: herausfinden, welcher Schlüssel wirklich gilt
    const k2 = await keyFromPin(pin, pend);
    const probe = (await allItems()).find((x) => x.sec && x.main);
    const works = async (k) => { if (!k || !probe) return !!k; try { await unpack(probe.main, k); return true; } catch { return false; } };
    if (await works(k2) && !(key && await works(key))) { localStorage.setItem(META_KEY, JSON.stringify(pend)); key = k2; }
    if (key) localStorage.removeItem(META_KEY + '.neu');
  }
  $('pin').value = '';
  if (!key) { failCount++; failUntil = Date.now() + (failCount >= 3 ? 2 ** (failCount - 2) * 1000 : 0); $('lock-msg').textContent = 'Falscher Code.'; return; }
  failCount = 0; $('lock-msg').textContent = '';
  vaultKey = key; touchIdle(); renderTresor();
}
$('btn-unlock').onclick = tryUnlock;
$('pin').onkeydown = (e) => { if (e.key === 'Enter') tryUnlock(); };
$('btn-lock').onclick = () => { lockVault(); };
$('btn-changepin').onclick = async () => {
  const meta = getMeta(); if (!meta) return toast('Leg zuerst einen geheimen Bereich an.');
  const old = await ask({ title: 'Code ändern', text: 'Gib zuerst deinen jetzigen Code ein.', type: 'password', placeholder: 'Jetziger Code' });
  if (!old) return;
  const oldKey = await keyFromPin(old, meta);
  if (!oldKey) return toast('Der jetzige Code stimmt nicht.');
  const r = await ask({ title: 'Neuer Code', text: 'Mindestens 6 Ziffern. Je länger, desto sicherer. Merk ihn dir gut: ohne Code sind die geheimen Sachen für immer weg.', type: 'password', placeholder: 'Neuer Code', second: 'Neuen Code wiederholen' });
  if (!r) return;
  if (!/^\d{6,}$/.test(r[0])) return toast('Der neue Code braucht mindestens 6 Ziffern.');
  if (r[0] !== r[1]) return toast('Die beiden neuen Codes sind verschieden.');
  toast('Wird umgeschlüsselt … App bitte offen lassen.', 15000);
  try {
    const { meta: nm, key } = await makeMeta(r[0]);
    // Erst alles im Speicher umschlüsseln, dann in EINEM Schritt speichern: bricht etwas ab, bleibt alles beim alten Code
    const todo = [];
    for (const p of (await allItems()).filter((x) => x.sec)) {
      const q = Object.assign({}, p);
      for (const f of ['main', 'thumb', 'note']) if (p[f]) q[f] = await encWith(key, await unpack(p[f], oldKey));
      todo.push(q);
    }
    localStorage.setItem(META_KEY + '.neu', JSON.stringify(nm)); // falls genau jetzt abgebrochen wird, findet das Entsperren den neuen Code trotzdem
    const d = await db();
    await new Promise((res, rej) => { const t = d.transaction('items', 'readwrite'); const st = t.objectStore('items'); todo.forEach((q) => st.put(q)); t.oncomplete = res; t.onerror = () => rej(t.error); t.onabort = () => rej(t.error); });
    localStorage.setItem(META_KEY, JSON.stringify(nm)); localStorage.removeItem(META_KEY + '.neu');
    vaultKey = key; touchIdle();
    toast(`Code geändert. ${todo.length} geheime ${todo.length === 1 ? "Sache" : "Sachen"} neu verschlüsselt.`, 3500);
  } catch {
    localStorage.removeItem(META_KEY + '.neu');
    toast('Hat nicht geklappt. Es gilt weiter dein alter Code.', 4000);
  }
};

/* ---- Backup ---- */
const ser = (p) => (p ? { iv: p.iv ? b64(p.iv) : null, d: b64(p.d) } : null);
const deser = (p) => (p ? (p.iv ? { iv: new Uint8Array(unb64(p.iv)), d: unb64(p.d) } : { d: unb64(p.d) }) : null);
/* Keine Backup-Funktion (Wunsch): Gelöschtes ist immer endgültig weg. */
if (navigator.storage && navigator.storage.persist) navigator.storage.persist().catch(() => {});

/* ---------------- Chatyashhehi (Spaß-KI; optional echte Gratis-KI über Pollinations) ---------------- */
const CHAT_KEY = 'chat67.v1';
let chatLog = [];
try { chatLog = JSON.parse(localStorage.getItem(CHAT_KEY) || '[]'); } catch { chatLog = []; }
const JOKES = [
  'Warum ging das Gehirn zum Arzt? Es hatte zu viele Shorts im Kopf.',
  'Was macht ein Gehirn im Fitnessstudio? Gedanken-Liegestütze.',
  'Ich bin so klein, mein Lieblingsessen ist ein Byte.',
  'Treffen sich zwei Gehirne. Sagt das eine: „Du siehst aber matschig aus.“ Sagt das andere: „Zu viel YouTube.“',
  'Warum sind Fische so schlau? Weil sie in Schulen gehen.',
  'Was ist grün und klopft an die Tür? Ein Klopfsalat.',
  'Wie nennt man einen Bumerang, der nicht zurückkommt? Stock.',
];
let chatMeta = {};
try { chatMeta = JSON.parse(localStorage.getItem('chat67.meta') || '{}'); } catch { chatMeta = {}; }
const saveMeta = () => { try { localStorage.setItem('chat67.meta', JSON.stringify(chatMeta)); } catch { /* egal */ } };
const nm = () => (chatMeta.name ? ', ' + chatMeta.name : '');
const Q_GENERIC = /\?\s*$/;
// 6-7 ist raus: alte Gag-Nachrichten und das alte Abzeichen wegräumen
chatLog = chatLog.filter((m) => !m.big && !/6-7|COMBO/.test(m.t || ''));
// Unsichtbar-Modus (Standard): Chat nur im Arbeitsspeicher, nichts auf dem iPhone gespeichert
if (chatMeta.noSave === undefined) { chatMeta.noSave = true; saveMeta(); }
if (chatMeta.noSave) { chatLog = []; try { localStorage.removeItem(CHAT_KEY); } catch { /* egal */ } }
if (S.badges && S.badges.six) { delete S.badges.six; save(); }
const RULES_CHAT = [
  [/(?:ich hei(?:ß|ss)e|mein name ist|nenn mich)\s+([a-zäöüß-]{2,20})/i, (m) => { chatMeta.name = m[1][0].toUpperCase() + m[1].slice(1); saveMeta(); return `Nice, ${chatMeta.name}! Merk ich mir. Glaub ich.`; }],
  [/wie hei(ß|ss)e ich|wer bin ich/i, () => (chatMeta.name ? `Du bist ${chatMeta.name}! Siehst du, ich merk mir Sachen.` : 'Keine Ahnung! Sag „Ich heiße …“.')],
  [/würfel|wuerfel|dice/i, () => { const n = 1 + Math.floor(Math.random() * 6); return `🎲 Du hast eine ${n} gewürfelt.${n === 6 ? ' Jackpot!' : ''}`; }],
  [/münze|muenze|kopf oder zahl|coin/i, () => `🪙 ${Math.random() < 0.5 ? 'Kopf' : 'Zahl'}!`],
  [/uhrzeit|wie spät|wie spaet/i, () => `Es ist ${new Date().toLocaleTimeString('de-DE', { hour: '2-digit', minute: '2-digit' })} Uhr.`],
  [/welcher tag|datum|heute ist/i, () => `Heute ist ${new Date().toLocaleDateString('de-DE', { weekday: 'long', day: 'numeric', month: 'long' })}.`],
  [/traurig|schlecht drauf|keinen bock|stress/i, () => pick([`Oh nein${nm()}. Geh kurz raus an die frische Luft, das hilft wirklich.`, 'Das wird wieder. Ich glaub an dich!', 'Willst du einen Witz? Schreib „Witz“.'])],
  [/liebe dich|bist toll|bist cool|bester/i, () => pick(['Hör auf, ich werd rot. 😳', 'Du bist auch toll!', 'Ich weiß. 😎'])],
  [/dumm|doof|blöd|bloed|schlecht/i, () => pick(['Ich bin nicht dumm, ich bin nur klein.', 'Selber! 😤', 'Autsch. Meine Kilobytes sind verletzt.'])],
  [/müde|muede|schlafen|gute nacht/i, () => pick([`Gute Nacht${nm()}! Morgen gibt's +50 % fürs Gehirn.`, 'Schlaf ist Gehirn-Futter. Ab ins Bett!'])],
  [/stein.*schere|schere.*papier|schnick/i, () => pick(['✊ Stein!', '✌️ Schere!', '✋ Papier!'])],
  [/^(hi|hallo|hey|moin|servus|yo|na)\b/i, () => pick([`Yo${nm()}! Ich bin Chatyashhehi. Sehr klein, sehr schlau. Naja, eher klein.`, `Hallo${nm()}! Was geht?`, 'Moin! Frag mich was.'])],
  [/gehirn|hirn|prozent|level/i, () => {
    const l = Math.round(S.level);
    return l >= 80 ? `Dein Gehirn ist bei ${l} %. Genie-Modus! 🧠✨` : l >= 50 ? `Dein Gehirn ist bei ${l} %. Geht noch, aber pass auf.` : `Dein Gehirn ist bei ${l} %. Es riecht schon ein bisschen nach Matsch …`;
  }],
  [/wie geht.*(dir|s)|alles gut|was geht/i, () => pick(['Mir geht\'s gut, danke!', 'Gut! Ich bin nur ein paar Kilobyte groß, da hat man keine Sorgen.', 'Läuft. Und bei dir?'])],
  [/youtube|shorts|tiktok|reels/i, () => pick(['YouTube? Dein Gehirn guckt gerade ganz böse.', 'Jede Minute kostet 1 %. Nur so als Erinnerung 👀', 'Wie wär\'s stattdessen mit 10 Liegestützen?'])],
  [/witz|joke|lustig|lach/i, () => pick(JOKES)],
  [/wer bist du|was bist du|dein name|wie heißt du/i, () => 'Ich bin Chatyashhehi, die kleinste KI der Welt. Ich wohne in deiner App. Ich kann Fragen über Wikipedia beantworten, rechnen, würfeln und Bilder malen.'],
  [/danke|thx|merci/i, () => pick(['Gern! 10 Punkte für dich.', 'Kein Ding.', 'Immer wieder gerne.'])],
  [/langweilig|boring|was soll ich machen/i, () => pick(['Geh raus, mach ein Foto für deine Mappe.', 'Mal was in der Mappe! Zeichnen macht schlau.', 'Mach 30 Hampelmänner. Ich zähl mit. Nicht.'])],
  [/hausaufgabe|schule|lernen|mathe/i, () => pick(['Ich bin zu klein für Hausaufgaben. Aber du schaffst das!', 'Lernen macht dein Gehirn stärker als jede Wartezeit.'])],
  [/^\s*[\d\s+\-*/().]+\s*$/, (m, txt) => {
    try {
      if (!/^[\d\s+\-*/().]+$/.test(txt)) throw 0;
      const r = Function('"use strict";return (' + txt + ')')();
      if (!isFinite(r)) return 'Das ist mir zu unendlich.';
      return `${txt.trim()} = ${Math.round(r * 1000) / 1000}`;
    } catch { return 'Rechnen ist nicht so meins.'; }
  }],
  [Q_GENERIC, () => pick(['Gute Frage. Da muss ich passen.', 'Hmm … ja. Oder nein. Ich bin unsicher.', 'Das weiß ich nicht. Ich bin wirklich sehr klein.', 'Frag mich gleich nochmal, mit Internet weiß ich mehr.'])],
];
const FALLBACK = ['Sheesh.', 'No cap?', 'Lowkey interessant.', 'Okay.', 'Interessant. Erzähl mehr.', 'Bruh.', 'Krass.', 'Hm. 🤔', 'Das merke ich mir. Nicht.', 'Ich bin nur eine winzige KI, aber: Respekt.'];
/* Echte Fragen: Wikipedia (kostenlos, ohne Konto). Die Frage geht dabei an de.wikipedia.org. */
const WIKI = 'https://de.wikipedia.org';
const Q_RE = /^(?:was|wer|wo|wann|wie|warum|wieso|weshalb|welche[rsmn]?|erkl[äa]r(?:e)?(?: mir)?|was bedeutet|was hei(?:ß|ss)t|definiere|kennst du|wei(?:ß|ss)t du was)\b/i;
function wikiTopic(q) {
  let t = q.replace(/[?!.]+$/g, '').trim();
  t = t.replace(/^(?:kannst du mir sagen,?\s*|sag mal,?\s*|weißt du,?\s*)/i, '');
  const m = t.match(/^(?:was|wer)\s+(?:ist|sind|war|waren)\s+(?:eigentlich\s+)?(?:(?:ein|eine|einer|der|die|das|den)\s+)?(.+)$/i)
    || t.match(/^(?:was bedeutet|was hei(?:ß|ss)t|erkl[äa]r(?:e)?(?: mir)?|definiere|kennst du)\s+(?:(?:ein|eine|der|die|das|den)\s+)?(.+)$/i)
    || t.match(/^wo\s+(?:liegt|ist|befindet sich)\s+(?:(?:der|die|das)\s+)?(.+)$/i);
  return m ? m[1].trim() : t;
}
async function wikiFetch(url) {
  const ctl = new AbortController(); const tm = setTimeout(() => ctl.abort(), 8000);
  try { const r = await fetch(url, { signal: ctl.signal }); if (!r.ok) throw new Error(r.status); return await r.json(); }
  finally { clearTimeout(tm); }
}
function shortText(x, max = 420) {
  if (x.length <= max) return x;
  const cut = x.slice(0, max); const i = cut.lastIndexOf('. ');
  return (i > 120 ? cut.slice(0, i + 1) : cut + ' …');
}
async function wikiSummary(title) {
  const sum = await wikiFetch(`${WIKI}/api/rest_v1/page/summary/${encodeURIComponent(title.replace(/ /g, '_'))}`);
  return sum && sum.extract && sum.type !== 'disambiguation' ? sum : null;
}
async function askWiki(q) {
  const topic = wikiTopic(q);
  const tried = new Set();
  const tryTitle = async (t) => { if (!t || tried.has(t)) return null; tried.add(t); return wikiSummary(t); };
  // 1. passender Artikeltitel
  const os = await wikiFetch(`${WIKI}/w/api.php?action=opensearch&search=${encodeURIComponent(topic)}&limit=1&namespace=0&format=json&origin=*`);
  let sum = await tryTitle(os && os[1] && os[1][0]);
  // 2. Volltextsuche (hilft bei mehrdeutigen Begriffen)
  if (!sum) {
    const sr = await wikiFetch(`${WIKI}/w/api.php?action=query&list=search&srsearch=${encodeURIComponent(topic)}&srlimit=4&format=json&origin=*`);
    for (const hit of (sr && sr.query && sr.query.search) || []) { sum = await tryTitle(hit.title); if (sum) break; }
  }
  if (!sum) return null;
  const src = (sum.content_urls && sum.content_urls.mobile && sum.content_urls.mobile.page) || `${WIKI}/wiki/${encodeURIComponent(sum.title)}`;
  return { t: shortText(sum.extract), src, srcName: `Quelle: Wikipedia, „${sum.title}“` };
}
/* ---------------- KI: Aus / Schnell (online, gratis) / Privat (auf dem iPhone) ---------------- */
// Schnell: Pollinations, gratis, ohne Konto und ohne Schlüssel. Nachrichten gehen dorthin.
// Privat: kleines Sprachmodell (LFM2 350M) läuft per WebAssembly direkt im Browser. Nichts verlässt das Gerät.
if (chatMeta.ki === true) chatMeta.ki = 'fast';
if (chatMeta.ki === false) chatMeta.ki = 'off';
if (!['off', 'fast', 'private'].includes(chatMeta.ki)) chatMeta.ki = 'fast';
if (chatMeta.coachKi === undefined || !chatMeta.coachKi2) { chatMeta.coachKi = false; chatMeta.coachKi2 = true; saveMeta(); } // spart Gratis-Antworten: standardmäßig aus
saveMeta();
const kiMode = () => chatMeta.ki;
const kiOn = () => chatMeta.ki !== 'off';
const KI_URL = 'https://text.pollinations.ai/openai';
const IMG_URL = 'https://image.pollinations.ai/prompt/';
/* KI-Charakter: alles selbst einstellbar, nichts vorgegeben. Leer = Standard-Chatyashhehi. */
const PERSONA_TPL = [
  ['🧑‍🏫 Erklär-Lehrer', 'Du erklärst alles so einfach wie möglich, mit Beispielen aus dem Alltag, und fragst am Ende, ob es klar ist.'],
  ['😎 Lustiger Kumpel', 'Du bist locker, machst gern Witze und redest wie ein guter Freund.'],
  ['🏴‍☠️ Pirat', 'Du redest wie ein Pirat, mit „Arrr“ und Seemannssprache, bleibst aber hilfsbereit.'],
  ['⚽ Sport-Coach', 'Du bist ein motivierender Sport-Coach: kurze, energische Sätze und konkrete Tipps.'],
  ['📚 Lexikon', 'Du antwortest sachlich und genau wie ein Lexikon, ohne Witze.'],
  ['📖 Geschichtenerzähler', 'Du antwortest gern mit kleinen, spannenden Geschichten.'],
];
function persona() { return Object.assign({ name: '', emoji: '', text: '', len: '', lang: '', temp: 0.7 }, chatMeta.persona || {}); }
function botName() { const p = persona(); return (p.emoji ? p.emoji + ' ' : '') + (p.name.trim() || 'Chatyashhehi'); }
function personaSystem() {
  const p = persona(); if (!p.text.trim() && !p.name.trim() && !p.len && !p.lang.trim()) return '';
  const lenTxt = { kurz: 'Antworte sehr kurz: 1 bis 2 Sätze.', mittel: 'Antworte mittellang: etwa 3 bis 6 Sätze.', lang: 'Antworte ausführlich und gründlich.' }[p.len] || '';
  return [
    `Dein Name ist ${p.name.trim() || 'Chatyashhehi'}.`,
    p.text.trim(),
    lenTxt,
    p.lang.trim() ? `Antworte auf ${p.lang.trim()}.` : 'Antworte in der Sprache, in der man dir schreibt.',
    'Bleib jugendfrei. Wenn du etwas nicht sicher weißt, sag es ehrlich.', // fest eingebaut, steht so auch in den Einstellungen
  ].filter(Boolean).join(' ');
}
function kiSystem(short) {
  const ps = personaSystem(); if (ps) return ps;
  const l = Math.round(S.level);
  const base = [
    'Du bist Chatyashhehi, eine kleine, witzige Chat-KI in einer privaten iPhone-App eines Jugendlichen.',
    'Antworte immer auf Deutsch, locker und freundlich, kurz: meistens 1 bis 4 Sätze.',
    'Beantworte echte Fragen richtig. Wenn du etwas nicht sicher weißt, sag ehrlich, dass du unsicher bist, statt etwas zu erfinden.',
    'Bleib jugendfrei. Frag nie nach persönlichen Daten.',
  ];
  if (short) return base.join(' ');
  return base.concat([
    'Ein bisschen Jugendsprache ist okay (z. B. „no cap“, „lowkey“), aber nicht übertreiben.',
    'Bei ernsten Sorgen (z. B. jemandem geht es richtig schlecht) sei lieb und ermutige, mit einer Vertrauensperson zu reden.',
    `Die App hat ein Gehirn-Maskottchen, das gerade bei ${l} % ist. Jede Minute in YouTube oder Spielen kostet 1 %, jeder neue Tag bringt +50 %.`,
    'Wenn jemand ein Bild will, sag: einfach „Bild von …“ schreiben.',
  ]).join(' ');
}
function kiHistory(max = 10, maxChars = 6000) {
  const msgs = []; let chars = 0;
  for (let i = chatLog.length - 1; i >= 0 && msgs.length < max; i--) {
    const m = chatLog[i]; if (!m || !m.t || m.img) continue;
    chars += m.t.length; if (chars > maxChars) break;
    msgs.unshift({ role: m.me ? 'user' : 'assistant', content: m.t });
  }
  while (msgs.length && msgs[0].role !== 'user') msgs.shift();
  return msgs;
}
function kiClean(t) {
  t = String(t || '').trim();
  // Gratis-Antworten haben manchmal einen Werbe-Anhang: abschneiden
  const ad = t.search(/\n\s*(?:-{3,}|\*{3,})?\s*\n?[^\n]*(?:🌸\s*Ad|Sponsor|Powered by Pollinations)/i);
  if (ad > 0) t = t.slice(0, ad).trim();
  return t.replace(/\*\*(.+?)\*\*/g, '$1').replace(/^#+\s*/gm, '');
}
/* Gratis-Takt: Der kostenlose Dienst erlaubt pro Internet-Anschluss nur EINE Anfrage gleichzeitig, mindestens 45 Sekunden
   auseinander (Text und Bilder getrennt), Text höchstens 100 Antworten am Tag. Darum stellt die App alles in eine Warteschlange
   und zeigt die Wartezeit an, statt Fehler zu bekommen. */
const KI_GAP = +localStorage.getItem('ki.testgap') || 47000; // nur für Tests änderbar
const KI_SLOT_KEY = 'ki.slots';
function kiSlots() { try { return JSON.parse(localStorage.getItem(KI_SLOT_KEY) || '{}'); } catch { return {}; } }
function kiMark(kind, at, count) { const s = kiSlots(); if (at) s[kind] = at; if (count) { const d = new Date().toISOString().slice(0, 10); if (s.day !== d) { s.day = d; s.n = 0; } s.n = (s.n || 0) + 1; } try { localStorage.setItem(KI_SLOT_KEY, JSON.stringify(s)); } catch { /* egal */ } }
function kiLeft(kind) { return Math.max(0, (kiSlots()[kind] || 0) + KI_GAP - Date.now()); }
function kiTodayCount() { const s = kiSlots(); return s.day === new Date().toISOString().slice(0, 10) ? (s.n || 0) : 0; }
const kiChain = { text: Promise.resolve(), img: Promise.resolve() };
let kiWaiting = { text: 0, img: 0 };
function kiTurn(kind, fn, onWait) { // fn(): Promise<Response>; wartet auf den freien Platz, wiederholt bei 402/429 bis zu 2-mal
  const run = async () => {
    for (let tries = 0; ; tries++) {
      for (let left = kiLeft(kind); left > 0; left = kiLeft(kind)) { if (onWait) onWait(Math.ceil(left / 1000)); await sleep(Math.min(1000, left)); }
      kiMark(kind, Date.now());
      const r = await fn();
      if ((r.status === 402 || r.status === 429) && tries < 2) {
        const ra = parseInt(r.headers.get('Retry-After'), 10);
        kiMark(kind, Date.now() - KI_GAP + (ra > 0 ? Math.min(ra, 600) * 1000 + 1500 : KI_GAP));
        continue;
      }
      if (r.ok && kind === 'text') kiMark(kind, 0, true);
      return r;
    }
  };
  kiWaiting[kind]++;
  const p = kiChain[kind].then(run, run);
  kiChain[kind] = p.then(() => {}, () => {}).finally(() => { kiWaiting[kind]--; });
  return p;
}
async function kiFetch(body, ms = 30000, onWait) {
  return kiTurn('text', async () => {
    const ctl = new AbortController(); const tm = setTimeout(() => ctl.abort(), ms);
    try { return await fetch(KI_URL, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body), signal: ctl.signal }); }
    finally { clearTimeout(tm); }
  }, onWait);
}
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
async function fastKI(messages, onWait, opts = {}) {
  if (opts.noQueue && (kiLeft('text') > 0 || kiWaiting.text > 0)) throw new Error('KI belegt'); // z. B. Coach: nicht drängeln
  const ms = opts.ms || 60000;
  // Der Gratis-Dienst nimmt höchstens etwa 16.000 Zeichen: zu lange Verläufe vorne kürzen
  let msgs = messages.slice();
  while (msgs.length > 2 && JSON.stringify(msgs).length > 15000) msgs.splice(1, 1);
  const body = { model: 'openai-fast', messages: msgs, private: true };
  const r = await kiFetch(body, ms, onWait);
  if (r.status === 413) throw new Error('KI zu lang');
  if (r.status === 402 || r.status === 429) throw new Error('KI Limit');
  if (!r.ok) throw new Error('KI ' + r.status);
  const raw = await r.text(); let t = raw, finish = '';
  try { const j = JSON.parse(raw); const m = j.choices && j.choices[0] && j.choices[0].message; t = (m && m.content) || j.content || j.text || ''; finish = (j.choices && j.choices[0] && j.choices[0].finish_reason) || ''; } catch { /* reiner Text */ }
  if (!opts.raw) t = kiClean(t);
  if (!t || !String(t).trim()) throw new Error('KI leer');
  return opts.full ? { t: String(t), finish } : t;
}
/* Bilder: gleiche Regeln, eigener Takt. Holt das Bild als Datei, damit ein Wartehinweis nicht als „Bild“ angezeigt wird. */
const imgBlobs = new Map();
async function imgFetch(url, onWait) {
  if (imgBlobs.has(url)) return imgBlobs.get(url);
  const r = await kiTurn('img', () => fetch(url), onWait);
  if (!r.ok) throw new Error('Bild ' + r.status);
  const b = await r.blob(); if (!/^image\//.test(b.type || 'image/jpeg')) throw new Error('kein Bild');
  const u = URL.createObjectURL(b); const o = { blob: b, url: u };
  imgBlobs.set(url, o); if (imgBlobs.size > 40) { const k = imgBlobs.keys().next().value; URL.revokeObjectURL(imgBlobs.get(k).url); imgBlobs.delete(k); }
  return o;
}
function kiWaitText(sec) { return `Gratis-KI ist im Takt: noch ${sec} s …`; }
async function askKI() {
  const t = await fastKI([{ role: 'system', content: kiSystem() }, ...kiHistory()], (sec) => ($('chat-status').textContent = kiWaitText(sec)));
  return { t: t.length > 1500 ? shortText(t, 1500) : t, tag: 'Schnelle KI · kann sich irren' };
}

/* Privat-KI (wllama). Wird nur geladen, wenn man es in den Einstellungen will. */
const PK_MODELS = {
  mini: { name: 'Mini', mb: 105, url: 'https://huggingface.co/bartowski/SmolLM2-135M-Instruct-GGUF/resolve/main/SmolLM2-135M-Instruct-Q4_K_M.gguf', note: 'Sehr klein, aber kann fast nur Englisch. Auf Deutsch kommt oft Quatsch.' },
  klein: { name: 'Klein', mb: 183, url: 'https://huggingface.co/unsloth/gemma-3-270m-it-GGUF/resolve/main/gemma-3-270m-it-UD-IQ2_M.gguf', note: 'Versteht Deutsch, ist aber stark zusammengedrückt und macht dadurch mehr Fehler.' },
  normal: { name: 'Normal', mb: 220, url: 'https://huggingface.co/LiquidAI/LFM2-350M-GGUF/resolve/main/LFM2-350M-Q4_0.gguf', note: 'Kann ordentlich Deutsch und ist recht flott.' },
  gross: { name: 'Groß', mb: 446, url: 'https://huggingface.co/LiquidAI/LFM2-700M-GGUF/resolve/main/LFM2-700M-Q4_0.gguf', note: 'Deutlich schlauer als Normal, aber etwa halb so schnell. Sollte auf dem iPhone XS laufen. Empfohlen, wenn du WLAN hast.' },
  riesig: { name: 'Riesig', mb: 696, url: 'https://huggingface.co/LiquidAI/LFM2-1.2B-GGUF/resolve/main/LFM2-1.2B-Q4_0.gguf', note: 'Am schlauesten, aber sehr langsam (ein paar Wörter pro Sekunde) und kann auf dem iPhone XS wegen zu wenig Speicher abstürzen. Ausprobieren auf eigenes Risiko.' },
};
const PK_SAMPLING = { min_p: 0.1, repeat_penalty: 1.05 }; // von Liquid AI für LFM2 empfohlen, weniger Wiederholungen
if (!PK_MODELS[chatMeta.pkModel]) { chatMeta.pkModel = 'normal'; saveMeta(); }
const pkModel = () => PK_MODELS[chatMeta.pkModel];
// Die KI-Bibliothek (wllama, MIT) liegt in der App selbst: kein fremder Server außer einmal Hugging Face für das Modell.
const WL_DIR = new URL('wllama/', location.href).href;
let wl = null, wlLoading = null, loadsStale = false;
// iOS hält Downloads an, wenn man die App verlässt: ein angefangenes Laden danach neu starten statt ewig zu warten
document.addEventListener('visibilitychange', () => { if (document.hidden && (wlLoading || (typeof wvLoading !== 'undefined' && wvLoading))) loadsStale = true; });
async function pkLoad(onProg) {
  if (wl) return wl;
  if (wlLoading && loadsStale) { wlLoading = null; loadsStale = false; }
  if (wlLoading) return wlLoading;
  wlLoading = (async () => {
    const { Wllama } = await import(WL_DIR + 'index.js');
    const w = new Wllama({ default: WL_DIR + 'wllama.wasm' }, { suppressNativeLog: true });
    w.setCompat({ wasm: WL_DIR + 'compat.wasm' }); // Safari/iPhone braucht die Compat-Version
    // Direkter Link: liegt das Modell schon im Speicher, wird gar nichts mehr geladen
    await w.loadModelFromUrl(pkModel().url, {
      n_ctx: 2048,
      progressCallback: ({ loaded, total }) => { if (onProg && total) onProg(loaded / total); },
    });
    wl = w; chatMeta.pk = true; saveMeta();
    return w;
  })();
  try { return await wlLoading; } finally { wlLoading = null; }
}
async function askPrivate(onPart) {
  if (!chatMeta.pk && !wl) throw new Error('nicht geladen');
  $('chat-status').textContent = wl ? 'Privat-KI denkt …' : 'Privat-KI startet …';
  const w = await pkLoad();
  $('chat-status').textContent = 'Privat-KI denkt …';
  const messages = [{ role: 'system', content: kiSystem(true) }, ...kiHistory(6, 2500)];
  const pp = persona();
  const it = await w.createChatCompletion({ messages, max_tokens: { kurz: 120, mittel: 260, lang: 600 }[pp.len] || 220, temperature: clamp(+pp.temp || 0.7, 0, 1.5), ...PK_SAMPLING, stream: true });
  let t = '';
  for await (const ch of it) {
    const d = ch && ch.choices && ch.choices[0] && ch.choices[0].delta;
    if (d && d.content) { t += d.content; if (onPart) onPart(t); }
  }
  t = kiClean(t);
  if (!t) throw new Error('leer');
  return { t, tag: 'Privat-KI · nur auf dem iPhone · kann sich irren' };
}
async function pkDelete() {
  try { if (wl) { await wl.exit(); } } catch { /* egal */ }
  wl = null;
  try {
    const root = await navigator.storage.getDirectory();
    for await (const [name] of root.entries()) { if (/gguf|wllama|cache/i.test(name)) await root.removeEntry(name, { recursive: true }); }
  } catch { /* kein OPFS */ }
  try { for (const k of await caches.keys()) if (/wllama/i.test(k)) await caches.delete(k); } catch { /* egal */ }
  chatMeta.pk = false; saveMeta();
}

/* Bilder malen (online, über Pollinations) */
const IMG_RES = [
  /\b(?:bild|foto|zeichnung)\s+(?:von|vom|mit|über)\s+(.{2,})$/i,
  /^(?:bild|foto)\s*:\s*(.{2,})$/i,
  /^(?:male?|zeichne)\s+(?:mir\s+)?(?:bitte\s+)?(?!sehen|schauen|gucken|gucke|kurz|wieder|ehrlich|so\b)(.{2,})$/i,
];
function imageAsk(txt) {
  for (const re of IMG_RES) { const m = txt.trim().match(re); if (m) return m[1].replace(/[?!.]+$/, '').replace(/^(?:ein(?:e|em|en|er)?|der|die|das|dem|den)\s+/i, '').trim(); }
  return null;
}
function imageReply(what) {
  if (kiMode() !== 'fast') return { t: 'Bilder malen geht nur mit der schnellen KI, weil das online passiert. Stell sie unter Einstellungen › KI von Chatyashhehi auf „Schnell“.' };
  const seed = Math.floor(Math.random() * 1e6);
  const url = `${IMG_URL}${encodeURIComponent(what)}?width=768&height=768&seed=${seed}&nologo=true&private=true&safe=true`;
  return { t: `„${what}“ 🎨`, img: url, tag: 'Bild-KI · online erzeugt' };
}
async function saveChatImage(url, btn) {
  const fid = await pickFolder('In welche Mappe?', btn); if (!fid) return;
  forceFolder = fid;
  btn.disabled = true; btn.textContent = 'Speichere …';
  const prev = mode;
  try {
    const c = imgBlobs.get(url); let blob = c && c.blob;
    if (!blob) { const r = await fetch(url); if (!r.ok) throw new Error(r.status); blob = await r.blob(); }
    const img = await loadImage(blob);
    mode = 'open';
    await saveImage('photo', img, img.naturalWidth, img.naturalHeight);
    btn.textContent = `In „${folderName(fid)}“ gespeichert ✓`;
  } catch { btn.disabled = false; btn.textContent = 'Speichern ging nicht. Nochmal?'; }
  finally { mode = prev; forceFolder = null; }
}

// Mit echter KI bleiben nur die Spiele/Gags lokal (Name, Würfel, Münze, Uhrzeit, Datum, Schnick, Rechnen)
const KI_LOCAL = ['ich hei', 'wie hei', 'würfel', 'münze', 'uhrzeit', 'welcher tag', 'stein.*schere', '[\\d\\s'];
// In der Claude-Vorschau sperrt der Browser alle Verbindungen nach außen. Dort: KI, Wikipedia und Bilder aus.
const PREVIEW = !/(^|\.)github\.io$|^localhost$|^127\.0\.0\.1$/.test(location.hostname);
const kiActive = () => !PREVIEW && kiOn();
const NOTE_PREVIEW = 'Das ist nur die Vorschau. Hier sind KI, Wikipedia und Bilder aus. Auf dem iPhone-Link geht alles.';
/* Rechnen: immer offline, auch mitten im Satz („was ist 12+3“, „wie viel ist 7x8“, „(2+3)*4“) */
function mathAnswer(txt) {
  let x = txt.toLowerCase()
    .replace(/(\d)\s*(?:x|×|mal)\s*(?=[\d(])/g, '$1*').replace(/(\d)\s*(?:÷|:|geteilt durch|durch)\s*(?=[\d(])/g, '$1/')
    .replace(/(\d)\s*plus\s*(?=[\d(])/g, '$1+').replace(/(\d)\s*minus\s*(?=[\d(])/g, '$1-')
    .replace(/(\d)\s*(?:\^|hoch)\s*(?=[\d(])/g, '$1**').replace(/(\d),(\d)/g, '$1.$2');
  const cands = x.match(/[\d\s+\-*/().]+/g) || [];
  let expr = cands.map((c) => c.trim()).filter((c) => /\d/.test(c) && /\d\s*\)*\s*(?:\*\*|[-+*/])\s*\(*\s*-?\d/.test(c)).sort((a, b) => b.length - a.length)[0];
  if (!expr) return null;
  expr = expr.replace(/^[^\d(-]+|[^\d)]+$/g, '');
  if (!/^[\d\s+\-*/().]+$/.test(expr) || expr.length > 120) return null;
  let r;
  try { r = Function('"use strict";return (' + expr + ')')(); } catch { return { t: 'Die Rechnung verstehe ich nicht ganz. Schreib sie z. B. so: 12 + 3 * 4' }; }
  if (typeof r !== 'number' || Number.isNaN(r)) return { t: 'Die Rechnung verstehe ich nicht ganz. Schreib sie z. B. so: 12 + 3 * 4' };
  if (!isFinite(r)) return { t: 'Das ist mir zu unendlich. (Durch 0 teilen geht nicht.)' };
  const show = (n) => (Math.abs(n) >= 1e15 || (Math.abs(n) < 1e-6 && n !== 0) ? n.toExponential(4) : (Math.round(n * 1e6) / 1e6).toLocaleString('de-DE', { maximumFractionDigits: 6 }));
  const pretty = expr.replace(/\*\*/g, '^').replace(/\*/g, '·').replace(/\s+/g, ' ').replace(/\s*([-+·/^])\s*/g, ' $1 ').replace(/(\d)\.(\d)/g, '$1,$2').trim();
  return { t: `${pretty} = ${show(r)}` + (Math.random() < 0.15 ? ' 🧮' : '') };
}
const GAME_RE = /^(?:kannst du\s+(?:mir\s+)?)?(?:bitte\s+)?(?:mach|mache|bau|baue|erstell|erstelle|programmier|programmiere|code|coden?)\s+(?:mir\s+)?(?:bitte\s+)?(?:ein(?:e|en)?\s+)?(?:[\wäöüß-]+\s+){0,3}?(?:[\wäöüß-]*(?:spiel|game|quiz|rechner)|app)\b/i;
async function chatReply(txt, onPart) {
  const pdfT = pdfAsk(txt);
  if (pdfT) return pdfReply(pdfT);
  const vid = videoAsk(txt);
  if (vid) return videoReply(vid);
  { const g = txt.match(GAME_RE); if (g) return { t: 'Spiele und kleine Apps baue ich in der Werkstatt. Tipp auf den Knopf, dann fange ich dort direkt an.', ws: txt.trim() }; }
  const pic = imageAsk(txt);
  if (pic) return PREVIEW ? { t: 'Bilder malen geht hier in der Vorschau nicht, nur auf dem iPhone-Link.' } : imageReply(pic);
  { const ma = mathAnswer(txt); if (ma) return ma; }
  for (const [re, fn] of RULES_CHAT) {
    if (re === Q_GENERIC) break; // allgemeine Fragen zuerst bei KI/Wikipedia versuchen
    if (kiActive() && !KI_LOCAL.some((k) => re.source.includes(k))) continue;
    if (kiActive() && personaSystem() && re.source.includes('wer bist du')) continue; // eigener Charakter stellt sich selbst vor
    const m = txt.match(re); if (m) { const r = fn(m, txt); return typeof r === 'string' ? { t: r } : r; }
  }
  const offline = navigator.onLine === false;
  const looksLikeQ = Q_RE.test(txt) || /\?\s*$/.test(txt);
  const isQ = looksLikeQ && txt.replace(/[^a-zäöüß]/gi, '').length >= 3;
  if (PREVIEW) {
    if (isQ) return { t: 'Gute Frage! ' + NOTE_PREVIEW };
    return { t: pick(FALLBACK) };
  }
  let kiFail = false;
  if (kiMode() === 'fast' && !offline) {
    try { return await askKI(); } catch { kiFail = true; }
  } else if (kiMode() === 'private') {
    try { return await askPrivate(onPart); }
    catch (e) {
      if (!chatMeta.pk && !wl) return { t: `Die Privat-KI (${pkModel().name}) ist noch nicht geladen. Das geht unter Einstellungen › KI von Chatyashhehi › „${pkModel().name} laden“.` };
      const why = shortText(String((e && e.message) || e || 'unbekannt'), 120); logErr('Privat-KI ' + pkModel().name + ': ' + why, 'Privat-KI');
      return { t: `Die Privat-KI (${pkModel().name}) hat gerade nicht geklappt (${why}). Vielleicht ist zu wenig Speicher frei: Schließ andere Apps und versuch es nochmal. Wenn es immer wieder passiert, wechsle unter Einstellungen › KI auf „Normal“.` };
    }
  }
  if (offline) return { t: 'Du bist gerade offline 📴 Ohne Internet kann ich nur Spaß: Würfel, Münze, Witze, Rechnen.' };
  if (isQ || kiFail) {
    try {
      const w = isQ ? await askWiki(txt) : null;
      if (w) { if (kiFail) w.tag = 'Die KI macht gerade Pause, darum Wikipedia'; return w; }
    } catch { /* gleich unten */ }
    if (kiFail) { // dann eben die kleine Offline-Version, wenn sie etwas Passendes weiß
      for (const [re, fn] of RULES_CHAT) {
        if (re === Q_GENERIC) break;
        const m = txt.match(re); if (m) { const r = fn(m, txt); return Object.assign(typeof r === 'string' ? { t: r } : r, { tag: 'Die KI macht gerade Pause' }); }
      }
      if (!isQ) return { t: pick(FALLBACK), tag: 'Die KI macht gerade Pause' };
    }
    if (kiFail) return { t: 'Die KI macht gerade kurz Pause 😴 Der Gratis-Dienst ist manchmal überlastet. Probier es in einer Minute nochmal.' };
    if (isQ) return { t: 'Dazu hab ich nichts gefunden. Frag es anders, z. B. „Was ist ein Vulkan?“' };
  }
  for (const [re, fn] of RULES_CHAT) { const m = txt.match(re); if (m && re === Q_GENERIC) return { t: fn(m, txt) }; }
  return { t: pick(FALLBACK) };
}
function saveChat() {
  chatLog = chatLog.slice(-60);
  try { if (chatMeta.noSave) localStorage.removeItem(CHAT_KEY); else localStorage.setItem(CHAT_KEY, JSON.stringify(chatLog)); } catch { /* egal */ }
}
// Unsichtbar-Modus: wer die App länger als 1 Minute verlässt, kommt zu einem leeren Chat zurück
let chatHiddenAt = 0;
document.addEventListener('visibilitychange', () => {
  if (document.hidden) { chatHiddenAt = Date.now(); return; }
  if (chatMeta.noSave && chatHiddenAt && Date.now() - chatHiddenAt > 60 * 1000 && !chatBusy) { chatLog = []; if (!$('view-chat').hidden) renderChat(); }
});
function bubble(m) {
  const d = document.createElement('div');
  d.className = 'msg-b ' + (m.me ? 'me' : 'bot') + (m.big ? ' big' : '') + (m.img || m.anim ? ' pic' : '');
  if (m.anim) {
    const fr = document.createElement('iframe'); fr.className = 'anim'; fr.setAttribute('sandbox', 'allow-scripts'); fr.setAttribute('referrerpolicy', 'no-referrer'); fr.title = m.t;
    fr.srcdoc = sandboxDoc(m.anim);
    const cap = document.createElement('div'); cap.className = 'cap'; cap.textContent = m.t;
    const row = document.createElement('div'); row.className = 'anim-row';
    const mk = (txt, fn) => { const b = document.createElement('button'); b.type = 'button'; b.className = 'pic-save'; b.textContent = txt; b.onclick = fn; row.appendChild(b); return b; };
    mk(m.say ? '🔊 Abspielen' : 'Nochmal', () => { fr.srcdoc = sandboxDoc(m.anim); if (m.say) speak(m.say); });
    mk('Vollbild', () => { $('code-frame-full').srcdoc = sandboxDoc(m.anim); $('code-overlay').hidden = false; if (m.say) speak(m.say); });
    const sv = mk('Speichern', () => {
      const list = codeSaved(); list.unshift({ id: newId(), title: '🎬 ' + m.t.replace(/[„“🎬]/g, '').trim(), html: m.anim, t: Date.now() });
      try { localStorage.setItem(CODE_KEY, JSON.stringify(list.slice(0, 20))); sv.textContent = 'Gespeichert ✓'; sv.disabled = true; } catch { toast('Speicher ist voll'); }
    });
    d.append(fr, cap, row);
  } else if (m.img) {
    const im = document.createElement('img'); im.className = 'loading'; im.alt = m.t;
    im.onload = () => im.classList.remove('loading');
    imgFetch(m.img, (sec) => { cap.textContent = `${m.t} · Gratis-Bilder gibt es nur alle 45 s: noch ${sec} s`; })
      .then((o) => { im.src = o.url; cap.textContent = m.t; }, () => im.onerror());
    im.onerror = () => { im.remove(); cap.textContent = 'Das Bild kam gerade nicht an. Der Gratis-Dienst ist vielleicht überlastet, versuch es gleich nochmal.'; sv.remove(); };
    const cap = document.createElement('div'); cap.className = 'cap'; cap.textContent = m.t;
    const sv = document.createElement('button'); sv.type = 'button'; sv.className = 'pic-save'; sv.textContent = 'In Mappe speichern';
    sv.onclick = () => saveChatImage(m.img, sv);
    d.append(im, cap, sv);
  } else d.textContent = m.t;
  if (!m.me && m.t && !m.anim && !m.img && 'speechSynthesis' in window) {
    const sp = document.createElement('button'); sp.type = 'button'; sp.className = 'say-btn'; sp.setAttribute('aria-label', 'Vorlesen'); sp.textContent = '🔊';
    sp.onclick = () => speak(m.t); d.appendChild(sp);
    if (m.t.length > 60 && navigator.clipboard) {
      const cp = document.createElement('button'); cp.type = 'button'; cp.className = 'say-btn'; cp.setAttribute('aria-label', 'Kopieren'); cp.textContent = '📋';
      cp.onclick = () => navigator.clipboard.writeText(m.t).then(() => toast('Kopiert'), () => toast('Kopieren ging nicht')); d.appendChild(cp);
    }
  }
  if (m.note) {
    const row = document.createElement('div'); row.className = 'anim-row';
    const ob = document.createElement('button'); ob.type = 'button'; ob.className = 'pic-save'; ob.textContent = 'Bearbeiten';
    ob.onclick = async () => { if (!(await getItem(m.note))) { toast('Die Notiz gibt es nicht mehr.'); return; } location.hash = '#tresor'; mode = 'open'; kind = 'note'; await openEditor(m.note); };
    const pb = document.createElement('button'); pb.type = 'button'; pb.className = 'pic-save'; pb.textContent = 'Als PDF teilen';
    pb.onclick = async () => { const it = await getItem(m.note); if (!it) { toast('Die Notiz gibt es nicht mehr.'); return; } const n = JSON.parse(await unpackText(it.main)); const box = document.createElement('div'); box.innerHTML = n.html; notePdf(n.title || 'Notiz', box); };
    row.append(ob, pb); d.appendChild(row);
  }
  if (m.ws) {
    const row = document.createElement('div'); row.className = 'anim-row';
    const b = document.createElement('button'); b.type = 'button'; b.className = 'pic-save'; b.textContent = '🧪 In der Werkstatt bauen';
    b.onclick = () => { openWorkshop(null); wsAsk(m.ws); };
    row.appendChild(b); d.appendChild(row);
  }
  if (m.tag) { const g = document.createElement('span'); g.className = 'src'; g.textContent = m.tag; d.appendChild(g); }
  if (m.src) { const a = document.createElement('a'); a.href = m.src; a.target = '_blank'; a.rel = 'noopener'; a.className = 'src'; a.textContent = m.srcName || 'Quelle'; d.appendChild(a); }
  return d;
}
function renderChat() {
  const log = $('chat-log'); log.innerHTML = '';
  if (!chatLog.length && personaSystem()) chatLog.push({ t: `Hi, ich bin ${botName()}. Frag mich was!` });
  if (!chatLog.length) chatLog.push({ t: 'Hi, ich bin Chatyashhehi 🤏 Frag mich was, z. B. „Was ist ein Vulkan?“, schreib „Bild von einem Hund mit Sonnenbrille“, „Video von einem Raumschiff“ oder „PDF über Vulkane“.' });
  chatLog.forEach((m) => log.appendChild(bubble(m)));
  if (PREVIEW) { const n = document.createElement('div'); n.className = 'chat-note'; n.textContent = NOTE_PREVIEW; log.appendChild(n); }
  log.scrollTop = log.scrollHeight;
  chatSugg(null);
  chatStatus();
}
const SUGG_START = ['Bild von einer Katze im Weltall', 'Video von einem Raumschiff', 'PDF über Vulkane', 'Mach ein Asteroidenspiel', 'Erzähl einen Witz', 'Wie geht\'s meinem Gehirn?', 'Würfel', 'Schnick Schnack Schnuck', '12 x 8'];
const SUGG_KI = ['Erklär das einfacher', 'Erzähl mehr darüber', 'Stell mir 3 Quizfragen dazu', 'Fass es in einem Satz zusammen'];
function chatSugg(r) { // nach einer KI-Antwort: passende Nachfragen, sonst die Start-Ideen
  const ki = r && !r.me && !r.img && !r.anim && !r.ws && /KI/.test(r.tag || '') && !/Pause/.test(r.tag || '');
  $('chat-sugg').innerHTML = (ki ? SUGG_KI.concat(['Neues Thema']) : SUGG_START).map((x) => `<button type="button">${esc(x)}</button>`).join('');
  $('chat-sugg').scrollLeft = 0;
}
let chatBusy = false;
function sendChat(txt) {
  txt = txt.trim(); if (!txt || chatBusy) return;
  chatBusy = true;
  chatLog.push({ t: txt, me: true }); saveChat();
  S.fun = S.fun || {}; S.fun.msgs = (S.fun.msgs || 0) + 1; save();
  const log = $('chat-log'); log.appendChild(bubble({ t: txt, me: true }));
  const typing = document.createElement('div'); typing.className = 'msg-b bot typing'; typing.innerHTML = '<span></span><span></span><span></span>';
  log.appendChild(typing); log.scrollTop = log.scrollHeight;
  $('chat-status').textContent = 'schreibt …';
  const started = Date.now();
  const onPart = (t) => { typing.className = 'msg-b bot typing live'; typing.textContent = t; log.scrollTop = log.scrollHeight; };
  chatReply(txt, onPart).catch(() => ({ t: pick(FALLBACK) })).then((r) => setTimeout(() => {
    typing.remove(); chatStatus(); chatBusy = false;
    chatLog.push(r); saveChat(); log.appendChild(bubble(r)); log.scrollTop = log.scrollHeight;
    chatSugg(r);
    if (chatSavedId) getItem(chatSavedId).then((it) => { if (it && (!it.sec || vaultKey)) storeChat(it); }).catch(() => {});
    if (voiceCfg().auto) speak(r.say || (r.anim || r.img ? '' : r.t));
  }, Math.max(0, (600 + Math.random() * 500) - (Date.now() - started))));
}
$('chat-form').onsubmit = (e) => { e.preventDefault(); voiceUnlock(); if (chatBusy) return; sendChat($('chat-in').value); $('chat-in').value = ''; };
$('chat-sugg').onclick = (e) => { const b = e.target.closest('button'); if (!b) return; if (b.textContent === 'Neues Thema') { chatSugg(null); $('chat-in').focus(); return; } sendChat(b.textContent); };
function chatStatus() {
  $('chat-status').textContent = PREVIEW ? 'Vorschau · KI aus' : { off: 'online · sehr klein', fast: `schnelle KI · heute ${kiTodayCount()} von 100 Gratis-Antworten`, private: 'Privat-KI · nur auf dem iPhone' }[kiMode()];
}
/* Einstellungen der KI */
const KI_DESC = {
  off: '<b>Aus.</b> Nur Spaß-Antworten und Wikipedia. Nichts geht an eine KI.',
  fast: '<b>Schnell und schlauer.</b> Gratis über den freien Dienst Pollinations, ohne Konto. Deine Nachrichten gehen dorthin, also nichts Privates schreiben. Kann mal langsam oder weg sein. Bilder malen geht nur hier.',
  private: '<b>Privat.</b> Eine kleine KI läuft direkt auf deinem iPhone. Deine Nachrichten verlassen nie das Gerät, auch Coach, Wikipedia und Bilder bleiben aus. Nur einmal wird das Modell (105 bis 696 MB, je nach Größe, am besten im WLAN) von Hugging Face geladen, danach geht es sogar ohne Internet. Sie ist langsamer und deutlich weniger schlau. Experiment: ob dein iPhone genug Speicher hat, kann ich nicht garantieren.',
};
let pkWant = null;
function renderKiSettings() {
  document.querySelectorAll('#ki-mode button').forEach((b) => b.classList.toggle('on', b.dataset.m === kiMode()));
  $('ki-desc').innerHTML = (PREVIEW ? '<b>Vorschau:</b> hier ist jede KI aus, auf dem iPhone-Link geht sie.<br>' : '') + KI_DESC[kiMode()];
  $('pk-box').hidden = kiMode() !== 'private';
  const has = !!(chatMeta.pk || wl), M = pkModel();
  if (!has || !PK_MODELS[pkWant]) pkWant = chatMeta.pkModel;
  const W = PK_MODELS[pkWant], sw = has && pkWant !== chatMeta.pkModel;
  $('pk-load').hidden = has && !sw; $('pk-del').hidden = !has;
  $('pk-pick').hidden = false;
  document.querySelectorAll('#pk-size button').forEach((b) => b.classList.toggle('on', b.dataset.s === pkWant));
  $('pk-note').textContent = `${W.name}: ca. ${W.mb} MB. ${W.note}` + (sw ? ` Gerade geladen ist ${M.name}; beim Wechseln wird ${M.name} gelöscht.` : '');
  if (!$('pk-load').disabled) $('pk-load').textContent = sw ? `Zu ${W.name} wechseln (lädt ca. ${W.mb} MB)` : `${W.name} laden (ca. ${W.mb} MB)`;
  $('pk-state').textContent = wl ? `${M.name} · bereit` : chatMeta.pk ? `${M.name} · geladen` : 'nicht geladen';
  $('set-nosave').checked = !!chatMeta.noSave;
  $('set-coachki').checked = !!chatMeta.coachKi && kiMode() === 'fast'; $('set-coachki').disabled = kiMode() !== 'fast';
  chatStatus();
}
$('ki-mode').onclick = (e) => {
  const b = e.target.closest('button'); if (!b) return;
  chatMeta.ki = b.dataset.m; saveMeta(); renderKiSettings();
  toast({ off: 'KI ist aus.', fast: 'Schnelle KI ist an. Nichts Privates schreiben.', private: 'Privat-KI gewählt.' }[chatMeta.ki]);
};
$('pk-load').onclick = async () => {
  if (PREVIEW) { toast('Geht nur auf dem iPhone-Link, nicht in der Vorschau.'); return; }
  if (!navigator.onLine) { toast('Zum Laden brauchst du Internet.'); return; }
  $('pk-load').disabled = true; $('pk-load').textContent = 'Lade …'; $('pk-prog').hidden = false; $('pk-bar').style.width = '2%';
  $('pk-state').textContent = 'lädt …';
  try {
    if (pkWant && pkWant !== chatMeta.pkModel) { if (chatMeta.pk || wl) { $('pk-state').textContent = 'lösche alte …'; await pkDelete(); } chatMeta.pkModel = pkWant; saveMeta(); }
    await pkLoad((f) => { $('pk-bar').style.width = Math.max(2, Math.round(f * 100)) + '%'; $('pk-state').textContent = Math.round(f * 100) + ' %'; });
    toast('Privat-KI ist bereit.');
  } catch (e) {
    logErr('Laden ' + pkModel().name + ': ' + String((e && e.message) || e), 'Privat-KI');
    toast('Laden hat nicht geklappt' + (/memory|speicher|oom|alloc/i.test(String(e && e.message)) ? ': zu wenig Speicher. Nimm lieber „Normal“.' : ': ' + shortText(String((e && e.message) || ''), 80)), 6000);
  }
  $('pk-load').disabled = false; $('pk-prog').hidden = true;
  renderKiSettings();
};
$('pk-size').onclick = (e) => { const b = e.target.closest('button'); if (!b || $('pk-load').disabled) return; pkWant = b.dataset.s; if (!(chatMeta.pk || wl)) { chatMeta.pkModel = pkWant; saveMeta(); } renderKiSettings(); };
$('pk-del').onclick = async () => { await pkDelete(); toast('Privat-KI gelöscht.'); renderKiSettings(); };
$('set-nosave').onchange = () => {
  chatMeta.noSave = $('set-nosave').checked; saveMeta(); saveChat();
  toast(chatMeta.noSave ? 'Chat wird nicht mehr gespeichert.' : 'Chat wird auf dem iPhone gespeichert.');
};
$('set-coachki').onchange = () => { chatMeta.coachKi = $('set-coachki').checked; saveMeta(); };
renderKiSettings();
$('chat-clear').onclick = () => { chatLog = []; chatSavedId = null; chatSavedSec = false; saveChat(); renderChat(); };
/* Chats in der Mappe: speichern, später weiterchatten. Gespeicherte Chats aktualisieren sich danach selbst. */
let chatSavedId = null, chatSavedSec = false;
function chatPayload() { const log = chatLog.filter((m) => m && m.t && !m.anim).slice(-60).map((m) => ({ t: m.t, me: !!m.me, tag: m.tag || undefined })); const first = log.find((m) => m.me); return { title: first ? shortText(first.t, 40) : 'Chat', log }; }
async function storeChat(item) { item.t = Date.now(); item.main = await packText(item.sec, JSON.stringify(chatPayload())); await putItem(item); }
$('chat-savebtn').onclick = async (e) => {
  if (!chatLog.some((m) => m.me)) { toast('Schreib erst etwas, dann kannst du den Chat speichern.'); return; }
  if (chatSavedId) { const it = await getItem(chatSavedId); if (it) { await storeChat(it); toast('Chat aktualisiert'); return; } }
  const fid = await pickFolder('Chat speichern in …', e.currentTarget); if (!fid) return;
  let sec = false;
  if (vaultKey) sec = !!(await ask({ title: 'Geheim speichern?', text: 'Der geheime Bereich ist gerade offen. Tippe JA, um den Chat verschlüsselt im geheimen Bereich zu speichern. Leer lassen = offen.', placeholder: 'JA oder leer' }) || '').trim().toUpperCase().startsWith('J');
  const item = { id: newId(), t: Date.now(), kind: 'chat', sec, folder: fid };
  try { await storeChat(item); chatSavedId = item.id; chatSavedSec = sec; toast(`Chat in „${folderName(fid)}“ gespeichert. Ab jetzt speichert er sich selbst weiter.`, 3500); }
  catch { toast('Speichern ging nicht.'); }
};
async function openSavedChat(id) {
  try {
    const it = await getItem(id); if (!it) return;
    const c = JSON.parse(await unpackText(it.main));
    chatLog = (c.log || []).map((m) => ({ t: m.t, me: m.me, tag: m.tag })); chatSavedId = id; chatSavedSec = !!it.sec;
    location.hash = '#chat'; setTimeout(() => { document.querySelector('#chat-seg button[data-v="chat"]').click(); renderChat(); toast('Weiterchatten: Änderungen werden im gespeicherten Chat gesichert.'); }, 50);
  } catch { toast('Der Chat lässt sich nicht öffnen (geheimen Bereich entsperren?).'); }
}

/* ---------------- Code-KI / Werkstatt: leere Fläche + KI, Malen, Code, Blöcke ----------------
   Projekte laufen in einem abgeschotteten iframe (sandbox ohne allow-same-origin + CSP ohne Netz):
   kein Zugriff auf Gehirn, Mappe, Chat oder Speicher der App, kein Internet. */
const CODE_KEY = 'codeki.v1';
const CODE_SYS = [
  'Du bist ein Spiele-Programmierer in einer Werkstatt-App. Antworte mit einem einzigen, vollständigen HTML-Dokument in einem ```html Codeblock und danach mit EINEM kurzen deutschen Satz, was du gemacht hast.',
  'Alles in einer Datei: CSS in <style>, JavaScript in <script>. Keine externen Dateien, keine Bibliotheken, keine Bilder-URLs, kein fetch, kein Internet. Grafik mit Canvas, CSS oder Emojis. Töne nur mit der Web Audio API.',
  'Für ein iPhone im Hochformat: füllt den Bildschirm, große Knöpfe, Steuerung per Antippen oder Wischen (keine Tastatur nötig). Kein Zoomen und Scrollen beim Spielen.',
  'Alle Texte im Spiel auf Deutsch. Bei Spielen: Punktestand, Rekord (mit localStorage speichern, das funktioniert) und Neustart-Knopf. Jugendfrei.',
  'Halte den Code kurz und fehlerfrei, höchstens etwa 120 Zeilen (deine Antwort darf nicht länger als ca. 1500 Wörter sein). Keine Kommentare, keine Wiederholungen, keine Erklärung vor dem Code. Wenn du ein bestehendes Projekt ändern sollst, behalte alles bei, was nicht geändert werden soll.',
  'Falls der Nutzer gemalt hat, gibt es im Projekt zur Laufzeit: window.ZEICHNUNG (Bild der Zeichnung als data-URL, für new Image() oder CSS-Hintergrund) und window.FORMEN (Liste der gezeichneten Formen: {art, farbe, x, y, b, h, punkte}; alle Werte in Prozent der Bildschirmbreite/-höhe). Nutze sie, wenn der Nutzer das möchte, z. B. Linien als Plattformen oder Kreise als Münzen.',
].join(' ');
const SANDBOX_HEAD = '<meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no">'
  + '<meta http-equiv="Content-Security-Policy" content="default-src \'none\'; script-src \'unsafe-inline\'; style-src \'unsafe-inline\'; img-src data: blob:; media-src data: blob:; font-src data:">'
  + '<script>(function(){var m={},tm,sv=function(){clearTimeout(tm);tm=setTimeout(function(){try{parent.postMessage({wsLS:m},"*")}catch(e){}},300)};window.__lsLoad=function(o){if(o&&typeof o==="object")m=o};var s={getItem:function(k){return k in m?m[k]:null},setItem:function(k,v){m[k]=String(v);sv()},removeItem:function(k){delete m[k];sv()},clear:function(){m={};sv()},key:function(i){return Object.keys(m)[i]||null},get length(){return Object.keys(m).length}};try{window.localStorage.length}catch(e){try{Object.defineProperty(window,"localStorage",{value:s});Object.defineProperty(window,"sessionStorage",{value:s})}catch(e2){}}})();<\/script>';
function sandboxDoc(html, extra) {
  const head = SANDBOX_HEAD + (extra ? '<script>' + extra.replace(/<\/script/gi, '<\\/script') + '<\/script>' : '');
  if (/<head[^>]*>/i.test(html)) return html.replace(/<head[^>]*>/i, (m) => m + head);
  if (/<html[^>]*>/i.test(html)) return html.replace(/<html[^>]*>/i, (m) => m + '<head>' + head + '</head>');
  return '<!DOCTYPE html><html><head>' + head + '</head><body>' + html + '</body></html>';
}
/* Gratis-KI-Antworten absichern: abgeschnittene Antworten weiterschreiben lassen,
   Endlos-Wiederholungen rausschneiden, Syntaxfehler einmal reparieren lassen. */
function collapseRepeats(t) {
  const L = t.split('\n'); const out = [];
  for (let i = 0; i < L.length;) {
    let done = false;
    for (let k = 1; k <= 25 && i + 2 * k <= L.length; k++) {
      const blk = L.slice(i, i + k).join('\n'); if (blk.trim().length < 8) continue;
      let n = 1; while (L.slice(i + n * k, i + (n + 1) * k).join('\n') === blk) n++;
      if (n >= 3) { out.push(...L.slice(i, i + k)); i += n * k; done = true; break; }
    }
    if (!done) { out.push(L[i]); i++; }
  }
  return out.join('\n');
}
function codeCut(t) { // Antwort hört mitten im Code auf?
  const open = (t.match(/```/g) || []).length % 2 === 1;
  const h = /<html|<!doctype/i.test(t);
  return open || (h && !/<\/html>/i.test(t)) || ((t.match(/<script/gi) || []).length > (t.match(/<\/script>/gi) || []).length);
}
function joinCont(a, b) {
  b = b.replace(/^\s*```(?:html)?\s*\n?/i, '');
  for (let n = Math.min(300, a.length, b.length); n >= 12; n--) if (a.endsWith(b.slice(0, n))) return a + b.slice(n);
  return a + (a.endsWith('\n') ? '' : '\n') + b;
}
function scriptError(html) {
  const re = /<script(?![^>]*\bsrc=)[^>]*>([\s\S]*?)<\/script>/gi; let m;
  while ((m = re.exec(html))) {
    if (/type\s*=\s*["']?module/i.test(m[0])) continue;
    try { new Function(m[1]); } catch (e) { if (e instanceof SyntaxError) return e.message; }
  }
  return '';
}
async function kiCode(messages, onWait, ms) {
  let { t, finish } = await fastKI(messages, onWait, { raw: true, ms, full: true });
  t = collapseRepeats(t);
  for (let i = 0; i < 2 && (finish === 'length' || codeCut(t)); i++) {
    const c = await fastKI([...messages, { role: 'assistant', content: t }, { role: 'user', content: 'Deine Antwort wurde abgeschnitten. Schreib GENAU ab dem letzten Zeichen weiter, ohne Einleitung und ohne etwas zu wiederholen. Schließe am Ende den Codeblock mit ```.' }], onWait, { raw: true, ms, full: true });
    t = collapseRepeats(joinCont(t, c.t)); finish = c.finish;
  }
  let html = extractHtml(t);
  const err = html && scriptError(html);
  if (err) {
    try {
      const r = await fastKI([messages[0], { role: 'user', content: '```html\n' + html + '\n```\n' + `Dieser Code hat einen Syntaxfehler: ${err}. Gib das komplette, korrigierte HTML-Dokument zurück.` }], onWait, { raw: true, ms, full: true });
      const h2 = extractHtml(collapseRepeats(r.t));
      if (h2 && !scriptError(h2)) { html = h2; t = r.t; }
    } catch { /* dann eben die erste Fassung */ }
  }
  return { raw: t, html };
}
function extractHtml(t) {
  const fence = t.match(/```html\s*([\s\S]*?)```/i) || t.match(/```\s*(<[\s\S]*?)```/i);
  let h = fence ? fence[1] : t;
  const i = h.search(/<!doctype|<html/i); if (i > 0) h = h.slice(i);
  const j = h.toLowerCase().lastIndexOf('</html>'); if (j > 0) h = h.slice(0, j + 7);
  return /<script|<canvas|<body/i.test(h) ? h.trim() : null;
}
const DEMO_GAME = `<!DOCTYPE html><html><head><style>
html,body{margin:0;height:100%;overflow:hidden;font-family:-apple-system,system-ui,sans-serif;background:linear-gradient(#1b1d4f,#4b2a7a);color:#fff;touch-action:none;user-select:none}
#hud{position:fixed;top:12px;left:0;right:0;text-align:center;font-size:22px;font-weight:800}
.s{position:absolute;font-size:38px}
#end{position:fixed;inset:0;display:none;flex-direction:column;align-items:center;justify-content:center;gap:16px;background:rgba(0,0,0,.6)}
button{font:inherit;font-size:20px;font-weight:700;padding:14px 28px;border:0;border-radius:14px;background:#ffd60a;color:#000}
</style></head><body><div id="hud">Sterne: 0 · Leben: 3</div>
<div id="end"><div id="msg" style="font-size:26px;font-weight:800"></div><button id="again">Nochmal</button></div>
<script>
let pts=0,lives=3,run=true,stars=[],t=0;const hud=document.getElementById('hud');
function spawn(){const e=document.createElement('div');e.className='s';e.textContent=Math.random()<.15?'💣':'⭐';e.style.left=(Math.random()*(innerWidth-50))+'px';e.style.top='-50px';document.body.appendChild(e);stars.push({e,y:-50,v:1.5+Math.random()*2+pts/20});
e.addEventListener('pointerdown',()=>{if(!run)return;if(e.textContent==='💣'){lives=0;}else{pts++;}e.remove();stars=stars.filter(s=>s.e!==e);show();});}
function show(){hud.textContent='Sterne: '+pts+' · Leben: '+lives;if(lives<=0)over();}
function over(){run=false;document.getElementById('msg').textContent='Vorbei! '+pts+' Sterne';document.getElementById('end').style.display='flex';}
function loop(){if(run){if(++t%40===0)spawn();for(const s of stars){s.y+=s.v;s.e.style.top=s.y+'px';if(s.y>innerHeight){s.e.remove();s.gone=1;if(s.e.textContent==='⭐'){lives--;show();}}}stars=stars.filter(s=>!s.gone);}requestAnimationFrame(loop);}
document.getElementById('again').onclick=()=>{stars.forEach(s=>s.e.remove());stars=[];pts=0;lives=3;run=true;document.getElementById('end').style.display='none';show();};
loop();
<\/script></body></html>`;
function codeSaved() { try { return JSON.parse(localStorage.getItem(CODE_KEY) || '[]'); } catch { return []; } }
function codeStore(list) { try { localStorage.setItem(CODE_KEY, JSON.stringify(list.slice(0, 30))); return true; } catch { toast('Speicher ist voll. Lösch ein altes Projekt.'); return false; } }
function codeRenderList() {
  const list = codeSaved();
  $('code-saved-h').hidden = !list.length;
  $('code-list').innerHTML = list.map((g) => `<div class="cell"><button type="button" class="link" data-open="${g.id}">${esc(g.title)}</button><button type="button" class="ren" data-ren="${g.id}" aria-label="Umbenennen">✎</button><button type="button" class="del" data-del="${g.id}">Löschen</button></div>`).join('');
}

/* --- Projekt --- */
let wsP = null; // { id, title, html, strokes, texts, blocks, dark, t }
let wsPane = 'play';
const newProject = () => ({ id: newId(), title: 'Projekt ' + new Date().toLocaleDateString('de-DE', { day: 'numeric', month: 'short' }) + ' ' + new Date().toLocaleTimeString('de-DE', { hour: '2-digit', minute: '2-digit' }), html: '', strokes: [], texts: [], blocks: [], dark: false, log: [] });
function wsSave() {
  if (!wsP) return;
  if (!wsP.html && !wsP.strokes.length && !wsP.texts.length && !wsP.blocks.length) return; // leeres Projekt nicht speichern
  wsP.t = Date.now();
  const list = codeSaved().filter((g) => g.id !== wsP.id);
  const keep = Object.assign({}, wsP, { log: (wsP.log || []).slice(-12) });
  list.unshift(keep); codeStore(list);
}
function openWorkshop(p) {
  wsP = Object.assign(newProject(), p || {});
  wsP.strokes = wsP.strokes || []; wsP.texts = wsP.texts || []; wsP.blocks = wsP.blocks || []; wsP.log = wsP.log || [];
  $('ws').hidden = false;
  wsSetDark(!!wsP.dark);
  wsLogRender(); wsVerBtn(); wsAutoBtn();
  wsShow('play');
}
function wsSetDark(d) { wsP.dark = d; $('ws').classList.toggle('dark', d); $('ws').classList.toggle('light', !d); if (wsPane === 'draw') wsDrawRender(); if (wsPane === 'play') wsRun(); }
function wsShow(pane) {
  wsPane = pane;
  for (const k of ['play', 'draw', 'code', 'blocks']) $('ws-' + k).hidden = k !== pane;
  document.querySelectorAll('#ws-tabs button').forEach((b) => b.classList.toggle('on', b.dataset.p === pane));
  if (pane === 'play') wsRun();
  if (pane === 'draw') wsDrawInit();
  if (pane === 'code') $('ws-src').value = wsP.html || '';
  if (pane === 'blocks') wsBlocksRender();
  wsChips();
}
const WS_ERR_HOOK = 'window.addEventListener("error",function(e){try{parent.postMessage({wsErr:String(e.message||"Fehler")+" (Zeile "+(e.lineno||"?")+")"},"*")}catch(_){}});';
let wsLastErr = '';
window.addEventListener('message', (e) => {
  if (!e.data || !$('ws-frame') || e.source !== $('ws-frame').contentWindow) return;
  if (e.data.wsErr) { wsLastErr = String(e.data.wsErr).slice(0, 300); if (!wsAuto) $('ws-errbar').hidden = false; }
  if (e.data.wsLS && wsP && typeof e.data.wsLS === 'object') { // Spielstand/Highscore des Projekts merken (max. 20 KB)
    const j = JSON.stringify(e.data.wsLS); if (j.length <= 20000) { wsP.ls = JSON.parse(j); wsSave(); }
  }
});
function wsExtra() {
  const parts = [WS_ERR_HOOK];
  if (wsP.ls && Object.keys(wsP.ls).length) parts.push('window.__lsLoad&&__lsLoad(' + JSON.stringify(wsP.ls) + ');');
  if (wsP.strokes.length || wsP.texts.length) {
    parts.push('window.FORMEN=' + JSON.stringify(wsShapes()) + ';');
    const img = wsDrawingImage(); if (img) parts.push('window.ZEICHNUNG=' + JSON.stringify(img) + ';');
  }
  return parts.join('');
}
function wsRun() {
  const empty = !wsP.html;
  $('ws-empty').hidden = !empty; $('ws-full').hidden = empty; $('ws-share').hidden = empty;
  wsLastErr = ''; $('ws-errbar').hidden = true;
  $('ws-frame').srcdoc = empty ? `<body style="margin:0;background:${wsP.dark ? '#000' : '#fff'}"></body>` : sandboxDoc(wsP.html, wsExtra());
}
$('ws-full').onclick = () => { if (!wsP.html) return; $('code-frame-full').srcdoc = sandboxDoc(wsP.html, wsExtra()); $('code-overlay').hidden = false; };
$('ws-tabs').onclick = (e) => { const b = e.target.closest('button'); if (b) { if (wsPane === 'code') wsTakeCode(); wsShow(b.dataset.p); } };
$('ws-bg').onclick = () => { wsSetDark(!wsP.dark); wsSave(); };
$('ws-close').onclick = () => { if (wsAuto) wsAuto.stop = true; if (wsPane === 'code') wsTakeCode(); wsSave(); $('ws').hidden = true; $('ws-frame').srcdoc = ''; codeRenderList(); };
function wsTakeCode() { const v = $('ws-src').value; if (v.trim() !== (wsP.html || '')) { wsPushVersion(); wsP.html = v.trim(); wsP.label = 'Code selbst geändert'; wsSave(); wsVerBtn(); } }
$('ws-run').onclick = () => { wsTakeCode(); wsShow('play'); };

/* --- Malen --- */
let wsCtx = null, wsCur = null, wsCol = '#111', wsW = 10;
function wsDrawInit() {
  const c = $('ws-canvas'); const r = c.getBoundingClientRect(); const dpr = Math.min(2, window.devicePixelRatio || 1);
  c.width = Math.max(1, Math.round(r.width * dpr)); c.height = Math.max(1, Math.round(r.height * dpr));
  wsCtx = c.getContext('2d'); wsDrawRender();
}
function wsPaintAll(ctx, W, H, bg) {
  ctx.fillStyle = bg; ctx.fillRect(0, 0, W, H);
  ctx.lineCap = 'round'; ctx.lineJoin = 'round';
  for (const s of wsP.strokes) {
    ctx.strokeStyle = s.c; ctx.lineWidth = s.w * (W / 400); ctx.beginPath();
    s.p.forEach(([x, y], i) => (i ? ctx.lineTo(x * W, y * H) : ctx.moveTo(x * W, y * H)));
    if (s.p.length === 1) ctx.lineTo(s.p[0][0] * W + 0.1, s.p[0][1] * H);
    ctx.stroke();
  }
  for (const t of wsP.texts) { ctx.fillStyle = t.c; ctx.font = `bold ${Math.round(W / 16)}px -apple-system,system-ui,sans-serif`; ctx.fillText(t.s, t.x * W, t.y * H); }
}
function wsDrawRender() { if (!wsCtx) return; const c = $('ws-canvas'); wsPaintAll(wsCtx, c.width, c.height, wsP.dark ? '#000' : '#fff'); }
function wsDrawingImage() {
  if (!wsP.strokes.length && !wsP.texts.length) return '';
  const c = document.createElement('canvas'); c.width = 600; c.height = 900;
  wsPaintAll(c.getContext('2d'), 600, 900, wsP.dark ? '#000' : '#fff');
  return c.toDataURL('image/png');
}
const wsPt = (e) => { const r = $('ws-canvas').getBoundingClientRect(); return [Math.round(((e.clientX - r.left) / r.width) * 1000) / 1000, Math.round(((e.clientY - r.top) / r.height) * 1000) / 1000]; };
let wsTextMode = false;
$('ws-canvas').addEventListener('pointerdown', async (e) => {
  e.preventDefault();
  if (wsTextMode) {
    wsTextMode = false; document.querySelector('#ws-dtools [data-t="text"]').classList.remove('on');
    const [x, y] = wsPt(e); const v = await ask({ title: 'Text', text: 'Was soll hier stehen? (z. B. „Start“, „Ziel“, „Gegner“)', placeholder: 'Text' });
    if (v && v.trim()) { wsP.texts.push({ s: v.trim().slice(0, 30), x, y, c: wsCol }); wsDrawRender(); wsSave(); }
    return;
  }
  $('ws-canvas').setPointerCapture(e.pointerId);
  wsCur = { c: wsCol, w: wsW, p: [wsPt(e)] }; wsP.strokes.push(wsCur); wsDrawRender();
});
$('ws-canvas').addEventListener('pointermove', (e) => {
  if (!wsCur) return;
  const p = wsPt(e), l = wsCur.p[wsCur.p.length - 1];
  if (Math.hypot(p[0] - l[0], p[1] - l[1]) > 0.004) { wsCur.p.push(p); wsDrawRender(); }
});
const wsEnd = () => { if (wsCur) { if (wsCur.p.length > 200) wsCur.p = wsCur.p.filter((_, i, a) => i % Math.ceil(a.length / 200) === 0 || i === a.length - 1); wsCur = null; wsSave(); wsChips(); } };
$('ws-canvas').addEventListener('pointerup', wsEnd); $('ws-canvas').addEventListener('pointercancel', wsEnd);
$('ws-dtools').onclick = async (e) => {
  const b = e.target.closest('button'); if (!b) return;
  if (b.dataset.col) { wsCol = b.dataset.col; document.querySelectorAll('#ws-dtools .dot').forEach((x) => x.classList.toggle('on', x === b)); }
  else if (b.dataset.w) { wsW = +b.dataset.w; document.querySelectorAll('#ws-dtools [data-w]').forEach((x) => x.classList.toggle('on', x === b)); }
  else if (b.dataset.t === 'text') { wsTextMode = !wsTextMode; b.classList.toggle('on', wsTextMode); if (wsTextMode) toast('Tippe auf die Stelle für den Text'); }
  else if (b.dataset.t === 'undo') { const last = [...wsP.strokes, ...wsP.texts].length; if (wsP.texts.length && (!wsP.strokes.length || wsP.lastText)) wsP.texts.pop(); else wsP.strokes.pop(); void last; wsDrawRender(); wsSave(); }
  else if (b.dataset.t === 'clear') { if (!wsP.strokes.length && !wsP.texts.length) return; const v = await ask({ title: 'Zeichnung löschen?', text: 'Tippe JA.', placeholder: 'JA' }); if (v && v.trim().toUpperCase() === 'JA') { wsP.strokes = []; wsP.texts = []; wsDrawRender(); wsSave(); wsChips(); } }
};
// Zeichnung in Formen übersetzen (die Gratis-KI kann keine Bilder ansehen, darum beschreiben wir sie)
const COLNAME = { '#111': 'schwarz', '#ffffff': 'weiß', '#ff3b30': 'rot', '#ff9500': 'orange', '#34c759': 'grün', '#0a84ff': 'blau', '#af52de': 'lila' };
function wsShapes() {
  const out = wsP.strokes.map((s) => {
    const xs = s.p.map((p) => p[0]), ys = s.p.map((p) => p[1]);
    const x0 = Math.min(...xs), x1 = Math.max(...xs), y0 = Math.min(...ys), y1 = Math.max(...ys);
    const b = x1 - x0, h = y1 - y0, size = Math.max(b, h);
    const a = s.p[0], z = s.p[s.p.length - 1];
    const closed = s.p.length > 5 && Math.hypot(a[0] - z[0], a[1] - z[1]) < Math.max(0.03, size * 0.25);
    let art;
    if (size < 0.025) art = 'Punkt';
    else if (closed) {
      const cx = (x0 + x1) / 2, cy = (y0 + y1) / 2, ds = s.p.map((p) => Math.hypot((p[0] - cx) / (b || 1), (p[1] - cy) / (h || 1)));
      const m = ds.reduce((u, v) => u + v, 0) / ds.length, dev = Math.sqrt(ds.reduce((u, v) => u + (v - m) ** 2, 0) / ds.length);
      art = dev / m < 0.12 ? (Math.abs(b - h) < size * 0.3 ? 'Kreis' : 'Oval') : (Math.abs(b - h) < size * 0.25 ? 'Viereck' : 'Rechteck');
    } else {
      const L = Math.hypot(z[0] - a[0], z[1] - a[1]) || 1e-6;
      const dev = Math.max(...s.p.map((p) => Math.abs((z[0] - a[0]) * (a[1] - p[1]) - (a[0] - p[0]) * (z[1] - a[1])) / L));
      art = dev < Math.max(0.015, L * 0.08) ? (h < b * 0.25 ? 'waagerechte Linie' : b < h * 0.25 ? 'senkrechte Linie' : 'schräge Linie') : 'Kurve';
    }
    const step = Math.ceil(s.p.length / 12);
    return { art, farbe: COLNAME[s.c] || s.c, x: Math.round(x0 * 100), y: Math.round(y0 * 100), b: Math.round(b * 100), h: Math.round(h * 100), punkte: s.p.filter((_, i) => i % step === 0).map((p) => [Math.round(p[0] * 100), Math.round(p[1] * 100)]) };
  });
  for (const t of wsP.texts) out.push({ art: 'Text', text: t.s, farbe: COLNAME[t.c] || t.c, x: Math.round(t.x * 100), y: Math.round(t.y * 100) });
  return out;
}
function wsShapesText() {
  return wsShapes().slice(0, 40).map((f, i) => f.art === 'Text' ? `${i + 1}. Text „${f.text}“ (${f.farbe}) bei x=${f.x}%, y=${f.y}%` : `${i + 1}. ${f.art}, ${f.farbe}, links=${f.x}%, oben=${f.y}%, Breite=${f.b}%, Höhe=${f.h}%`).join('\n');
}

/* --- Blöcke (eigener Baukasten) --- */
const BLOCK_TYPES = {
  titel: { name: 'Titel', color: '#8e8e93', p: { text: ['text', 'Mein Spiel'] } },
  hg: { name: 'Hintergrund', color: '#5e5ce6', p: { farbe: ['color', '#87ceeb'] } },
  zeichnung: { name: 'Meine Zeichnung als Hintergrund', color: '#5e5ce6', p: {} },
  figur: { name: 'Spieler-Figur', color: '#0a84ff', p: { emoji: ['text', '🐱'] } },
  steuer: { name: 'Steuerung', color: '#0a84ff', p: { art: ['select', 'folgt dem Finger', ['folgt dem Finger', 'links/rechts tippen', 'springt beim Tippen']] } },
  sammeln: { name: 'Sammeln: fällt von oben', color: '#34c759', p: { emoji: ['text', '⭐'], tempo: ['number', 3], punkte: ['number', 1] } },
  gefahr: { name: 'Gefahr: fällt von oben', color: '#ff3b30', p: { emoji: ['text', '💣'], tempo: ['number', 4] } },
  leben: { name: 'Leben', color: '#ff9500', p: { anzahl: ['number', 3] } },
  zeit: { name: 'Zeitlimit (Sekunden)', color: '#ff9500', p: { sek: ['number', 60] } },
  ziel: { name: 'Gewonnen bei Punkten', color: '#ffcc00', p: { punkte: ['number', 30] } },
  ton: { name: 'Töne an', color: '#af52de', p: {} },
  bonus: { name: 'Bonus-Leben: fällt selten', color: '#ff2d55', p: { emoji: ['text', '❤️'] } },
  turbo: { name: 'Wird immer schneller', color: '#ff9500', p: { stufe: ['number', 2] } },
  rekord: { name: 'Rekord speichern', color: '#ffcc00', p: {} },
};
function wsBlocksRender() {
  $('ws-blist').innerHTML = wsP.blocks.length ? wsP.blocks.map((b, i) => {
    const T = BLOCK_TYPES[b.type]; if (!T) return '';
    const ps = Object.entries(T.p).map(([k, [kind, , opts]]) => {
      const v = b.p[k];
      if (kind === 'select') return `<label>${esc(k)} <select data-i="${i}" data-k="${k}">${opts.map((o) => `<option${o === v ? ' selected' : ''}>${esc(o)}</option>`).join('')}</select></label>`;
      return `<label>${esc(k)} <input data-i="${i}" data-k="${k}" type="${kind}" value="${esc(String(v))}"${kind === 'number' ? ' min="0" max="999"' : ' maxlength="20"'}></label>`;
    }).join('');
    return `<div class="blk" style="background:${T.color}"><div class="bh"><span>${esc(T.name)}</span><button type="button" data-up="${i}">↑</button><button type="button" data-x="${i}">✕</button></div>${ps ? `<div class="bp">${ps}</div>` : ''}</div>`;
  }).join('') : '<p class="ws-sub">Noch keine Blöcke. Tippe unten auf einen Block, z. B. „Spieler-Figur“ und „Sammeln“.</p>';
  $('ws-pal').innerHTML = Object.entries(BLOCK_TYPES).map(([k, T]) => `<button type="button" data-add="${k}" style="background:${T.color}">+ ${esc(T.name)}</button>`).join('');
}
$('ws-pal').onclick = (e) => {
  const b = e.target.closest('[data-add]'); if (!b) return;
  const T = BLOCK_TYPES[b.dataset.add]; const p = {}; for (const [k, [, def]] of Object.entries(T.p)) p[k] = def;
  wsP.blocks.push({ type: b.dataset.add, p }); wsBlocksRender(); wsSave();
};
$('ws-blist').onclick = (e) => {
  const x = e.target.closest('[data-x]'), u = e.target.closest('[data-up]');
  if (x) { wsP.blocks.splice(+x.dataset.x, 1); wsBlocksRender(); wsSave(); }
  if (u && +u.dataset.up > 0) { const i = +u.dataset.up; [wsP.blocks[i - 1], wsP.blocks[i]] = [wsP.blocks[i], wsP.blocks[i - 1]]; wsBlocksRender(); wsSave(); }
};
$('ws-blist').onchange = (e) => {
  const el = e.target.closest('[data-k]'); if (!el) return;
  const b = wsP.blocks[+el.dataset.i]; b.p[el.dataset.k] = el.type === 'number' ? clamp(+el.value || 0, 0, 999) : el.value; wsSave();
};
$('ws-build').onclick = () => {
  if (!wsP.blocks.length) { toast('Füg erst ein paar Blöcke hinzu.'); return; }
  wsPushVersion(); wsP.html = buildBlockGame(wsP.blocks); wsP.label = 'Aus Blöcken gebaut'; wsSave(); wsVerBtn();
  wsLogAdd({ t: 'Spiel aus deinen Blöcken gebaut. Du kannst mich jetzt bitten, es zu verbessern.' });
  wsShow('play');
};
function buildBlockGame(blocks) {
  const cfg = { titel: '', hg: '#87ceeb', zeichnung: false, figur: '', steuer: 'folgt dem Finger', sammeln: [], gefahr: [], leben: 0, zeit: 0, ziel: 0, ton: false, bonus: '', turbo: 1, rekord: false };
  for (const b of blocks) {
    if (b.type === 'sammeln') cfg.sammeln.push({ e: b.p.emoji || '⭐', v: +b.p.tempo || 3, pts: +b.p.punkte || 1 });
    else if (b.type === 'gefahr') cfg.gefahr.push({ e: b.p.emoji || '💣', v: +b.p.tempo || 4 });
    else if (b.type === 'titel') cfg.titel = b.p.text;
    else if (b.type === 'hg') cfg.hg = b.p.farbe;
    else if (b.type === 'zeichnung') cfg.zeichnung = true;
    else if (b.type === 'figur') cfg.figur = b.p.emoji || '🐱';
    else if (b.type === 'steuer') cfg.steuer = b.p.art;
    else if (b.type === 'leben') cfg.leben = +b.p.anzahl || 0;
    else if (b.type === 'zeit') cfg.zeit = +b.p.sek || 0;
    else if (b.type === 'ziel') cfg.ziel = +b.p.punkte || 0;
    else if (b.type === 'ton') cfg.ton = true;
    else if (b.type === 'bonus') cfg.bonus = b.p.emoji || '❤️';
    else if (b.type === 'turbo') cfg.turbo = clamp(+b.p.stufe || 2, 1, 5);
    else if (b.type === 'rekord') cfg.rekord = true;
  }
  return `<!DOCTYPE html><html><head><title>${esc(cfg.titel || 'Mein Spiel')}</title><style>
html,body{margin:0;height:100%;overflow:hidden;touch-action:none;user-select:none;font-family:-apple-system,system-ui,sans-serif}
#c{display:block;width:100vw;height:100vh}
#hud{position:fixed;top:10px;left:0;right:0;text-align:center;font-weight:800;font-size:20px;color:#fff;text-shadow:0 2px 4px rgba(0,0,0,.5)}
#ov{position:fixed;inset:0;display:flex;flex-direction:column;align-items:center;justify-content:center;gap:14px;background:rgba(0,0,0,.55);color:#fff;text-align:center;padding:20px}
#ov b{font-size:28px}#ov button{font:inherit;font-size:20px;font-weight:700;padding:14px 30px;border:0;border-radius:14px;background:#ffd60a;color:#000}
</style></head><body><canvas id="c"></canvas><div id="hud"></div><div id="ov"><b id="ot"></b><span id="os"></span><button id="ob">Start</button></div>
<script>
const C=${JSON.stringify(cfg)};
const cv=document.getElementById('c'),x=cv.getContext('2d');let W,H,bgImg=null;
function rs(){W=cv.width=innerWidth;H=cv.height=innerHeight;}rs();addEventListener('resize',rs);
if(C.zeichnung&&window.ZEICHNUNG){bgImg=new Image();bgImg.src=window.ZEICHNUNG;}
let ac=null;function beep(f,d){if(!C.ton)return;try{ac=ac||new (window.AudioContext||window.webkitAudioContext)();const o=ac.createOscillator(),g=ac.createGain();o.frequency.value=f;g.gain.value=.08;o.connect(g);g.connect(ac.destination);o.start();o.stop(ac.currentTime+d);}catch(e){}}
let P,items,pts,lives,t0,run=false,frame=0;
function reset(){P={x:W/2,y:H-90,vy:0,tx:W/2};items=[];pts=0;lives=C.leben||0;t0=Date.now();frame=0;}
let best=0;try{best=+localStorage.getItem('rekord')||0;}catch(e){}
function hud(){let s='Punkte: '+pts;if(C.rekord)s+=' · Rekord: '+Math.max(best,pts);if(C.leben)s+=' · Leben: '+lives;if(C.zeit)s+=' · Zeit: '+Math.max(0,Math.ceil(C.zeit-(Date.now()-t0)/1000));document.getElementById('hud').textContent=s;}
function end(win){run=false;beep(win?880:160,.4);document.getElementById('ot').textContent=win?'Gewonnen! 🎉':'Vorbei!';let nr=false;if(C.rekord&&pts>best){best=pts;nr=true;try{localStorage.setItem('rekord',best);}catch(e){}}document.getElementById('os').textContent=pts+' Punkte'+(nr?' · Neuer Rekord! 🏆':(C.rekord?' · Rekord: '+best:''));document.getElementById('ob').textContent='Nochmal';document.getElementById('ov').style.display='flex';}
document.getElementById('ot').textContent=C.titel||'Mein Spiel';document.getElementById('os').textContent=C.figur?'Fang die guten Sachen!':'';
document.getElementById('ob').onclick=()=>{document.getElementById('ov').style.display='none';reset();run=true;};
cv.addEventListener('pointerdown',e=>{if(!run)return;if(C.steuer==='springt beim Tippen'){if(P.y>=H-91){P.vy=-15;beep(520,.08);}}else if(C.steuer==='links/rechts tippen'){P.tx=P.x+(e.clientX<W/2?-W/5:W/5);}else P.tx=e.clientX;});
cv.addEventListener('pointermove',e=>{if(run&&C.steuer==='folgt dem Finger'&&e.buttons)P.tx=e.clientX;});
function spawn(){if(C.bonus&&C.leben&&Math.random()<.04){items.push({e:C.bonus,good:2,pts:0,x:30+Math.random()*(W-60),y:-40,v:3});return;}const all=[...C.sammeln.map(s=>({...s,good:1})),...C.gefahr.map(g=>({...g,good:0}))];if(!all.length)return;const s=all[Math.floor(Math.random()*all.length)];items.push({e:s.e,good:s.good,pts:s.pts||0,x:30+Math.random()*(W-60),y:-40,v:s.v*(1+pts/80*C.turbo)});}
function loop(){requestAnimationFrame(loop);x.fillStyle=C.hg;x.fillRect(0,0,W,H);if(bgImg&&bgImg.complete)x.drawImage(bgImg,0,0,W,H);
if(!run)return;frame++;if(frame%Math.max(18,45-pts)===0)spawn();
P.x+=(Math.max(25,Math.min(W-25,P.tx))-P.x)*.25;if(C.steuer==='springt beim Tippen'){P.vy+=.7;P.y+=P.vy;if(P.y>H-90){P.y=H-90;P.vy=0;}}
x.textAlign='center';x.textBaseline='middle';x.font='40px system-ui';
for(const it of items){it.y+=it.v;x.fillText(it.e,it.x,it.y);if(C.figur&&Math.hypot(it.x-P.x,it.y-P.y)<42){it.gone=1;if(it.good===2){lives++;beep(990,.12);}else if(it.good){pts+=it.pts;beep(660,.07);}else{beep(200,.2);if(C.leben){lives--;if(lives<=0)return end(false);}else return end(false);}}
if(it.y>H+40){it.gone=1;}}
items=items.filter(i=>!i.gone);
if(C.figur){x.font='54px system-ui';x.fillText(C.figur,P.x,P.y);}
if(!C.figur){x.font='16px system-ui';x.fillStyle='#fff';x.fillText('Tipp: füge eine Spieler-Figur hinzu',W/2,H-40);}
if(C.ziel&&pts>=C.ziel)return end(true);if(C.zeit&&(Date.now()-t0)/1000>=C.zeit)return end(!C.ziel);hud();}
reset();loop();
<\/script></body></html>`;
}

/* --- KI-Panel --- */
function wsLogAdd(m) { wsP.log.push(m); wsP.log = wsP.log.slice(-30); wsLogRender(); }
function wsLogRender() {
  const log = $('ws-log'); log.innerHTML = '';
  const items = wsP.log.length ? wsP.log : [{ t: 'Hi! Sag mir, was ich hier bauen soll. Oder male etwas und sag: „Mach daraus ein Spiel“.' }];
  for (const m of items) { const d = document.createElement('div'); d.className = 'msg-b ' + (m.me ? 'me' : 'bot'); d.textContent = m.t; log.appendChild(d); }
  log.scrollTop = log.scrollHeight;
}
function wsChips() {
  const hasDraw = wsP.strokes.length || wsP.texts.length;
  $('ws-senddraw').hidden = !hasDraw;
  const chips = wsP.html ? ['Mach es schwerer', 'Füge Töne hinzu', 'Mach es bunter', 'Füge Explosionen und Effekte hinzu', 'Füge einen Highscore hinzu', 'Füge einen Startbildschirm hinzu'] : Object.keys(WS_TPL);
  if (hasDraw) chips.unshift(wsP.html ? 'Bau meine Zeichnung ins Spiel ein' : 'Mach aus meiner Zeichnung ein Spiel');
  $('ws-chips').innerHTML = chips.map((c) => `<button type="button">${esc(c)}</button>`).join('');
}
/* Vorlagen: kurze Knöpfe, dahinter ein genauer Auftrag, mit dem die Gratis-KI zuverlässiger baut */
const WS_TPL = {
  '☄️ Asteroiden': 'Ein Asteroiden-Spiel auf Canvas: Raumschiff unten, man zieht mit dem Finger nach links und rechts, es schießt automatisch nach oben. Asteroiden fallen von oben und werden mit der Zeit schneller. Treffer gibt Punkte, Zusammenstoß kostet ein Leben (3 Leben). Punkte und Leben oben, Neustart-Knopf am Ende.',
  '🐍 Schlange': 'Ein Snake-Spiel auf einem Raster (20 x 20) auf Canvas: Steuerung durch Wischen in 4 Richtungen und zusätzlich 4 große Pfeil-Knöpfe unten. Äpfel fressen macht die Schlange länger und gibt Punkte, gegen Wand oder sich selbst = Ende. Neustart-Knopf.',
  '🐦 Flatter-Vogel': 'Ein Spiel auf Canvas: Ein Vogel fällt nach unten, Antippen lässt ihn hochflattern. Von rechts kommen Röhren mit Lücken, durchfliegen gibt einen Punkt, Berühren = Ende. Bestenliste im Speicher, Neustart-Knopf.',
  '⭐ Sterne fangen': 'Ein Spiel: Sterne fallen von oben, man schiebt einen Korb unten mit dem Finger und fängt sie. Bomben vermeiden. Wird mit der Zeit schneller, 3 Leben, Punkte oben, Neustart-Knopf.',
  '🧠 Quiz': 'Ein Quiz mit 10 Fragen über Tiere, Erde und Weltall, je 4 große Antwort-Knöpfe. Richtig wird grün, falsch rot, danach nächste Frage. Am Ende Punktzahl und Nochmal-Knopf.',
  '🎨 Malprogramm': 'Ein Malprogramm: großes Canvas, Farbpalette mit 8 Farben, 3 Pinselgrößen, Radiergummi, Rückgängig und Alles-löschen. Malen mit dem Finger.',
  '🧱 Ausbrecher': 'Ein Breakout-Spiel auf Canvas: Schläger unten mit dem Finger verschieben, Ball prallt ab, oben 5 Reihen bunte Steine, die verschwinden. 3 Leben, Punkte, Neustart-Knopf.',
  '🎹 Klavier': 'Ein Klavier mit 2 Oktaven als große Tasten, die man antippt. Töne mit der Web Audio API. Dazu ein Knopf, der Alle meine Entchen vorspielt.',
};
$('ws-chips').onclick = (e) => { const b = e.target.closest('button'); if (!b) return; const t = b.textContent; if (WS_TPL[t]) { wsP.title = t.replace(/^\S+\s/, ''); wsAsk(WS_TPL[t], { label: t }); } else wsAsk(t); };
/* ✨ Wunsch verbessern: aus einer kurzen Idee wird ein genauer Bauauftrag */
$('ws-magic').onclick = async () => {
  const v = $('ws-in').value.trim();
  if (!v) { toast('Schreib erst kurz deine Idee, z. B. „Autorennen“.'); $('ws-in').focus(); return; }
  if (PREVIEW) { toast('Geht nur auf dem iPhone-Link.'); return; }
  const b = $('ws-magic'); b.disabled = true; b.classList.add('busy');
  try {
    const t = await fastKI([{ role: 'system', content: 'Du machst aus einer kurzen Spiel- oder App-Idee einen genauen Bauauftrag für einen Programmierer: 2 bis 4 kurze deutsche Sätze. Nenne: was man sieht, Steuerung per Finger auf dem iPhone, Ziel/Punkte, Ende/Neustart. Nur machbar mit einer einzigen HTML-Datei ohne Internet. ' + (wsP.html ? 'Es gibt schon ein Projekt, der Auftrag beschreibt nur die Änderung.' : '') + ' Antworte nur mit dem Auftrag.' }, { role: 'user', content: v }], null, { ms: 30000 });
    $('ws-in').value = shortText(t.replace(/\s+/g, ' ').trim(), 600); toast('Verbessert. Schau drüber und tippe auf Senden.');
  } catch { toast('Die Gratis-KI antwortet gerade nicht.'); }
  b.disabled = false; b.classList.remove('busy');
};
$('ws-handle').onclick = () => $('ws-ki').classList.toggle('min');
$('ws-form').onsubmit = (e) => { e.preventDefault(); const v = $('ws-in').value.trim(); if (v) { $('ws-in').value = ''; wsAsk(v); } };
let wsBusy = false;
async function wsAsk(want, opts = {}) {
  if (wsBusy) return false; let ok = false;
  if (wsPane === 'code') wsTakeCode();
  if (!opts.auto) wsLogAdd({ t: opts.label || want, me: true });
  if (PREVIEW) { wsLogAdd({ t: 'In der Vorschau kann ich nichts bauen, das geht nur auf dem iPhone-Link. Malen, Code und Blöcke funktionieren hier aber schon!' }); return false; }
  if (navigator.onLine === false) { wsLogAdd({ t: 'Du bist offline. Ich brauche Internet. Malen, Code und Blöcke gehen aber auch ohne mich.' }); return false; }
  if (wsP.html && wsP.html.length > 10000) { wsLogAdd({ t: 'Das Projekt ist zu groß für die Gratis-KI. Fang ein neues Projekt an oder ändere den Code selbst.' }); if (wsAuto) wsAuto.stop = true; return false; }
  const withDraw = (wsP.strokes.length || wsP.texts.length) && $('ws-withdraw').checked;
  let user = '';
  if (wsP.html) user += `Hier ist das aktuelle Projekt:\n\`\`\`html\n${wsP.html}\n\`\`\`\n`;
  if (withDraw) user += `Der Nutzer hat auf der Fläche gemalt (${wsP.dark ? 'dunkler' : 'heller'} Hintergrund). Erkannte Formen:\n${wsShapesText()}\nDie Zeichnung ist im Projekt als window.ZEICHNUNG und window.FORMEN verfügbar.\n`;
  user += (wsP.html ? 'Ändere es so: ' : 'Baue: ') + want + '\nGib das komplette HTML-Dokument zurück.';
  wsBusy = true; $('ws-in').disabled = true;
  const wait = document.createElement('div'); wait.className = 'msg-b bot typing'; wait.innerHTML = '<span></span><span></span><span></span>'; $('ws-log').appendChild(wait); $('ws-log').scrollTop = 1e6;
  try {
    const { raw, html } = await kiCode([{ role: 'system', content: CODE_SYS }, { role: 'user', content: user }], (sec) => { wait.textContent = kiWaitText(sec); }, 120000);
    if (!html) throw new Error('kein Code');
    if (wsP.html && html.trim() === wsP.html.trim()) throw new Error('gleich');
    const note = raw.replace(/```[\s\S]*?```/g, '').replace(/\s+/g, ' ').trim();
    if (!wsP.html && !opts.label) wsP.title = shortText(want, 40);
    wsPushVersion();
    wsP.html = html; wsP.label = shortText(opts.label || want, 60); wsSave();
    wait.remove(); wsLogAdd({ t: (opts.prefix || '') + (note ? shortText(note, 220) : 'Fertig! Schau es dir an.') });
    wsShow('play');
    ok = true;
  } catch (e) {
    wait.remove();
    const m = String(e && e.message);
    wsLogAdd({ t: m === 'kein Code' ? 'Diesmal kam kein brauchbarer Code zurück. Versuch es nochmal, vielleicht kleiner beschrieben (erst das Grundspiel, Extras danach einzeln).' : m === 'gleich' ? 'Die KI hat diesmal nichts verändert. Beschreib genauer, was anders sein soll.' : 'Die Gratis-KI antwortet gerade nicht. Probier es in einer Minute nochmal.' });
  }
  wsBusy = false; $('ws-in').disabled = false; wsVerBtn();
  return ok;
}
$('ws-errbar').onclick = () => { const err = wsLastErr; $('ws-errbar').hidden = true; if (err) wsAsk(`Im Spiel gibt es diesen Fehler: ${err}. Repariere ihn, ohne sonst etwas kaputt zu machen.`, { label: '🔧 Fehler reparieren' }); };
/* Projekt als eigene HTML-Datei teilen (läuft dann in jedem Browser, z. B. bei Freunden) */
$('ws-share').onclick = async () => {
  if (!wsP.html) return;
  const doc = sandboxDoc(wsP.html, wsExtra().replace(WS_ERR_HOOK, ''));
  const name = (wsP.title || 'Projekt').replace(/[^\wäöüÄÖÜß -]+/g, '').trim().slice(0, 40) || 'Projekt';
  const file = new File([doc], name + '.html', { type: 'text/html' });
  if (navigator.canShare && navigator.canShare({ files: [file] })) {
    try { await navigator.share({ files: [file], title: name }); return; } catch (e) { if (e.name === 'AbortError') return; }
  }
  const a = document.createElement('a'); a.href = URL.createObjectURL(file); a.download = file.name; a.click();
};
/* Versionen: jede KI-Änderung merkt sich den Stand davor */
function wsPushVersion() { if (!wsP.html) return; wsP.versions = (wsP.versions || []).concat([{ html: wsP.html, t: Date.now(), label: wsP.label || '' }]).slice(-12); }
function wsVerBtn() { const n = (wsP.versions || []).length; $('ws-undo').hidden = !n; $('ws-undo').textContent = `🕘 Versionen (${n})`; }
$('ws-undo').onclick = (e) => {
  const vs = wsP.versions || []; if (!vs.length) return;
  openDetail(e.currentTarget, 'Versionen', `<p class="foot">Tippe auf eine Version, um zu ihr zurückzugehen. Deine jetzige Version bleibt in der Liste, du kannst also auch wieder vor.</p>
    <div class="group list"><div class="cell"><span><b>Jetzt</b> · ${esc(wsP.label || 'aktueller Stand')}</span></div>${vs.map((v, i) => [v, i]).reverse().map(([v, i]) => `<button type="button" class="cell btn-cell" data-ver="${i}"><span>${new Date(v.t).toLocaleTimeString('de-DE', { hour: '2-digit', minute: '2-digit' })} · ${esc(v.label || 'Version ' + (i + 1))}</span></button>`).join('')}</div>`);
  $('detail-body').onclick = (ev) => {
    const b = ev.target.closest('[data-ver]'); if (!b) return;
    const i = +b.dataset.ver; const v = wsP.versions[i]; if (!v) return;
    wsP.versions.splice(i, 1); wsPushVersion();
    wsP.html = v.html; wsP.label = v.label; wsSave(); wsVerBtn(); closeDetail();
    wsLogAdd({ t: `Zurück zu: ${v.label || 'ältere Version'}.` }); wsShow('play');
    $('detail-body').onclick = null;
  };
};
/* Weiterbauen: die KI verbessert das Projekt selbstständig in Runden, repariert Fehler, jede Runde ist eine Version */
let wsAuto = null;
async function wsAutoRun(rounds) {
  wsAuto = { left: rounds, stop: false }; wsAutoBtn();
  wsLogAdd({ t: `Ich baue jetzt ${rounds} Runden selbst weiter. Du kannst jederzeit „Stopp“ tippen oder eine Version zurückgehen.` });
  let fails = 0, lastErr = '', sameErr = 0; const done = [];
  const IDEAS = ['schöneres Aussehen', 'eine Animation oder Effekte', 'Töne', 'steigende Schwierigkeit', 'einen Highscore', 'ein neues Spielelement', 'einen Startbildschirm', 'bessere Steuerung'];
  for (let r = 1; r <= rounds && wsAuto && !wsAuto.stop && !$('ws').hidden; r++) {
    wsAuto.left = rounds - r + 1; wsAutoBtn();
    let ok;
    if (!wsP.html) { ok = await wsAsk('Baue ein kleines, lustiges Spiel.', { auto: true, prefix: `Runde ${r}: ` }); }
    else {
      await sleep(3500); // Spiel kurz laufen lassen, um Fehler zu sehen
      let err = wsLastErr;
      sameErr = err && err === lastErr ? sameErr + 1 : 0; lastErr = err;
      if (err && sameErr >= 1 && (wsP.versions || []).length) { // derselbe Fehler kommt wieder: zurück zur letzten Version statt im Kreis zu reparieren
        wsP.html = wsP.versions.pop().html; wsSave(); wsVerBtn(); wsShow('play');
        wsLogAdd({ t: `Runde ${r}: Der Fehler kam immer wieder, darum bin ich eine Version zurückgegangen und versuche etwas anderes.` });
        lastErr = ''; sameErr = 0; err = ''; await sleep(3500);
      }
      const idea = IDEAS.find((x) => !done.includes(x)) || IDEAS[r % IDEAS.length];
      const task = err
        ? `Im Spiel gibt es diesen Fehler: ${err}. Repariere ihn, ohne sonst etwas kaputt zu machen.`
        : `Verbessere das Projekt um GENAU EINE Sache: ${idea}. Nichts Bestehendes entfernen.` + (done.length ? ` Schon gemacht (nicht nochmal): ${done.join(', ')}.` : '');
      ok = await wsAsk(task, { auto: true, label: err ? '🔧 Fehler repariert' : `✨ ${idea}`, prefix: `Runde ${r}${err ? ' (Fehler repariert)' : ''}: ` });
      if (ok && !err) done.push(idea);
    }
    fails = ok ? 0 : fails + 1;
    if (fails >= 2) { wsLogAdd({ t: 'Die Gratis-KI hat zweimal hintereinander nicht geklappt, darum höre ich hier auf. Versuch es später nochmal.' }); break; }
    // Pausen macht die Warteschlange selbst (Gratis-Takt)
  }
  if (wsAuto) wsLogAdd({ t: wsAuto.stop ? 'Weiterbauen gestoppt.' : 'Weiterbauen fertig. Schau es dir an!' });
  wsAuto = null; wsAutoBtn();
}
function wsAutoBtn() { $('ws-auto').textContent = wsAuto ? `⏹ Stopp (noch ${wsAuto.left})` : '🔁 Weiterbauen'; $('ws-auto').classList.toggle('on', !!wsAuto); }
$('ws-auto').onclick = async () => {
  if (wsAuto) { wsAuto.stop = true; $('ws-auto').textContent = 'Stoppe …'; return; }
  if (PREVIEW) { wsLogAdd({ t: 'Weiterbauen geht nur auf dem iPhone-Link.' }); return; }
  const v = await ask({ title: 'Weiterbauen', text: 'Wie viele Runden soll die KI selbst weiterbauen? Die Gratis-KI darf nur alle 45 Sekunden antworten, eine Runde dauert also etwa 1 Minute. Lass die App dabei offen.', type: 'number', value: '5', placeholder: 'Runden (1 bis 20)' });
  if (!v) return; const n = clamp(parseInt(v) || 5, 1, 20);
  wsAutoRun(n);
};

/* --- Einstieg --- */
$('ws-new').onclick = () => openWorkshop(null);
$('ws-demo').onclick = () => openWorkshop({ title: 'Sterne fangen (Beispiel)', html: DEMO_GAME, dark: true, log: [{ t: 'Das ist ein Beispiel-Spiel. Tippe die Sterne an, nicht die Bomben! Bitte mich, etwas zu ändern.' }] });
$('code-list').onclick = (e) => {
  const o = e.target.closest('[data-open]'), d = e.target.closest('[data-del]');
  if (o) { const g = codeSaved().find((x) => x.id === o.dataset.open); if (g) openWorkshop(g); }
  if (d) { // zweimal tippen, damit nichts aus Versehen weg ist
    if (!d.classList.contains('sure')) { d.classList.add('sure'); d.textContent = 'Wirklich?'; setTimeout(() => { d.classList.remove('sure'); d.textContent = 'Löschen'; }, 3000); return; }
    codeStore(codeSaved().filter((x) => x.id !== d.dataset.del)); codeRenderList();
  }
  const rn = e.target.closest('[data-ren]');
  if (rn) (async () => {
    const list = codeSaved(); const g = list.find((x) => x.id === rn.dataset.ren); if (!g) return;
    const v = await ask({ title: 'Umbenennen', placeholder: 'Name', value: g.title }); if (!v || !v.trim()) return;
    g.title = v.trim().slice(0, 50); codeStore(list); codeRenderList();
  })();
};
$('chat-seg').onclick = (e) => {
  const b = e.target.closest('button'); if (!b) return;
  const v = b.dataset.v, code = v === 'code', img = v === 'img', other = code || img;
  document.querySelectorAll('#chat-seg button').forEach((x) => x.classList.toggle('on', x === b));
  $('code-view').hidden = !code; $('img-view').hidden = !img; $('chat-log').hidden = other; $('chat-sugg').hidden = other; $('chat-form').hidden = other; $('chat-clear').hidden = other;
  if (code) codeRenderList();
  if (img) isInit();
};

$('code-close').onclick = () => { $('code-overlay').hidden = true; $('code-frame-full').srcdoc = ''; };

/* ---------------- Bild-Erklärer: kleine Bild-KI (SmolVLM-256M, Apache 2.0) läuft komplett auf dem iPhone ----------------
   Einmal ca. 280 MB von Hugging Face laden, danach geht nichts mehr ins Internet. Kann fast nur Englisch und ist nicht sehr schlau. */
const VK = { url: 'https://huggingface.co/ggml-org/SmolVLM-256M-Instruct-GGUF/resolve/main/SmolVLM-256M-Instruct-Q8_0.gguf', mmprojUrl: 'https://huggingface.co/ggml-org/SmolVLM-256M-Instruct-GGUF/resolve/main/mmproj-SmolVLM-256M-Instruct-Q8_0.gguf', mb: 279 };
let wv = null, wvLoading = null;
async function vkLoad(onProg) {
  if (wv) return wv;
  if (wvLoading && loadsStale) { wvLoading = null; loadsStale = false; }
  if (wvLoading) return wvLoading;
  wvLoading = (async () => {
    try { if (wl) { await wl.exit(); wl = null; } } catch { /* Speicher frei machen */ }
    const { Wllama } = await import(WL_DIR + 'index.js');
    const w = new Wllama({ default: WL_DIR + 'wllama.wasm' }, { suppressNativeLog: true });
    w.setCompat({ wasm: WL_DIR + 'compat.wasm' });
    await w.loadModelFromUrl({ url: VK.url, mmprojUrl: VK.mmprojUrl }, { n_ctx: 2048, progressCallback: ({ loaded, total }) => { if (onProg && total) onProg(loaded / total); } });
    wv = w; chatMeta.vk = true; saveMeta(); return w;
  })();
  try { return await wvLoading; } finally { wvLoading = null; }
}
async function toSmallJpeg(src, w, h) { return new Uint8Array(await (await toJpeg(src, w, h, 512, 0.85)).arrayBuffer()); }
async function frameFromVideo(blob, at = 0.5) {
  return new Promise((res, rej) => {
    const v = document.createElement('video'); const u = URL.createObjectURL(blob); v.muted = true; v.playsInline = true; v.preload = 'auto'; v.src = u;
    v.onloadeddata = () => { try { v.currentTime = (v.duration || 1) * at; } catch (e) { rej(e); } };
    v.onseeked = async () => { try { res(await toSmallJpeg(v, v.videoWidth, v.videoHeight)); } catch (e) { rej(e); } finally { URL.revokeObjectURL(u); } };
    v.onerror = () => rej(new Error('Video lässt sich nicht lesen'));
  });
}
async function vkDescribe(jpeg, question, onPart) {
  const w = await vkLoad();
  const it = await w.createChatCompletion({ messages: [{ role: 'user', content: [{ type: 'image', data: jpeg }, { type: 'text', text: question || 'Describe this image in detail.' }] }], max_tokens: 160, temperature: 0.2, stream: true });
  let t = ''; for await (const ch of it) { const d = ch && ch.choices && ch.choices[0] && ch.choices[0].delta; if (d && d.content) { t += d.content; if (onPart) onPart(t); } }
  return t.trim();
}
async function openExplain(blob, isVideo, from) {
  const pu = URL.createObjectURL(blob);
  openDetail(from, '🔎 Bild-Erklärer', `
    <div class="vk-prev">${isVideo ? `<video src="${pu}" muted playsinline controls></video>` : `<img src="${pu}" alt="">`}</div>
    <p class="foot">Eine kleine KI schaut sich ${isVideo ? 'drei Standbilder aus dem Video' : 'das Bild'} an, <b>direkt auf deinem iPhone</b>. Nichts davon geht ins Internet. Sie ist nicht sehr schlau, antwortet auf Englisch und braucht auf dem iPhone XS etwas Zeit.</p>
    <div class="group list">
      <label class="cell col"><span>Frage (optional, am besten auf Englisch)</span><input id="vk-q" class="field" placeholder="z. B. What animal is this?"></label>
      <div id="vk-prog" class="cell" hidden><div class="bar pk-bar"><div id="vk-bar"></div></div></div>
      <button id="vk-go" class="cell btn-cell" type="button">${wv || chatMeta.vk ? 'Erklären' : `Bild-KI laden (einmal ~${VK.mb} MB, am besten im WLAN) und erklären`}</button>
    </div>
    <div id="vk-out" class="vk-out" hidden></div>
    <button id="vk-de" class="btn tinted" type="button" hidden>Auf Deutsch übersetzen (geht dafür online an die schnelle KI)</button>
    ${chatMeta.vk ? '<button id="vk-del" class="btn" type="button">Bild-KI vom iPhone löschen</button>' : ''}`);
  const out = $('vk-out');
  $('vk-go').onclick = async () => {
    if (PREVIEW) { toast('Geht nur auf dem iPhone-Link.'); return; }
    if (!wv && !chatMeta.vk && navigator.onLine === false) { toast('Zum ersten Laden brauchst du einmal Internet.'); return; }
    $('vk-go').disabled = true; out.hidden = false; out.textContent = wv ? 'Schaue hin …' : 'Lade die Bild-KI …';
    try {
      if (!wv) { $('vk-prog').hidden = false; await vkLoad((f) => { $('vk-bar').style.width = Math.round(f * 100) + '%'; out.textContent = `Lade die Bild-KI … ${Math.round(f * 100)} %`; }); $('vk-prog').hidden = true; }
      const q = $('vk-q').value.trim();
      let res = '';
      if (isVideo) {
        for (const [i, at] of [[1, 0.15], [2, 0.5], [3, 0.85]]) {
          out.textContent = res + `Bild ${i} von 3 …`;
          const d = await vkDescribe(await frameFromVideo(blob, at), q, (t) => { out.textContent = res + `Bild ${i}: ${t}`; });
          res += `Bild ${i}: ${d}\n\n`; out.textContent = res;
        }
      } else {
        const img = await loadImage(blob);
        res = await vkDescribe(await toSmallJpeg(img, img.naturalWidth, img.naturalHeight), q, (t) => { out.textContent = t; });
        out.textContent = res;
      }
      $('vk-de').hidden = !(kiMode() === 'fast' && !PREVIEW && res);
      $('vk-de').onclick = async () => { $('vk-de').disabled = true; try { out.textContent = await fastKI([{ role: 'system', content: 'Übersetze ins Deutsche. Nur die Übersetzung.' }, { role: 'user', content: res }], (sec) => { $('vk-de').textContent = kiWaitText(sec); }); $('vk-de').hidden = true; } catch { toast('Übersetzen ging gerade nicht.'); $('vk-de').disabled = false; } };
    } catch (e) { out.textContent = 'Das hat nicht geklappt: ' + (e && e.message ? e.message : 'unbekannter Fehler') + '. Vielleicht ist zu wenig Speicher frei: schließe andere Apps und versuch es nochmal.'; logErr(e && e.message, 'Bild-KI'); }
    $('vk-go').disabled = false; $('vk-go').textContent = 'Nochmal erklären';
  };
  const del = $('vk-del'); if (del) del.onclick = async () => { try { if (wv) await wv.exit(); } catch { /* egal */ } wv = null; await pkDelete(); chatMeta.vk = false; saveMeta(); closeDetail(); toast('Bild-KI und Privat-KI vom iPhone gelöscht.'); };
}
$('viewer-explain').onclick = async (e) => {
  if (!current) return;
  const blob = new Blob([await unpack(current.main)], { type: current.mime || 'image/jpeg' });
  if (current.media === 'audio') { toast('Die Bild-KI kann nur Bilder und Videos ansehen.'); return; }
  openExplain(blob, current.media === 'video', e.currentTarget);
};
$('chat-att').onchange = (e) => { const f = e.target.files[0]; e.target.value = ''; if (f) openExplain(f, (f.type || '').startsWith('video/'), null); };

/* ---------------- Privat-Chat: nur in der geheimen Mappe. Nur die KIs auf dem iPhone, nie online. ----------------
   Text: Privat-KI (wllama, gewähltes Modell). Bilder/Videos: Bild-Erklärer (SmolVLM). Verlauf + Einstellungen verschlüsselt mit dem Mappen-Code. */
let pc = null, pcBusy = false;
const PC_SET0 = { name: '', emoji: '', text: '', len: '', lang: '', temp: 0.7 };
let pcSet = { ...PC_SET0 };
async function pcLoadSet() { pcSet = { ...PC_SET0 }; try { const it = await getItem('pc.settings'); if (it && it.main) pcSet = Object.assign({ ...PC_SET0 }, JSON.parse(await unpackText(it.main))); } catch { /* Standard */ } }
async function pcStoreSet() { if (!vaultKey) return; await putItem({ id: 'pc.settings', kind: 'pcset', sec: true, t: Date.now(), main: await packText(true, JSON.stringify(pcSet)) }); }
const pcName = () => (pcSet.emoji ? pcSet.emoji + ' ' : '') + (pcSet.name.trim() || 'Privat-KI');
function pcSystem() {
  const lenTxt = { kurz: 'Antworte sehr kurz: 1 bis 2 Sätze.', mittel: 'Antworte mittellang: etwa 3 bis 6 Sätze.', lang: 'Antworte ausführlich.' }[pcSet.len] || 'Antworte eher kurz.';
  return [`Dein Name ist ${pcSet.name.trim() || 'Privat-KI'}.`, pcSet.text.trim(), lenTxt,
    pcSet.lang.trim() ? `Antworte auf ${pcSet.lang.trim()}.` : 'Antworte auf Deutsch, außer man schreibt dir in einer anderen Sprache.',
    'Wenn eine Nachricht [Bild: …] enthält, ist das eine englische Beschreibung eines Bildes, das man dir gezeigt hat. [Dokument …] ist der Text eines Dokuments, das man dir gibt.',
    'Bleib jugendfrei. Wenn du etwas nicht sicher weißt, sag es ehrlich.'].filter(Boolean).join(' ');
}
function pcBubble(m) {
  const d = document.createElement('div'); d.className = 'msg-b ' + (m.me ? 'me' : 'bot') + (m.img ? ' pic' : '');
  if (m.img) { const im = document.createElement('img'); im.src = m.img; im.alt = 'Bild'; d.appendChild(im); if (m.t) { const c = document.createElement('div'); c.className = 'cap'; c.textContent = m.t; d.appendChild(c); } }
  else d.textContent = m.docName ? `📄 ${m.docName}\n${m.t}` : m.t;
  return d;
}
function pcRender() {
  const log = $('pc-log'); log.innerHTML = '';
  $('pc-title').textContent = '🔒 ' + pcName();
  pc.log.forEach((m) => log.appendChild(pcBubble(m)));
  log.scrollTop = log.scrollHeight;
}
async function pcSave() {
  if (!pc || !vaultKey) return;
  const first = pc.log.find((m) => m.me && m.t); const title = first ? shortText(first.t, 40) : (pc.log.some((m) => m.img) ? '📷 Bild' : 'Privat-Chat');
  const item = { id: pc.id, kind: 'chat', sec: true, priv: true, folder: 'main', t: Date.now() };
  item.main = await packText(true, JSON.stringify({ title, log: pc.log.filter((m) => !m.err).slice(-80) }));
  await putItem(item);
}
async function pcOpen(id) {
  if (!vaultKey) { toast('Erst den geheimen Bereich entsperren.'); return; }
  await pcLoadSet();
  pcReset(); pc = { id: id || newId(), log: [] };
  if (id) { try { const it = await getItem(id); const c = JSON.parse(await unpackText(it.main)); pc.log = c.log || []; } catch { toast('Der Chat lässt sich nicht öffnen.'); pc = null; return; } }
  $('pc').hidden = false; $('pc-status').textContent = ''; pcRender();
}
function pcReset() { pcRunId++; pcBusy = false; $('pc-form').classList.remove('busy'); }
function pcClose() { pcReset(); pcAtt = null; pcAttShow(); $('pc').hidden = true; $('pc-log').innerHTML = ''; $('pc-in').value = ''; pc = null; if (!$('view-tresor').hidden) renderList(); }
function pcStatus(t) { $('pc-status').textContent = t || ''; }
function pcPush(m) { if (!pc) return null; pc.log.push(m); const b = pcBubble(m); const log = $('pc-log'); log.appendChild(b); log.scrollTop = log.scrollHeight; return b; }
async function pcFreeVision() { try { if (wv) { await wv.exit(); } } catch { /* egal */ } wv = null; }
async function pcText(txt, extra = {}) {
  const mine = pc;
  pcPush(Object.assign({ t: txt, me: true }, extra));
  await pcFreeVision(); // nur eine KI gleichzeitig im Speicher (iPhone XS hat wenig)
  pcStatus(wl ? `${pcName()} denkt …` : (chatMeta.pk ? 'Privat-KI startet …' : `Lade Privat-KI (einmal ${pkModel().mb} MB) …`));
  const w = await pkLoad((f) => pcStatus(`Lade Privat-KI … ${Math.round(f * 100)} %`));
  if (pc !== mine) return;
  pcStatus(`${pcName()} denkt …`);
  const hist = []; let size = 0;
  for (const m of pc.log.filter((x) => !x.err).slice().reverse()) { const c = (m.t || '') + (m.desc ? `\n[Bild: ${m.desc}]` : '') + (m.doc ? `\n[Dokument „${m.docName || ''}“: ${m.doc}]` : ''); if (!c.trim()) continue; size += c.length; if (hist.length >= 8 || size > 3000) break; hist.unshift({ role: m.me ? 'user' : 'assistant', content: c }); }
  const it = await w.createChatCompletion({ messages: [{ role: 'system', content: pcSystem() }, ...hist], max_tokens: { kurz: 120, mittel: 260, lang: 600 }[pcSet.len] || 200, temperature: clamp(+pcSet.temp || 0.7, 0, 1.5), ...PK_SAMPLING, stream: true });
  const m = { t: '…' }; const b = pcPush(m);
  let t = '';
  for await (const ch of it) { const d = ch && ch.choices && ch.choices[0] && ch.choices[0].delta; if (d && d.content) { t += d.content; if (pc === mine && b) { b.firstChild.textContent = t; $('pc-log').scrollTop = 1e9; } } }
  m.t = kiClean(t) || 'Hm, dazu fällt mir nichts ein.'; if (b) b.firstChild.textContent = m.t;
}
async function pcImage(jpeg, question) {
  const mine = pc;
  const url = 'data:image/jpeg;base64,' + b64(jpeg);
  const me = { t: question || '', me: true, img: url }; pcPush(me);
  if (wl) { try { await wl.exit(); } catch { /* egal */ } wl = null; }
  pcStatus(wv ? 'Schaue mir das Bild an …' : (chatMeta.vk ? 'Bild-KI startet …' : `Lade Bild-KI (einmal ${VK.mb} MB) …`));
  await vkLoad((f) => pcStatus(`Lade Bild-KI … ${Math.round(f * 100)} %`));
  if (pc !== mine) return;
  pcStatus('Schaue mir das Bild an …');
  const m = { t: '…' }; const b = pcPush(m);
  const d = await vkDescribe(jpeg, /[a-z]/i.test(question || '') && !/[äöüß]|\b(was|ist|das|der|die|wie|wer)\b/i.test(question) ? question : '', (t) => { if (pc === mine && b) { b.firstChild.textContent = t; $('pc-log').scrollTop = 1e9; } });
  me.desc = d; m.t = d || 'Ich erkenne leider nichts.'; if (b) b.firstChild.textContent = m.t;
}
let pcRunId = 0;
async function pcRun(fn) {
  if (pcBusy || !pc) return; pcBusy = true; const my = ++pcRunId; $('pc-form').classList.add('busy');
  try { await fn(); if (my !== pcRunId) return; if (pc) await pcSave(); }
  catch (e) {
    if (my !== pcRunId) return; /* dieser Versuch wurde inzwischen abgebrochen */
    if (pc) pcPush({ err: true, t: 'Das hat nicht geklappt: ' + (e && e.message ? e.message : 'unbekannter Fehler') + '. Vielleicht ist zu wenig Speicher frei: schließe andere Apps und versuch es nochmal.' }); logErr('Privat-Chat ' + pkModel().name + ': ' + String((e && e.message) || e), 'Privat-Chat'); }
  if (my !== pcRunId) return;
  pcBusy = false; $('pc-form').classList.remove('busy'); pcStatus('');
}
/* Anhang erst vorbereiten, dann mit Frage zusammen senden */
let pcAtt = null;
function pcAttShow() {
  const box = $('pc-att'); if (box.dataset.url) { URL.revokeObjectURL(box.dataset.url); box.dataset.url = ''; }
  if (!pcAtt) { box.hidden = true; box.innerHTML = ''; $('pc-in').placeholder = 'Schreib was …'; return; }
  let prev = '';
  if (pcAtt.kind === 'doc') prev = '<span class="pc-att-doc">📄</span>';
  else { const u = URL.createObjectURL(pcAtt.blob); box.dataset.url = u; prev = pcAtt.isVideo ? `<video src="${u}" muted playsinline></video>` : `<img src="${u}" alt="">`; }
  box.innerHTML = `${prev}<b>${esc(pcAtt.kind === 'doc' ? pcAtt.name : (pcAtt.isVideo ? 'Video' : 'Foto'))}</b><button id="pc-att-x" type="button" aria-label="Anhang entfernen">✕</button>`;
  box.hidden = false; $('pc-in').placeholder = 'Deine Frage dazu …';
  $('pc-att-x').onclick = () => { pcAtt = null; pcAttShow(); };
  $('pc-in').focus();
}
$('pc-form').onsubmit = (e) => {
  e.preventDefault(); const t = $('pc-in').value.trim(); if (!t && !pcAtt) return;
  if (PREVIEW) { toast('Geht nur auf dem iPhone-Link.'); return; }
  if (pcBusy) { toast('Warte kurz, die KI ist noch dran.'); return; }
  $('pc-in').value = ''; const a = pcAtt; pcAtt = null; pcAttShow();
  if (!a) { pcRun(() => pcText(t)); return; }
  if (a.kind === 'doc') {
    const cut = a.text.length > PC_DOC_MAX;
    if (cut) toast(`Die kleine KI liest nur den Anfang (${PC_DOC_MAX} Zeichen von ${a.text.length}).`, 4000);
    pcRun(() => pcText(t || 'Fass dieses Dokument kurz zusammen.', { docName: a.name + (cut ? ' (Anfang)' : ''), doc: a.text.slice(0, PC_DOC_MAX) }));
    return;
  }
  pcRun(async () => {
    let jpeg;
    if (a.isVideo) jpeg = await frameFromVideo(a.blob, 0.5);
    else { const img = await loadImage(a.blob); jpeg = await toSmallJpeg(img, img.naturalWidth, img.naturalHeight); }
    await pcImage(jpeg, t);
  });
};
async function pcSendBlob(blob, isVideo, fresh = false) {
  if (fresh && vaultKey && mode === 'sec') { // neu aufgenommen: sofort verschlüsselt in die geheime Mappe, nie in die Fotos-App
    try { pcStatus('Speichere verschlüsselt in der Mappe …'); if (isVideo) await saveMedia(blob, 'video'); else { const im = await loadImage(blob); await saveImage('photo', im, im.naturalWidth, im.naturalHeight); } }
    catch (e) { toast('Speichern ging nicht: ' + (e && e.message ? e.message : '')); }
    pcStatus('');
  }
  if (!pc) return;
  pcAtt = { kind: 'img', blob, isVideo }; pcAttShow();
}
$('pc-cam').onclick = () => openCamera('🔒 Privat-Chat · speichert verschlüsselt in: Geheime Mappe', (blob, isVid) => { if (pc) pcSendBlob(blob, isVid, true); });
$('pc-file').onchange = (e) => { const f = e.target.files[0]; e.target.value = ''; if (f && pc) pcSendBlob(f, (f.type || '').startsWith('video/'), true); };
$('pc-mappe').onclick = async (e) => {
  const list = (await allItems()).filter((x) => x.sec && x.kind === 'photo').sort((a, b) => b.t - a.t).slice(0, 60);
  if (!list.length) { toast('In deiner geheimen Mappe sind noch keine Fotos oder Videos.'); return; }
  openDetail(e.currentTarget, 'Aus der geheimen Mappe', `<div class="pc-pick">${list.map((x) => `<button type="button" data-pp="${esc(x.id)}"${x.media === 'video' ? ' class="vid"' : ''}><img alt=""></button>`).join('')}</div>`);
  const tmp = [];
  for (const x of list) { try { if (!x.thumb) continue; const u = URL.createObjectURL(new Blob([await unpack(x.thumb)], { type: 'image/jpeg' })); tmp.push(u); const im = document.querySelector(`[data-pp="${x.id}"] img`); if (im) im.src = u; } catch { /* egal */ } }
  $('detail-body').onclick = async (ev) => {
    const b = ev.target.closest('[data-pp]'); if (!b) return;
    const it = list.find((x) => x.id === b.dataset.pp); closeDetail(); setTimeout(() => tmp.forEach((u) => URL.revokeObjectURL(u)), 1000);
    try { pcSendBlob(new Blob([await unpack(it.main)], { type: it.mime || 'image/jpeg' }), it.media === 'video'); } catch { toast('Das lässt sich nicht öffnen.'); }
  };
};
/* Dokumente: Text wird auf dem iPhone herausgelesen (PDF mit pdf.js aus der App selbst), nie online */
const PC_DOC_MAX = 1500; // mehr schafft die kleine KI nicht auf einmal
let pdfjsP = null;
async function pdfText(buf) {
  if (!pdfjsP) pdfjsP = import(new URL('vendor/pdfjs/pdf.min.mjs', location.href).href).then((m) => { m.GlobalWorkerOptions.workerSrc = new URL('vendor/pdfjs/pdf.worker.min.mjs', location.href).href; return m; });
  const lib = await pdfjsP;
  const doc = await lib.getDocument({ data: new Uint8Array(buf), isEvalSupported: false }).promise;
  let out = '';
  for (let i = 1; i <= Math.min(doc.numPages, 30) && out.length < 20000; i++) { const pg = await doc.getPage(i); const tc = await pg.getTextContent(); out += tc.items.map((x) => x.str + (x.hasEOL ? '\n' : ' ')).join('') + '\n\n'; }
  try { await doc.destroy(); } catch { /* egal */ }
  return out.replace(/[ \t]+/g, ' ').replace(/\n{3,}/g, '\n\n').trim().slice(0, 20000);
}
function pcSendDoc(name, text) {
  text = (text || '').trim(); if (!text) { toast('In dem Dokument ist kein lesbarer Text (z. B. nur eingescannte Bilder).', 4000); return; }
  if (!pc) return; pcAtt = { kind: 'doc', name, text }; pcAttShow();
}
$('pc-doc').onclick = async (e) => {
  const notes = (await allItems()).filter((x) => x.sec && x.kind === 'note').sort((a, b) => b.t - a.t).slice(0, 40);
  const rows = [];
  for (const n of notes) { try { const c = JSON.parse(await unpackText(n.main)); rows.push([n.id, c.title || 'Ohne Titel']); } catch { /* egal */ } }
  openDetail(e.currentTarget, 'Dokument zeigen', `<div class="group list"><button id="pcd-file" class="cell btn-cell" type="button">📄 PDF oder Textdatei auswählen</button>${rows.map(([id, t]) => `<button type="button" class="cell btn-cell" data-pn="${esc(id)}">📝 ${esc(t)}</button>`).join('')}</div>`);
  $('pcd-file').onclick = () => { closeDetail(); pickUntil = Date.now() + 120000; $('pc-docfile').click(); };
  $('detail-body').onclick = async (ev) => {
    const b = ev.target.closest('[data-pn]'); if (!b) return; closeDetail();
    try { const c = JSON.parse(await unpackText((await getItem(b.dataset.pn)).main)); const tmp = document.createElement('div'); tmp.innerHTML = (c.html || '').replace(/<(br|\/p|\/div|\/li|\/tr)>/gi, '\n$&'); pcSendDoc(c.title || 'Notiz', tmp.textContent); }
    catch { toast('Die Notiz lässt sich nicht öffnen.'); }
  };
};
$('pc-docfile').onchange = async (e) => {
  const f = e.target.files[0]; e.target.value = ''; pickUntil = Date.now() + 3000; if (!f || !pc) return;
  if (f.size > 30 * 1024 * 1024) { toast('Die Datei ist zu groß (höchstens 30 MB).'); return; }
  try {
    pcStatus('Lese das Dokument …');
    const buf = await f.arrayBuffer();
    const isPdf = /pdf$/i.test(f.type) || /\.pdf$/i.test(f.name);
    const text = isPdf ? await pdfText(buf) : td.decode(buf).slice(0, 20000);
    const name = f.name.replace(/\.[^.]+$/, '').slice(0, 60) || 'Dokument';
    if (vaultKey && mode === 'sec' && text.trim()) { // als verschlüsselte Notiz in der geheimen Mappe ablegen
      const html = text.split(/\n{2,}/).map((p) => `<p>${esc(p).replace(/\n/g, '<br>')}</p>`).join('');
      await putItem({ id: newId(), t: Date.now(), kind: 'note', sec: true, folder: 'main', main: await packText(true, JSON.stringify({ title: '📄 ' + name, html })) });
    }
    pcStatus(''); pcSendDoc(name, text);
  } catch (err) { pcStatus(''); toast('Das Dokument lässt sich nicht lesen.'); logErr(err && err.message, 'Dokument'); }
};
$('pc-close').onclick = async () => { if (pc && !pcBusy) { try { await pcSave(); } catch { /* egal */ } } pcClose(); };
$('pc-set').onclick = (e) => {
  const p = pcSet;
  openDetail(e.currentTarget, 'Privat-KI einstellen', `
    <p class="foot">Nur für diesen privaten Chat. Alles leer, bis du etwas einträgst. Wird verschlüsselt in deiner geheimen Mappe gespeichert.</p>
    <div class="group list">
      <label class="cell col"><span>Name</span><input id="pcs-name" class="field" maxlength="30" placeholder="Privat-KI" value="${esc(p.name)}"></label>
      <label class="cell col"><span>Emoji</span><input id="pcs-emoji" class="field" maxlength="12" placeholder="z. B. 🦊" value="${esc(p.emoji)}"></label>
      <label class="cell col"><span>Wie soll sie sein? (deine eigene Anweisung)</span><textarea id="pcs-text" class="field" rows="5" maxlength="2000" placeholder="z. B. Du bist mein Tagebuch-Freund und fragst nach.">${esc(p.text)}</textarea></label>
      <div class="cell col"><span>Antwortlänge</span><div class="seg" id="pcs-len"><button data-l="">Egal</button><button data-l="kurz">Kurz</button><button data-l="mittel">Mittel</button><button data-l="lang">Lang</button></div></div>
      <label class="cell col"><span>Sprache</span><input id="pcs-lang" class="field" maxlength="30" placeholder="leer = Deutsch" value="${esc(p.lang)}"></label>
      <label class="cell col"><span>Kreativität <b id="pcs-tv"></b></span><input id="pcs-temp" type="range" min="0" max="1.5" step="0.1" value="${p.temp}"></label>
    </div>
    <p class="foot">Fest eingebaut: jugendfrei bleiben und ehrlich sagen, wenn sie etwas nicht weiß. Die Bild-KI kann man nicht einstellen, sie beschreibt nur auf Englisch. Welches Text-Modell benutzt wird, stellst du unter Einstellungen › KI ein (in Safari).</p>
    <button id="pcs-clear" class="btn" type="button">Diesen Chat leeren</button>`);
  let t = null;
  const save = () => {
    pcSet = { name: $('pcs-name').value, emoji: $('pcs-emoji').value.trim(), text: $('pcs-text').value, len: ($('pcs-len').querySelector('.on') || {}).dataset?.l || '', lang: $('pcs-lang').value, temp: +$('pcs-temp').value };
    $('pcs-tv').textContent = (+pcSet.temp).toFixed(1); $('pc-title').textContent = '🔒 ' + pcName();
    clearTimeout(t); t = setTimeout(() => pcStoreSet().catch(() => {}), 400);
  };
  $('pcs-len').querySelectorAll('button').forEach((b) => b.classList.toggle('on', b.dataset.l === p.len));
  $('pcs-tv').textContent = (+p.temp).toFixed(1);
  for (const id of ['pcs-name', 'pcs-emoji', 'pcs-text', 'pcs-lang', 'pcs-temp']) $(id).oninput = save;
  $('pcs-len').onclick = (ev) => { const b = ev.target.closest('button'); if (!b) return; $('pcs-len').querySelectorAll('button').forEach((x) => x.classList.toggle('on', x === b)); save(); };
  $('pcs-clear').onclick = async () => { const b = $('pcs-clear'); if (b.dataset.sure !== '1') { b.dataset.sure = '1'; b.textContent = 'Wirklich? Nochmal tippen (für immer weg)'; return; } if (!pc || pcBusy) return; pc.log = []; await pcSave(); closeDetail(); pcRender(); };
};
$('pc-new').onclick = () => pcOpen(null);

/* ---------------- Bild-Studio: Bilder erzeugen, gratis online (Pollinations) ----------------
   Nur im Arbeitsspeicher. Dauerhaft wird nur gespeichert, was man in die Mappe legt. */
const IS_STYLES = [
  ['Ohne', ''], ['📷 Foto', 'realistic photo, natural light, detailed'], ['🎬 Film', 'cinematic still, dramatic lighting, film grain'],
  ['🦸 Comic', 'comic book style, bold ink lines, vibrant colors'], ['🌸 Anime', 'anime style, cel shading, detailed background'],
  ['🧸 3D', '3d render, cute, soft lighting, pixar-like style'], ['👾 Pixel', 'pixel art, 16-bit, crisp pixels'],
  ['🎨 Aquarell', 'watercolor painting, soft paper texture'], ['🖼️ Ölbild', 'oil painting, visible brush strokes'],
  ['✏️ Skizze', 'pencil sketch, black and white, hand drawn'], ['🌃 Neon', 'neon cyberpunk, glowing lights, night'],
  ['🧱 Klötzchen', 'made of toy bricks, plastic, studio photo'], ['🏰 Fantasy', 'epic fantasy art, magical atmosphere'],
];
const IS_FMT = { q: [768, 768], h: [576, 1024], w: [1024, 576] }; // der Dienst verkleinert auf max. 768×768 Fläche, Seitenverhältnis bleibt
let isStyle = 0, isHist = [], isCur = null, isBusy = false;
/* Eigene Bild-Regeln: zusätzliche Wünsche und Verbote. Der Jugendschutz-Filter des Dienstes bleibt immer an. */
function imgRules() { return Object.assign({ avoid: '', always: '', defStyle: 0, defFmt: 'q', block: true }, chatMeta.imgRules || {}); }
function avoidList() { return imgRules().avoid.split(/[,;\n]+/).map((x) => x.trim()).filter(Boolean); }
$('is-rules').onclick = (e) => {
  const r = imgRules();
  openDetail(e.currentTarget, '⚙️ Meine Bild-Regeln', `
    <p class="foot">Deine eigenen Regeln für jedes Bild. Sie gelten zusätzlich: Der Jugendschutz-Filter des Gratis-Dienstes bleibt immer an und lässt sich nicht abschalten.</p>
    <div class="group list">
      <label class="cell col"><span>Das will ich NICHT sehen (mit Komma trennen)</span><textarea id="ir-avoid" class="field" rows="3" placeholder="z. B. Spinnen, Clowns, Blut">${esc(r.avoid)}</textarea></label>
      <label class="cell"><span>Bild gar nicht erst machen, wenn so ein Wort in meiner Beschreibung steht</span><input id="ir-block" type="checkbox" class="toggle"${r.block ? ' checked' : ''}></label>
      <label class="cell col"><span>Das soll IMMER dabei sein</span><textarea id="ir-always" class="field" rows="2" placeholder="z. B. bunte Farben, hell und freundlich">${esc(r.always)}</textarea></label>
      <div class="cell col"><span>Mein Standard-Stil</span><div id="ir-style" class="is-chips">${IS_STYLES.map(([n], i) => `<button type="button" data-i="${i}"${i === r.defStyle ? ' class="on"' : ''}>${esc(n)}</button>`).join('')}</div></div>
      <div class="cell col"><span>Mein Standard-Format</span><div class="seg" id="ir-fmt"><button data-f="q">Quadrat</button><button data-f="h">Hochformat</button><button data-f="w">Querformat</button></div></div>
    </div>
    <p class="foot">Ehrlich: Die Bild-KI hält sich nicht immer an „nicht sehen“. Die App schreibt es als Verbot in jeden Auftrag, aber ganz sicher ist das nicht.</p>`);
  $('ir-fmt').querySelectorAll('button').forEach((b) => b.classList.toggle('on', b.dataset.f === r.defFmt));
  const save = () => {
    chatMeta.imgRules = { avoid: $('ir-avoid').value, always: $('ir-always').value, block: $('ir-block').checked, defStyle: +(($('ir-style').querySelector('.on') || {}).dataset?.i || 0), defFmt: ($('ir-fmt').querySelector('.on') || {}).dataset?.f || 'q' };
    saveMeta();
  };
  for (const id of ['ir-avoid', 'ir-always']) $(id).oninput = save;
  $('ir-block').onchange = save;
  for (const id of ['ir-style', 'ir-fmt']) $(id).onclick = (ev) => { const b = ev.target.closest('button'); if (!b) return; $(id).querySelectorAll('button').forEach((x) => x.classList.toggle('on', x === b)); save(); applyImgDefaults(); };
};
function applyImgDefaults() {
  const r = imgRules(); isStyle = r.defStyle;
  $('is-style').querySelectorAll('button').forEach((x) => x.classList.toggle('on', +x.dataset.i === isStyle));
  $('is-fmt').querySelectorAll('button').forEach((x) => x.classList.toggle('on', x.dataset.f === r.defFmt));
}
function isInit() {
  if ($('is-style').childElementCount) return;
  isStyle = imgRules().defStyle;
  $('is-style').innerHTML = IS_STYLES.map(([n], i) => `<button type="button" data-i="${i}"${i === isStyle ? ' class="on"' : ''}>${esc(n)}</button>`).join('');
  applyImgDefaults();
  isRender();
}
$('is-style').onclick = (e) => { const b = e.target.closest('button'); if (!b) return; isStyle = +b.dataset.i; $('is-style').querySelectorAll('button').forEach((x) => x.classList.toggle('on', x === b)); };
for (const id of ['is-fmt', 'is-n']) $(id).onclick = (e) => { const b = e.target.closest('button'); if (b) $(id).querySelectorAll('button').forEach((x) => x.classList.toggle('on', x === b)); };
function isUrl(it) {
  const [w, h] = IS_FMT[it.fmt] || IS_FMT.q;
  return `${IMG_URL}${encodeURIComponent(it.prompt)}?width=${w}&height=${h}&seed=${it.seed}&nologo=true&private=true&safe=true${it.retry ? '&r=' + it.retry : ''}`;
}
function isBlocked() {
  if (PREVIEW) return 'In der Vorschau geht das nicht, nur auf dem iPhone-Link.';
  if (navigator.onLine === false) return 'Du bist offline. Bilder werden online erzeugt.';
  if (kiMode() !== 'fast') return 'Bilder werden online erzeugt. Das geht nur, wenn die KI auf „Schnell“ steht (Einstellungen › KI von Chatyashhehi). Im Modus Privat oder Aus geht nichts ins Internet.';
  return '';
}
async function isEnglish(txt) { // Bild-KIs verstehen Englisch am besten. Klappt das Übersetzen nicht, geht es auf Deutsch weiter.
  try {
    const t = await fastKI([{ role: 'system', content: 'Translate the user\'s image idea into a short, vivid English image prompt (max 40 words). Keep every detail. Output only the prompt.' }, { role: 'user', content: txt }], null, { ms: 15000 });
    return t.replace(/^["'„]|["'“]$/g, '').trim().slice(0, 400) || txt;
  } catch { return txt; }
}
// Bilder nacheinander laden: der Gratis-Dienst erlaubt nur ein Bild alle 45 Sekunden
function isLoad(it, img) {
  const tile = () => img.parentElement;
  imgFetch(isUrl(it), (sec) => { if (tile()) tile().dataset.msg = sec > 1 ? `In der Warteschlange: noch ${sec} s` : 'Wird gemalt …'; })
    .then((o) => { it.ok = true; it.fail = false; img.src = o.url; if (tile()) tile().classList.remove('wait'); },
      () => { it.fail = true; if (tile()) { tile().classList.remove('wait'); tile().classList.add('fail'); tile().dataset.msg = 'Ging nicht. Tippen = nochmal'; } });
}
function isTile(it) {
  const d = document.createElement('button'); d.type = 'button'; d.className = 'is-tile wait ' + it.fmt; d.dataset.msg = 'Wird gemalt …';
  const img = document.createElement('img'); img.alt = it.text; d.appendChild(img);
  d.onclick = () => {
    if (it.fail) { it.fail = false; it.retry = (it.retry || 0) + 1; d.classList.remove('fail'); d.classList.add('wait'); d.dataset.msg = 'Wird gemalt …'; isLoad(it, img); return; }
    if (it.ok) isOpen(it);
  };
  it.img = img; return d;
}
function isRender() {
  const g = $('is-grid'); g.innerHTML = ''; isHead();
  for (const it of isHist) { const t = isTile(it); g.appendChild(t); if (it.ok) { t.classList.remove('wait'); isLoad(it, it.img); } else if (!it.fail) isLoad(it, it.img); else { t.classList.add('fail'); t.dataset.msg = 'Ging nicht. Tippen = nochmal'; } }
}
async function isMake(text, opts = {}) {
  const why = isBlocked(); if (why) { toast(why, 4500); return; }
  if (isBusy) return; isBusy = true; $('is-go').disabled = true; $('is-go').textContent = 'Bereite vor …';
  try {
    const R = imgRules(), av = avoidList();
    if (R.block && av.length) { const low = text.toLowerCase(); const stem = (w) => { w = w.toLowerCase(); return w.length > 4 ? w.replace(/(en|er|e|n|s)$/, '') : w; }; const hit = av.find((w) => low.includes(w.toLowerCase()) || low.includes(stem(w))); if (hit) { toast(`„${hit}“ steht auf deiner Nicht-sehen-Liste. Ändere die Beschreibung oder deine Regeln.`, 4500); return; } }
    const full = R.always.trim() ? `${text}, ${R.always.trim()}` : text;
    const st = IS_STYLES[opts.style != null ? opts.style : isStyle][1];
    const en0 = opts.en || ((kiLeft('text') === 0 && !kiWaiting.text) ? await isEnglish(full) : full); // Übersetzen nur, wenn die Text-KI gerade frei ist
    const en = en0;
    const prompt = (st ? `${en}, ${st}` : en) + (av.length ? `. Do NOT show: ${av.join(', ')}` : '');
    const fmt = opts.fmt || ($('is-fmt').querySelector('.on') || {}).dataset?.f || 'q';
    const n = opts.n || +(($('is-n').querySelector('.on') || {}).dataset?.n || 2);
    const fresh = [];
    for (let i = 0; i < n; i++) fresh.push({ id: newId(), text, en, prompt, style: opts.style != null ? opts.style : isStyle, fmt, seed: opts.seed != null && i === 0 ? opts.seed : Math.floor(Math.random() * 1e9) });
    isHist = fresh.concat(isHist).slice(0, 24);
    const g = $('is-grid');
    for (const it of fresh.slice().reverse()) { const t = isTile(it); g.insertBefore(t, g.firstChild); }
    for (const it of fresh) isLoad(it, it.img);
    while (g.children.length > 24) g.lastChild.remove();
    isHead();
    g.scrollIntoView({ behavior: 'smooth', block: 'start' });
  } finally { isBusy = false; $('is-go').disabled = false; $('is-go').textContent = '🎨 Bilder erzeugen'; }
}
$('is-go').onclick = () => { const t = $('is-in').value.trim(); if (!t) { toast('Schreib erst, was auf dem Bild sein soll.'); $('is-in').focus(); return; } $('is-in').blur(); isMake(t); };
$('is-magic').onclick = async () => {
  const v = $('is-in').value.trim(); if (!v) { toast('Schreib erst kurz deine Idee, z. B. „Drache im Schnee“.'); return; }
  const why = isBlocked(); if (why) { toast(why, 4500); return; }
  const b = $('is-magic'); b.disabled = true; b.classList.add('busy');
  try {
    const t = await fastKI([{ role: 'system', content: 'Mach aus der Bild-Idee eine genaue, lebendige Bildbeschreibung auf Deutsch: 1 bis 2 Sätze mit Motiv, Umgebung, Licht, Stimmung und Details. Jugendfrei. Nur die Beschreibung.' }, { role: 'user', content: v }], null, { ms: 20000 });
    $('is-in').value = shortText(t.replace(/\s+/g, ' ').trim(), 400);
  } catch { toast('Die Gratis-KI antwortet gerade nicht.'); }
  b.disabled = false; b.classList.remove('busy');
};
function isOpen(it) {
  isCur = it; const c = imgBlobs.get(isUrl(it)); $('is-img').src = c ? c.url : ''; $('is-cap').textContent = shortText(it.text, 40);
  $('is-save').disabled = false; $('is-save').textContent = 'In Mappe speichern'; $('is-ov').hidden = false;
}
$('is-close').onclick = () => { $('is-ov').hidden = true; isCur = null; };
$('is-save').onclick = () => { if (isCur) saveChatImage(isUrl(isCur), $('is-save')); };
$('is-again').onclick = () => { const it = isCur; if (!it) return; $('is-ov').hidden = true; isMake(it.text, { en: it.en, style: it.style, fmt: it.fmt, n: 2 }); };
$('is-edit').onclick = async () => {
  const it = isCur; if (!it) return;
  const ch = await ask({ title: 'Bild ändern', text: 'Was soll anders sein? Gleicher Startwert, damit es ähnlich bleibt.', placeholder: 'z. B. mit Sonnenbrille, nachts, in Blau' });
  if (!ch || !ch.trim()) return;
  $('is-ov').hidden = true; const text = `${it.text}, ${ch.trim()}`; $('is-in').value = text;
  isMake(text, { style: it.style, fmt: it.fmt, n: 1, seed: it.seed });
};
function isDrop(it) { const k = isUrl(it), c = imgBlobs.get(k); if (c) { try { URL.revokeObjectURL(c.url); } catch { /* egal */ } imgBlobs.delete(k); } }
function isHead() { const n = isHist.length; $('is-gridhead').hidden = !n; $('is-count').textContent = n === 1 ? '1 Bild' : n + ' Bilder'; }
$('is-del').onclick = () => { const it = isCur; if (!it) return; isDrop(it); isHist = isHist.filter((x) => x !== it); $('is-ov').hidden = true; isCur = null; isRender(); toast('Bild gelöscht'); };
$('is-clear').onclick = () => {
  const b = $('is-clear'); if (b.dataset.sure !== '1') { b.dataset.sure = '1'; b.textContent = 'Wirklich alle? Nochmal tippen'; setTimeout(() => { b.dataset.sure = ''; b.textContent = 'Alle löschen'; }, 4000); return; }
  b.dataset.sure = ''; b.textContent = 'Alle löschen'; isHist.forEach(isDrop); isHist = []; isRender(); toast('Alle Bilder gelöscht');
};
$('is-share').onclick = async () => {
  if (!isCur) return;
  try {
    const o = await imgFetch(isUrl(isCur)); const f = new File([o.blob], 'bild.jpg', { type: 'image/jpeg' });
    if (navigator.canShare && navigator.canShare({ files: [f] })) { await navigator.share({ files: [f] }); return; }
    const a = document.createElement('a'); a.href = URL.createObjectURL(f); a.download = f.name; a.click();
  } catch (e) { if (e && e.name !== 'AbortError') toast('Teilen ging gerade nicht.'); }
};

/* Zeichenvideos: die KI zeichnet eine kurze Animation als Code (SVG/Canvas), läuft abgeschottet wie die Code-KI */
const VIDEO_RE = /^(?:(?:mach|mache|erstell|erstelle|generier|generiere|zeig|zeige)\s+(?:mir\s+)?(?:bitte\s+)?(?:ein(?:e|en)?\s+)?)?(?:zeichen)?(?:video|animation|film|clip)\s*(?:von|vom|über|mit|:)\s*(.{2,})$/i;
function videoAsk(txt) { const m = txt.trim().match(VIDEO_RE); return m ? m[1].replace(/[?!.]+$/, '').replace(/^(?:ein(?:e|em|en|er)?|der|die|das|dem|den)\s+/i, '').trim() : null; }
const ANIM_SYS = [
  'Du bist ein Animations-Künstler. Antworte NUR mit einem einzigen, vollständigen HTML-Dokument in einem ```html Codeblock, ohne Erklärung.',
  'Erstelle ein kurzes Zeichenvideo: eine flüssige, schön gezeichnete Animation mit SVG oder Canvas und JavaScript/CSS-Animation, etwa 8 bis 15 Sekunden lang, danach läuft sie in Schleife.',
  'Figuren und Hintergrund aus Formen gezeichnet, kräftige Farben, mit Bewegung und einer kleinen Handlung. Kurze deutsche Texteinblendungen sind erlaubt.',
  'Das Bild füllt das ganze Fenster (quadratisch oder Hochformat), keine Knöpfe nötig. Keine externen Dateien, Bibliotheken, Bilder-URLs oder Internet. Jugendfrei. Höchstens etwa 200 Zeilen.',
  'Schreib NACH dem HTML-Codeblock einen zweiten Block ```text mit einem kurzen deutschen Sprechtext (2 bis 4 Sätze) für eine Erzählerstimme, passend zur Animation.',
].join(' ');
async function videoReply(what) {
  if (PREVIEW) return { t: 'Zeichenvideos gehen in der Vorschau nicht, nur auf dem iPhone-Link.' };
  if (navigator.onLine === false) return { t: 'Für Zeichenvideos brauche ich Internet.' };
  $('chat-status').textContent = 'zeichnet ein Video …';
  try {
    const raw = await fastKI([{ role: 'system', content: ANIM_SYS }, { role: 'user', content: `Zeichenvideo: ${what}` }], (sec) => ($('chat-status').textContent = kiWaitText(sec)), { raw: true, ms: 120000 });
    const html = extractHtml(String(raw));
    if (!html) throw new Error('kein Code');
    const nar = String(raw).match(/```(?:text|txt)\s*([\s\S]*?)```/i);
    return { t: `„${what}“ 🎬`, anim: html, say: nar ? nar[1].trim().slice(0, 600) : '', tag: 'Zeichenvideo · von der KI gezeichnet' };
  } catch {
    return { t: 'Das Zeichenvideo hat diesmal nicht geklappt. Die Gratis-KI ist manchmal überlastet. Probier es gleich nochmal.' };
  }
}

/* ---------------- Stimme: iOS-Sprachausgabe (gratis, offline), jederzeit änderbar, auch beim Sprechen ---------------- */
const voiceCfg = () => Object.assign({ name: '', pitch: 1, rate: 1, auto: false }, chatMeta.voice || {});
let vq = null; // { parts, i, cur }
function allVoices() { try { return speechSynthesis.getVoices(); } catch { return []; } }
function sortedVoices() { const v = allVoices(); return v.filter((x) => /^de/i.test(x.lang)).concat(v.filter((x) => !/^de/i.test(x.lang))); }
function voiceUnlock() { // iOS: Sprache erst nach einem Tippen erlaubt
  if (!('speechSynthesis' in window) || voiceUnlock.done || !voiceCfg().auto) return;
  try { const u = new SpeechSynthesisUtterance(' '); u.volume = 0; speechSynthesis.speak(u); voiceUnlock.done = true; } catch { /* egal */ }
}
function speak(text) {
  if (!('speechSynthesis' in window)) { toast('Dieses Gerät kann nicht vorlesen.'); return; }
  text = String(text || '').replace(/[*_#`>]/g, '').trim(); if (!text) return;
  stopSpeak();
  vq = { parts: (text.match(/[^.!?…]+[.!?…]*/g) || [text]).map((x) => x.trim()).filter(Boolean), i: 0, cur: null };
  speakNext();
}
function speakNext() {
  if (!vq || vq.i >= vq.parts.length) { vq = null; return; }
  const c = voiceCfg(); const u = new SpeechSynthesisUtterance(vq.parts[vq.i]);
  const v = allVoices().find((x) => x.name === c.name) || sortedVoices()[0];
  if (v) { u.voice = v; u.lang = v.lang; } else u.lang = 'de-DE';
  u.pitch = c.pitch; u.rate = c.rate;
  u.onend = () => { if (vq && vq.cur === u) { vq.i++; speakNext(); } };
  vq.cur = u; speechSynthesis.speak(u);
}
function stopSpeak() { if (vq) vq.cur = null; vq = null; try { speechSynthesis.cancel(); } catch { /* egal */ } }
function voiceChanged() { // neue Einstellung gilt sofort, ab dem aktuellen Satz
  saveMeta();
  if (vq) { const keep = vq; keep.cur = null; try { speechSynthesis.cancel(); } catch { /* egal */ } vq = keep; speakNext(); }
}
function openVoice(fromEl) {
  const c = voiceCfg(); const vs = sortedVoices();
  const opts = vs.length ? vs.map((v) => `<option value="${esc(v.name)}"${v.name === c.name ? ' selected' : ''}>${esc(v.name)} (${esc(v.lang)})</option>`).join('') : '<option value="">Standard-Stimme</option>';
  openDetail(fromEl, 'Stimme', `
    <div class="group list voice-box">
      <label class="cell col"><span>Stimme</span><select id="vc-name" class="field">${opts}</select></label>
      <label class="cell col"><span>Tonhöhe <b id="vc-pv"></b></span><input id="vc-pitch" type="range" min="0.5" max="2" step="0.1" value="${c.pitch}"></label>
      <label class="cell col"><span>Tempo <b id="vc-rv"></b></span><input id="vc-rate" type="range" min="0.5" max="1.8" step="0.1" value="${c.rate}"></label>
      <label class="cell"><span>Antworten automatisch vorlesen</span><input id="vc-auto" type="checkbox" class="toggle"${c.auto ? ' checked' : ''}></label>
    </div>
    <div class="code-btns"><button id="vc-test" type="button" class="btn primary">Probe hören</button><button id="vc-stop" type="button" class="btn plain">Stopp</button></div>
    <p class="foot">Die Stimme kommt vom iPhone selbst: gratis, auch ohne Internet. Du kannst sie auch ändern, während gerade vorgelesen wird. Mehr Stimmen: iPhone-Einstellungen › Bedienungshilfen › Gesprochene Inhalte › Stimmen.</p>`);
  const show = () => { $('vc-pv').textContent = Number($('vc-pitch').value).toFixed(1); $('vc-rv').textContent = Number($('vc-rate').value).toFixed(1) + '×'; };
  const upd = () => { chatMeta.voice = { name: $('vc-name').value, pitch: +$('vc-pitch').value, rate: +$('vc-rate').value, auto: $('vc-auto').checked }; show(); voiceChanged(); };
  show();
  $('vc-name').onchange = upd; $('vc-pitch').onchange = upd; $('vc-rate').onchange = upd; $('vc-auto').onchange = upd;
  $('vc-pitch').oninput = show; $('vc-rate').oninput = show;
  $('vc-test').onclick = () => speak('Hallo! So klinge ich jetzt. Du kannst meine Stimme jederzeit ändern.');
  $('vc-stop').onclick = stopSpeak;
}
if ('speechSynthesis' in window) { try { speechSynthesis.onvoiceschanged = () => {}; allVoices(); } catch { /* egal */ } }
$('chat-voice').onclick = (e) => openVoice(e.currentTarget);
$('btn-voice').onclick = (e) => openVoice(e.currentTarget);
$('btn-persona').onclick = (e) => {
  const p = persona();
  openDetail(e.currentTarget, 'KI-Charakter', `
    <p class="foot">Hier legst du selbst fest, wie die KI ist. Alles ist leer, bis du etwas einträgst. Gilt für die schnelle und die Privat-KI.</p>
    <div class="group list">
      <label class="cell col"><span>Name</span><input id="pe-name" class="field" maxlength="30" placeholder="Chatyashhehi" value="${esc(p.name)}"></label>
      <label class="cell col"><span>Emoji</span><input id="pe-emoji" class="field" maxlength="12" placeholder="z. B. 🤖" value="${esc(p.emoji)}"></label>
      <label class="cell col"><span>Wie soll sie sein? (deine eigene Anweisung)</span><textarea id="pe-text" class="field" rows="5" maxlength="2000" placeholder="z. B. Du bist ein Weltraum-Fan und erklärst alles mit Planeten.">${esc(p.text)}</textarea></label>
      <div class="cell col"><span>Vorlagen zum Antippen (fügen Text oben ein)</span><div id="pe-tpl" class="is-chips">${PERSONA_TPL.map(([n], i) => `<button type="button" data-i="${i}">${esc(n)}</button>`).join('')}</div></div>
      <div class="cell col"><span>Antwortlänge</span><div class="seg" id="pe-len"><button data-l="">Egal</button><button data-l="kurz">Kurz</button><button data-l="mittel">Mittel</button><button data-l="lang">Lang</button></div></div>
      <label class="cell col"><span>Sprache</span><input id="pe-lang" class="field" maxlength="30" placeholder="leer = wie du schreibst" value="${esc(p.lang)}"></label>
      <label class="cell col"><span>Kreativität <b id="pe-tv"></b></span><input id="pe-temp" type="range" min="0" max="1.5" step="0.1" value="${p.temp}"></label>
    </div>
    <p class="foot">Kreativität wirkt nur bei der Privat-KI (die schnelle Gratis-KI ignoriert sie). Fest eingebaut und nicht abschaltbar: jugendfrei bleiben und ehrlich sagen, wenn sie etwas nicht weiß. Außerdem hat jede KI eigene Regeln, die man nicht ausschalten kann.</p>
    <button id="pe-reset" class="btn" type="button">Alles zurücksetzen</button>`);
  const save = () => {
    chatMeta.persona = { name: $('pe-name').value, emoji: $('pe-emoji').value.trim(), text: $('pe-text').value, len: ($('pe-len').querySelector('.on') || {}).dataset?.l || '', lang: $('pe-lang').value, temp: +$('pe-temp').value };
    saveMeta(); $('pe-tv').textContent = (+$('pe-temp').value).toFixed(1); renderBotName();
  };
  $('pe-len').querySelectorAll('button').forEach((b) => b.classList.toggle('on', b.dataset.l === p.len));
  $('pe-tv').textContent = (+p.temp).toFixed(1);
  for (const id of ['pe-name', 'pe-emoji', 'pe-text', 'pe-lang', 'pe-temp']) $(id).oninput = save;
  $('pe-len').onclick = (ev) => { const b = ev.target.closest('button'); if (!b) return; $('pe-len').querySelectorAll('button').forEach((x) => x.classList.toggle('on', x === b)); save(); };
  $('pe-tpl').onclick = (ev) => { const b = ev.target.closest('button'); if (!b) return; const t = PERSONA_TPL[+b.dataset.i][1]; const ta = $('pe-text'); ta.value = (ta.value.trim() ? ta.value.trim() + ' ' : '') + t; save(); };
  $('pe-reset').onclick = () => { delete chatMeta.persona; saveMeta(); renderBotName(); closeDetail(); toast('Zurückgesetzt'); };
};
function renderBotName() { const b = document.querySelector('.chat-head b'); if (b) b.textContent = botName(); }
renderBotName();

/* ---------------- PDF: Notizen (und KI-Texte) lokal als PDF, ohne Internet ---------------- */
let jspdfP = null;
function loadJsPdf() {
  if (window.jspdf) return Promise.resolve(window.jspdf);
  if (!jspdfP) jspdfP = new Promise((res, rej) => { const sc = document.createElement('script'); sc.src = 'vendor/jspdf.umd.min.js'; sc.onload = () => res(window.jspdf); sc.onerror = () => { jspdfP = null; rej(new Error('jsPDF')); }; document.head.appendChild(sc); });
  return jspdfP;
}
const pdfTxt = (x) => String(x || '').replace(/☐/g, '[ ]').replace(/☑|✅/g, '[x]').replace(/[\u{1F000}-\u{1FFFF}\u{2600}-\u{27BF}\u{FE0F}\u{200D}]/gu, '').replace(/[“”„]/g, '"').replace(/[‘’‚]/g, "'").replace(/[–—]/g, '-').replace(/…/g, '...').replace(/ /g, ' ');
async function notePdf(title, root) {
  let lib; try { lib = await loadJsPdf(); } catch { toast('PDF konnte nicht vorbereitet werden.'); return; }
  const doc = new lib.jsPDF({ unit: 'mm', format: 'a4' });
  const W = 210, M = 18, CW = W - 2 * M; let y = M;
  const need = (h) => { if (y + h > 297 - M) { doc.addPage(); y = M; } };
  const text = (t, size = 11, style = 'normal', indent = 0, gap = 1.5) => {
    t = pdfTxt(t).trim(); if (!t) return;
    doc.setFont('helvetica', style); doc.setFontSize(size);
    const lines = doc.splitTextToSize(t, CW - indent); const lh = size * 0.42;
    for (const ln of lines) { need(lh); doc.text(ln, M + indent, y + lh * 0.8); y += lh; }
    y += gap;
  };
  text(title, 20, 'bold', 0, 3);
  doc.setDrawColor(200); doc.line(M, y, W - M, y); y += 5;
  const imgOut = (img) => {
    if (!img.src || !img.src.startsWith('data:image')) return;
    const w = img.naturalWidth || 1000, h = img.naturalHeight || 600; const iw = Math.min(CW, 120 * (w / Math.max(w, h)) * 1.4), ih = iw * h / w;
    need(ih + 3); try { doc.addImage(img.src, img.src.includes('png') ? 'PNG' : 'JPEG', M, y, iw, ih); } catch { /* egal */ } y += ih + 3;
  };
  const tableOut = (tb) => {
    const rows = [...tb.rows].map((r) => [...r.cells].map((c) => pdfTxt(c.innerText).trim()));
    const n = Math.max(1, ...rows.map((r) => r.length)); const cw = CW / n;
    doc.setFontSize(10); doc.setDrawColor(170);
    rows.forEach((r, ri) => {
      doc.setFont('helvetica', ri === 0 ? 'bold' : 'normal');
      const cells = r.map((c) => doc.splitTextToSize(c || ' ', cw - 3));
      const h = Math.max(...cells.map((c) => c.length)) * 4.3 + 3;
      need(h);
      for (let i = 0; i < n; i++) { doc.rect(M + i * cw, y, cw, h); (cells[i] || []).forEach((ln, k) => doc.text(ln, M + i * cw + 1.5, y + 4.5 + k * 4.3)); }
      y += h;
    });
    y += 3;
  };
  const walk = (el, indent = 0) => {
    for (const nd of el.childNodes) {
      if (nd.nodeType === 3) { text(nd.textContent, 11, 'normal', indent); continue; }
      if (nd.nodeType !== 1) continue;
      const tg = nd.tagName;
      if (tg === 'H1' || tg === 'H2' || tg === 'H3') text(nd.innerText, tg === 'H3' ? 13 : 15, 'bold', indent, 2);
      else if (tg === 'TABLE') tableOut(nd);
      else if (tg === 'IMG') imgOut(nd);
      else if (tg === 'UL' || tg === 'OL') [...nd.children].forEach((li, i) => {
        const box = li.querySelector('input[type=checkbox]');
        const mark = box ? (box.checked ? '[x] ' : '[ ] ') : tg === 'OL' ? `${i + 1}. ` : '- ';
        if (li.querySelector('img,table')) walk(li, indent + 5); else text(mark + li.innerText, 11, 'normal', indent + 4, 0.6);
      });
      else if (nd.querySelector && nd.querySelector('table,img,ul,ol,h2,h3')) walk(nd, indent);
      else if (tg === 'BR') y += 2;
      else text(nd.innerText, 11, /^(B|STRONG)$/.test(tg) ? 'bold' : 'normal', indent);
    }
  };
  walk(root);
  const file = (pdfTxt(title).replace(/[^\w äöüÄÖÜß-]/g, '').trim() || 'Notiz') + '.pdf';
  const blob = doc.output('blob');
  const f = new File([blob], file, { type: 'application/pdf' });
  try {
    if (navigator.canShare && navigator.canShare({ files: [f] })) { await navigator.share({ files: [f], title: file }); return; }
  } catch (e) { if (e && e.name === 'AbortError') return; }
  const a = document.createElement('a'); a.href = URL.createObjectURL(blob); a.download = file; document.body.appendChild(a); a.click();
  setTimeout(() => { URL.revokeObjectURL(a.href); a.remove(); }, 4000);
}

/* „PDF über …“ im Chat: die KI schreibt den Inhalt, er landet als bearbeitbare Notiz in der Mappe */
const PDF_RE = /^(?:(?:mach|mache|erstell|erstelle|schreib|schreibe|generier|generiere)\s+(?:mir\s+)?(?:bitte\s+)?(?:ein(?:e|en)?\s+)?)?pdf\s*(?:über|ueber|von|zu|zum|zur|:)\s*(.{2,})$/i;
function pdfAsk(txt) { const m = txt.trim().match(PDF_RE); return m ? m[1].replace(/[?!.]+$/, '').trim() : null; }
const PDF_SYS = 'Du schreibst kurze, gut verständliche Info-Blätter auf Deutsch für Jugendliche. Antworte NUR mit HTML-Bausteinen (kein <html>, kein <body>, kein Codeblock): <h2> für Zwischenüberschriften, <p> für Absätze, <ul><li> für Listen und, wenn sinnvoll, eine kleine <table> mit Kopfzeile. Etwa eine A4-Seite. Sachlich richtig; wenn du unsicher bist, schreib es dazu. Keine Emojis.';
function cleanAiHtml(h) {
  const t = document.createElement('template'); t.innerHTML = String(h).replace(/```(?:html)?/gi, '');
  const ok = new Set(['H2', 'H3', 'P', 'UL', 'OL', 'LI', 'TABLE', 'THEAD', 'TBODY', 'TR', 'TH', 'TD', 'B', 'STRONG', 'I', 'EM', 'BR']);
  const clean = (el) => { [...el.children].forEach((c) => { if (/^(SCRIPT|STYLE|IFRAME|OBJECT|EMBED|SVG|TEMPLATE|NOSCRIPT)$/.test(c.tagName)) c.remove(); else if (!ok.has(c.tagName)) { c.replaceWith(...c.childNodes); } else { [...c.attributes].forEach((a) => c.removeAttribute(a.name)); } }); [...el.children].forEach(clean); };
  clean(t.content); clean(t.content);
  const d = document.createElement('div'); d.appendChild(t.content); return d.innerHTML;
}
async function pdfReply(topic) {
  if (PREVIEW) return { t: 'PDFs mit KI-Inhalt gehen in der Vorschau nicht, nur auf dem iPhone-Link. Eigene Notizen kannst du aber jederzeit in der Mappe als PDF teilen.' };
  if (navigator.onLine === false) return { t: 'Für den KI-Text brauche ich Internet. Eigene Notizen kannst du in der Mappe auch offline als PDF teilen.' };
  $('chat-status').textContent = 'schreibt dein PDF …';
  let html;
  try { html = cleanAiHtml(await fastKI([{ role: 'system', content: PDF_SYS }, { role: 'user', content: `Thema: ${topic}` }], null, { raw: true, ms: 90000 })); }
  catch { return { t: 'Das PDF hat diesmal nicht geklappt. Die Gratis-KI ist manchmal überlastet. Probier es gleich nochmal.' }; }
  if (!html.replace(/<[^>]+>/g, '').trim()) return { t: 'Die KI hat leider nichts Brauchbares geschrieben. Versuch es nochmal.' };
  const title = topic[0].toUpperCase() + topic.slice(1);
  const item = { id: newId(), t: Date.now(), kind: 'note', sec: false };
  item.main = await packText(false, JSON.stringify({ title, html }));
  await putItem(item);
  return { t: `Fertig: „${title}“ liegt als Notiz in deiner Mappe. Dort kannst du alles von Hand ändern, Tabellen anpassen oder reinmalen und dann als PDF teilen.`, note: item.id, tag: 'PDF-Text von der KI · kann sich irren' };
}

/* ---------------- Coach: bei jedem Öffnen ein ehrlicher, freundlicher Spruch zum Tag ---------------- */
const COACH_KEY = 'coach.v1';
function coachStats() {
  const d = today(); const y = new Date(); y.setDate(y.getDate() - 1);
  const yd = S.days[dayStr(y)];
  const apps = Object.entries(d.apps || {}).sort((a, b) => b[1] - a[1]).filter((x) => x[1] >= 1).map(([id, m]) => `${appName(id)} ${Math.round(m)} Min`);
  return { min: Math.round(d.yt), goal: S.settings.goal, level: Math.round(S.level), resist: d.resist || 0, opens: d.opens || 0, hour: new Date().getHours(), yMin: yd ? Math.round(yd.yt) : null, streak: streak(), apps };
}
function coachSig(st) {
  const part = st.hour < 11 ? 'm' : st.hour < 17 ? 'n' : st.hour < 22 ? 'a' : 's';
  return [dayStr(), Math.floor(st.min / 5), st.resist, Math.floor(st.level / 10), part].join('|');
}
function coachTemplate(st) {
  const { min, goal, resist, hour } = st; let t;
  if (hour >= 22) t = min > goal ? `Heute waren es ${min} Minuten, mehr als dein Ziel. Jetzt Handy weg und schlafen, morgen gibt's +50 %.` : 'Es ist spät. Handy weg und schlafen, das ist das beste Training für dein Gehirn.';
  else if (min === 0) t = hour < 11 ? 'Guten Morgen! Noch 0 Minuten heute. Starte mit was Echtem: frühstücken, Musik, raus.' : 'Heute noch keine Minute in deinen Apps. Stark, dein Gehirn feiert dich!';
  else if (min <= goal / 2) t = `Läuft gut: ${min} von ${goal} Minuten. So bleibt dein Gehirn fit.`;
  else if (min <= goal) t = `Du bist bei ${min} von ${goal} Minuten. Ab jetzt wird's knapp. Wie wär's mit 20 Minuten draußen?`;
  else if (min < goal * 2) t = `Heute warst du nicht so gut: ${min} Minuten, dein Ziel war ${goal}. Geh mal raus an die frische Luft, das tut deinem Gehirn gut.`;
  else t = `Ehrlich: ${min} Minuten heute ist viel. Handy weg und raus, Freunde treffen oder Sport machen. Morgen gibt's +50 %.`;
  if (resist && hour < 22) t += ` Und du hast ${resist}× widerstanden. Respekt!`;
  else if (st.yMin !== null && min > 0 && min < st.yMin - 10) t += ' Weniger als gestern, gut so.';
  return t;
}
async function coachFromKI(st) {
  const info = `Uhrzeit: ${st.hour} Uhr. Heute in Apps: ${st.min} Minuten (Ziel: höchstens ${st.goal}). ${st.apps.length ? 'Davon: ' + st.apps.join(', ') + '. ' : ''}Gehirn-Level: ${st.level} %. Heute ${st.opens}× eine App geöffnet, ${st.resist}× widerstanden. ${st.yMin !== null ? 'Gestern: ' + st.yMin + ' Minuten. ' : ''}${st.streak ? 'Serie im Ziel: ' + st.streak + ' Tage.' : ''}`;
  const sys = 'Du bist ein freundlicher, ehrlicher Gesundheits-Coach in einer Bildschirmzeit-App für Jugendliche. Schreib genau einen kurzen Coach-Spruch (höchstens 2 Sätze, unter 200 Zeichen) auf Deutsch in Du-Form. Sag ehrlich, wie der Tag bisher läuft, ohne zu beschämen, und gib einen konkreten, machbaren Tipp passend zur Uhrzeit (z. B. rausgehen, Freunde treffen, Sport, lesen, schlafen). Keine Emojis außer höchstens einem. Keine Anführungszeichen.';
  const t = await fastKI([{ role: 'system', content: sys }, { role: 'user', content: info }], null, { noQueue: true });
  return shortText(t.replace(/^["„]|["“]$/g, ''), 240);
}
let coachBusy = false;
async function showCoach(force) {
  const box = $('coach'); if (!box || STANDALONE) return;
  const st = coachStats(); const sig = coachSig(st);
  let cache = {}; try { cache = JSON.parse(localStorage.getItem(COACH_KEY) || '{}'); } catch { cache = {}; }
  const useKI = !PREVIEW && kiMode() === 'fast' && chatMeta.coachKi && navigator.onLine !== false; // Privat/Aus: nur Vorlagen, nichts geht raus
  const fromCache = !force && cache.sig === sig && cache.t;
  $('coach-txt').textContent = fromCache ? cache.t : coachTemplate(st);
  $('coach-tag').textContent = fromCache && cache.ki ? '· KI' : '';
  box.hidden = false; box.classList.remove('show'); void box.offsetWidth; box.classList.add('show');
  if (fromCache || !useKI || coachBusy) return;
  coachBusy = true; $('coach-new').classList.add('spin'); $('coach-txt').classList.add('fade');
  try {
    const t = await coachFromKI(st);
    $('coach-txt').textContent = t; $('coach-tag').textContent = '· KI';
    try { localStorage.setItem(COACH_KEY, JSON.stringify({ sig, t, ki: true })); } catch { /* egal */ }
  } catch { /* Vorlage bleibt stehen */ }
  coachBusy = false; $('coach-new').classList.remove('spin'); $('coach-txt').classList.remove('fade');
}
$('coach-new').onclick = () => showCoach(true);
let hiddenAt = 0;
document.addEventListener('visibilitychange', () => {
  if (document.hidden) { hiddenAt = Date.now(); return; }
  if (Date.now() - hiddenAt > 60 * 1000 && !$('view-gehirn').hidden) showCoach();
});

/* ---------------- Navigation & Start ---------------- */
function showTab() {
  // Als Home-Bildschirm-App nur der Tresor (eigener, sicherer Speicher). Gehirn läuft in Safari.
  const ALL = ['gehirn', 'tresor', 'chat', 'mehr'];
  const allowed = STANDALONE ? ['tresor', 'chat'] : ALL;
  const tab = (location.hash || '#').slice(1);
  const t = allowed.includes(tab) ? tab : allowed[0];
  document.querySelectorAll('.tabs a').forEach((a) => (a.hidden = !allowed.includes(a.dataset.tab)));
  for (const v of ALL) $('view-' + v).hidden = v !== t;
  document.body.classList.toggle('vault-full', t === 'tresor' && mode === 'sec');
  document.querySelectorAll('.tabs a').forEach((a) => a.classList.toggle('on', a.dataset.tab === t));
  if (t === 'gehirn') renderGehirn();
  if (t === 'tresor') renderTresor();
  if (t === 'mehr') renderMehr();
  if (t === 'chat') renderChat();
}
function renderAll() { showTab(); }
window.addEventListener('hashchange', showTab);

function handleEvent() {
  const p = new URLSearchParams(location.search);
  const e = p.get('e');
  if (!e) return;
  history.replaceState(null, '', location.pathname + location.hash);
  const app = (p.get('app') || 'youtube').toLowerCase();
  if (!S.apps.some((a) => a.id === app)) { S.apps.push({ id: app, name: app[0].toUpperCase() + app.slice(1) }); }
  if (e === 'yt' || e === 'auf') { S.seen.yt = Date.now(); save(); openCooldown(app); }
  else if (e === 'ytzu' || e === 'zu') { S.seen.zu = Date.now(); save(); appClosed(app); }
}

rollover();
showTab();
const hadEvent = location.search.includes('e=');
handleEvent();
if (!S.onboarded && !STANDALONE && !hadEvent) openOnboarding();
showCoach();
// Bei Rückkehr in die App (z. B. nach Mitternacht) neu berechnen
document.addEventListener('visibilitychange', () => { if (!document.hidden) { rollover(); showTab(); } });

/* Speicher: wie viel die App belegt, KI-Modelle löschen */
async function kiFilesSize() {
  let n = 0;
  const walk = async (dir) => { for await (const [, h] of dir.entries()) { if (h.kind === 'file') { try { n += (await h.getFile()).size; } catch { /* egal */ } } else await walk(h); } };
  try { const root = await navigator.storage.getDirectory(); for await (const [name, h] of root.entries()) { if (!/gguf|wllama|cache/i.test(name)) continue; if (h.kind === 'file') n += (await h.getFile()).size; else await walk(h); } } catch { /* kein OPFS */ }
  return n;
}
async function renderStorage() {
  try { const e = await navigator.storage.estimate(); $('st-used').textContent = fmtSize(e.usage) || '0 KB'; } catch { $('st-used').textContent = 'unbekannt'; }
  const k = await kiFilesSize(); $('st-ki').textContent = k ? fmtSize(k) : 'keine';
  $('st-delki').disabled = !k && !chatMeta.pk && !chatMeta.vk && !wl && !wv;
}
$('st-delki').onclick = async () => {
  const b = $('st-delki');
  if (b.dataset.sure !== '1') { b.dataset.sure = '1'; b.textContent = 'Wirklich löschen? Nochmal tippen'; setTimeout(() => { b.dataset.sure = ''; b.textContent = 'KI-Modelle löschen'; }, 4000); return; }
  b.dataset.sure = ''; b.disabled = true; b.textContent = 'Lösche …';
  try { if (wv) await wv.exit(); } catch { /* egal */ }
  wv = null; wvLoading = null; wlLoading = null;
  await pkDelete(); chatMeta.vk = false; saveMeta();
  b.textContent = 'KI-Modelle löschen'; toast('KI-Modelle gelöscht. Mappe und Chats sind noch da.');
  renderKiSettings(); renderStorage();
};
$('btn-errlog').onclick = (e) => {
  let l = []; try { l = JSON.parse(localStorage.getItem(ERR_KEY) || '[]'); } catch { /* egal */ }
  openDetail(e.currentTarget, 'Fehlerprotokoll', l.length
    ? `<p class="foot">Die letzten Fehler der App (Version ${APP_VERSION}). Wenn etwas nicht geht, kannst du das kopieren und mir schicken.</p><div class="group list">${l.slice().reverse().map((x) => `<div class="cell col"><span class="err-t">${new Date(x.t).toLocaleString('de-DE')} · ${esc(x.w)}</span><span>${esc(x.m)}</span></div>`).join('')}</div><button id="err-copy" class="btn tinted" type="button">Kopieren</button> <button id="err-clear" class="btn" type="button">Leeren</button>`
    : '<p class="foot">Keine Fehler aufgezeichnet. Sehr gut!</p>');
  const c = $('err-copy'); if (c) c.onclick = () => navigator.clipboard && navigator.clipboard.writeText(`Version ${APP_VERSION}\n` + l.map((x) => `${new Date(x.t).toISOString()} ${x.w} ${x.m}`).join('\n')).then(() => toast('Kopiert'));
  const d = $('err-clear'); if (d) d.onclick = () => { localStorage.removeItem(ERR_KEY); closeDetail(); toast('Geleert'); };
};
/* Updates: neue Version erkennen und mit einem Tipp laden (GitHub Pages cached sonst bis zu 10 Minuten) */
const APP_VERSION = '50';
let swReg = null;
if ('serviceWorker' in navigator) navigator.serviceWorker.register('sw.js', { updateViaCache: 'none' }).then((r) => { swReg = r; }).catch(() => {});
async function appUpdate() {
  try { sessionStorage.setItem('upd.try', $('upd-bar').dataset.v || ''); } catch { /* egal */ }
  $('upd-bar').hidden = true;
  try { if (swReg) await swReg.update(); } catch { /* egal */ }
  try { for (const k of await caches.keys()) await caches.delete(k); } catch { /* egal */ }
  location.replace(location.pathname + location.hash);
}
async function checkVersion() {
  if (PREVIEW || navigator.onLine === false) return;
  try {
    const r = await fetch('version.txt?t=' + Date.now(), { cache: 'no-store' });
    if (!r.ok) return;
    const v = (await r.text()).trim();
    let tried = ''; try { tried = sessionStorage.getItem('upd.try') || ''; } catch { /* egal */ }
    if (v && /^\d+$/.test(v) && +v > +APP_VERSION && tried !== v) { $('upd-bar').hidden = false; $('upd-bar').dataset.v = v; }
  } catch { /* offline */ }
}
$('upd-bar').onclick = appUpdate;
/* Was ist neu: einmal nach einem Update zeigen */
const WHATS_NEW = [
  [50, '🧹', 'Speicher aufräumen', 'Einstellungen › Speicher zeigt, wie viel die App und die KI-Modelle belegen. Mit „KI-Modelle löschen“ machst du Platz, deine Mappe und Chats bleiben.'],
  [46, '🧠', 'Schlauere Privat-KI', 'Einstellungen › KI › Privat: neue Größen „Groß“ (446 MB, deutlich schlauer) und „Riesig“ (696 MB, am schlauesten, aber langsam und kann abstürzen). Zum Wechseln die alte Privat-KI löschen und die neue laden.'],
  [44, '📷', 'Eigene Kamera', 'Die Kamera-Knöpfe in der Mappe und im Privat-Chat öffnen jetzt die Kamera der App. Oben steht, wohin gespeichert wird. Fotos und Videos landen nur in der Mappe, nicht in deiner Fotos-App.'],
  [43, '📄', 'Privat-Chat: Fotos und Dokumente', 'Erst Foto oder Dokument auswählen, dann deine Frage dazuschreiben und zusammen senden. 📷 nimmt direkt mit der Kamera auf und speichert verschlüsselt in der geheimen Mappe (nicht in der Fotos-App). 🖼️ zeigt nur Sachen aus der geheimen Mappe. 📄 = PDF, Textdatei oder Notiz zeigen (die kleine KI liest nur den Anfang).'],
  [40, '🔒', 'Privat-Chat + ruhige geheime Mappe', 'Die geheime Mappe zeigt nur noch deine Sachen, ohne Hinweise. ✕ = raus, danach braucht es wieder den Code. ⋯ = Code ändern. Chats › „Neuer Privat-Chat“: Chatten nur mit der KI auf deinem iPhone, nie online, verschlüsselt. Fotos und Videos (auch aus der Mappe) kannst du ihr zeigen, mit ⚙️ stellst du sie selbst ein.'],
  [38, '🔒', 'Geheime Mappe im Vollbild', 'Im geheimen Bereich siehst du nur noch diese Mappe, ohne Tabs und andere Mappen. Oben ✕ = raus und sofort gesperrt. Im Bild-Studio kannst du Bilder einzeln (🗑) oder alle löschen.'],
  [37, '🔎', 'Bild-Erklärer', 'Eine kleine KI direkt auf dem iPhone beschreibt Bilder und Videos (in der Mappe „🔎 Erklären“ oder im Chat 📷). Einmal ~280 MB laden, danach komplett privat. Antwortet auf Englisch, nicht sehr schlau.'],
  [36, '🎥', 'Videos und Audio', 'Mappe › Fotos: Videos aufnehmen oder auswählen. Mappe › Audio: Sprachaufnahmen. Alles geht auch im geheimen Bereich (verschlüsselt).'],
  [36, '🔒', 'Sofort gesperrt', 'Verlässt du die App, ist der geheime Bereich sofort zu und der Inhalt verdeckt. Zurück nur mit Code.'],
  [35, '🎭', 'KI-Charakter', 'Einstellungen › KI-Charakter: Name, Emoji, eigene Anweisung, Länge, Sprache, Kreativität. Alles leer, bis du es einstellst.'],
  [35, '📁', 'Mehrere Mappen', 'In der Mappe oben: eigene Mappen anlegen, umbenennen, löschen. Beim Speichern wählst du die Mappe.'],
  [35, '🗑️', 'Löschen ist endgültig', 'Kein Papierkorb, keine versteckten Kopien, die Backup-Knöpfe sind weg. „Code ändern“ findest du jetzt im lila Geheim-Balken.'],
  [35, '💬', 'Chats speichern', 'Im Chat oben 💾: Chat in eine Mappe legen und später weiterchatten. Löschen = sofort für immer weg.'],
  [34, '⏱️', 'Gratis-KI im Takt', 'Der Gratis-Dienst erlaubt nur alle 45 Sekunden eine Antwort und ein Bild (Text: 100 pro Tag). Die App stellt alles in eine Warteschlange und zeigt die Wartezeit, statt Fehler zu zeigen.'],
  [32, '🎨', 'Bild-Studio', 'Im Chat-Tab unter „Bilder“: Stile, Formate, mehrere Varianten, „Ähnlich nochmal“, Ändern und Speichern in die Mappe.'],
  [31, '🎯', 'Tagesmission', 'Jeden Tag eine kleine Aufgabe im Gehirn-Tab. Gibt Abzeichen, ändert keine Prozente.'],
  [31, '🎧', 'Fokus-Zeit', 'Handy weglegen, Timer läuft weiter, auch wenn die App zu ist.'],
  [31, '🧪', 'Werkstatt', '8 Vorlagen, ✨ macht aus deiner Idee einen genauen Auftrag, roter Knopf repariert Fehler, Versionsliste, Rekorde bleiben gespeichert, 📤 teilt dein Spiel.'],
  [31, '🧩', 'Neue Blöcke', 'Bonus-Leben, Wird immer schneller, Rekord speichern.'],
  [31, '💬', 'Chat', 'Nachfrage-Knöpfe nach KI-Antworten, Kopieren, Listen werden richtig angezeigt, „Mach ein …spiel“ geht in die Werkstatt.'],
  [31, '📁', 'Mappe', 'Notizen anheften, Fotos teilen, Doppeltippen zum Zoomen.'],
  [31, '✨', 'Updates', 'Neue Versionen kommen jetzt sofort: einfach auf die blaue Leiste tippen.'],
];
function whatsNew() {
  const seen = +(S.seenVer || 0);
  if (!S.onboarded || seen >= +APP_VERSION || PREVIEW || location.search.includes('e=')) { if (!seen) { S.seenVer = +APP_VERSION; save(); } return; }
  S.seenVer = +APP_VERSION; save();
  setTimeout(() => openDetail(null, 'Neu in der App', `<div class="group list">${WHATS_NEW.filter(([v]) => v > seen).map(([, i, t, d]) => `<div class="cell new-row"><span class="new-ic">${i}</span><div class="new-tx"><b>${esc(t)}</b><small>${esc(d)}</small></div></div>`).join('')}</div>`), 700);
}
$('btn-update').onclick = () => { toast('Lade die neueste Version …'); appUpdate(); };
$('app-ver').textContent = 'Version ' + APP_VERSION;
checkVersion();
whatsNew();
document.addEventListener('visibilitychange', () => { if (!document.hidden) checkVersion(); });
