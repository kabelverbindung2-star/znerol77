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
  $('st-best').textContent = `${bestStreak()} ${bestStreak() === 1 ? 'Tag' : 'Tage'}`;
  $('st-resist-all').textContent = Object.values(S.days).reduce((a, r) => a + (r.resist || 0), 0);
  // Einrichtung
  const okYt = !!S.seen.yt, okZu = !!S.seen.zu;
  $('setup-card').hidden = okYt && okZu;
  $('measure-note').hidden = !(okYt && okZu) && !Object.keys(S.genau).length;
  $('setup-yt').innerHTML = `<i class="dot${okYt ? ' ok' : ''}"></i>Wartezeit vor Apps ${okYt ? 'funktioniert' : 'noch nicht eingerichtet'}`;
  $('setup-zu').innerHTML = `<i class="dot${okZu ? ' ok' : ''}"></i>Echte Minuten messen ${okZu ? 'funktioniert' : 'noch nicht eingerichtet'}`;
}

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
  const bg = $('detail'), card = $('detail-card');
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
const delItem = (id) => tx('readwrite', (st) => st.delete(id));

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

function closeOverlays() { ['viewer', 'editor', 'paint'].forEach((id) => ($(id).hidden = true)); $('viewer-img').src = ''; current = null; }
function lockVault() {
  if (!vaultKey) return;
  if (current && current.sec) closeOverlays();
  vaultKey = null; renderTresor();
}
function touchIdle() { clearTimeout(idleT); if (vaultKey) idleT = setTimeout(lockVault, 3 * 60 * 1000); }
document.addEventListener('visibilitychange', async () => {
  if (!document.hidden) return;
  try { if (!$('editor').hidden) await saveEditor(); if (!$('viewer').hidden) await saveViewerNote(); } catch { /* egal */ }
  lockVault();
});
['click', 'touchstart'].forEach((ev) => document.addEventListener(ev, touchIdle, { passive: true }));

$('btn-mode').onclick = () => { mode = mode === 'open' ? 'sec' : 'open'; renderTresor(); };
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
  for (const k of ['photo', 'note', 'drawing']) $('act-' + k).hidden = k !== kind;
  if (open) await renderList();
}
async function renderList() {
  urls.forEach((u) => URL.revokeObjectURL(u)); urls.length = 0;
  const sec = mode === 'sec';
  let list;
  try { list = (await allItems()).filter((x) => x.kind === kind && !!x.sec === sec).sort((a, b) => b.t - a.t); }
  catch { $('tresor-info').textContent = 'Speicher nicht verfügbar. In Safari: privates Surfen ausschalten.'; return; }
  const q = kind === 'note' ? $('note-search').value.trim().toLowerCase() : '';
  const names = { photo: ['Foto', 'Fotos'], note: ['Notiz', 'Notizen'], drawing: ['Bild', 'Bilder'] }[kind];
  $('tresor-info').textContent = list.length ? `${list.length} ${list.length === 1 ? names[0] : names[1]}${sec ? ' – verschlüsselt' : ''}` : `Noch keine ${names[1]}.`;
  const grid = $('grid'), nl = $('notelist'); grid.innerHTML = ''; nl.innerHTML = '';
  viewOrder = list.map((x) => x.id);
  const E = { photo: ['Noch keine Fotos', 'Tippe auf „Foto aufnehmen“. Die Fotos landen nur hier, nicht in deiner Fotos-App.'],
    note: ['Noch keine Notizen', 'Schreib deine erste Notiz. Mit Listen, Häkchen und Tabellen.'],
    drawing: ['Noch keine Zeichnungen', 'Mal was! Oder öffne ein Foto und tippe auf „Bemalen“.'] }[kind];
  $('empty').hidden = !!list.length;
  if (!list.length) { drawBrain($('empty-m'), sec ? 75 : 95); $('empty-t').textContent = E[0]; $('empty-s').textContent = E[1]; $('tresor-info').textContent = ''; }
  for (const p of list) {
    try {
      if (kind === 'note') {
        const n = JSON.parse(await unpackText(p.main));
        const tmp = document.createElement('div'); tmp.innerHTML = n.html || '';
        if (q && !((n.title || '') + ' ' + tmp.textContent).toLowerCase().includes(q)) continue;
        const div = document.createElement('div'); div.className = 'notecard'; div.dataset.id = p.id;
        div.innerHTML = `<b>${esc(n.title || 'Ohne Titel')}</b><span>${new Date(p.t).toLocaleDateString('de-DE')} · ${esc((tmp.textContent || '').slice(0, 60))}</span>`;
        nl.appendChild(div);
      } else {
        const u = URL.createObjectURL(new Blob([await unpack(p.thumb)], { type: 'image/jpeg' })); urls.push(u);
        const img = document.createElement('img'); img.src = u; img.dataset.id = p.id; grid.appendChild(img);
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
  const item = existing || { id: newId(), t: Date.now(), kind: k, sec };
  item.main = await pack(sec, full); item.thumb = await pack(sec, th);
  await putItem(item);
  return item;
}
async function addFiles(files) {
  let n = 0;
  for (const f of files) {
    try { const img = await loadImage(f); await saveImage('photo', img, img.naturalWidth, img.naturalHeight); n++; }
    catch (e) { toast('Fehler: ' + e.message); }
  }
  if (n) toast(`${n} Foto${n === 1 ? '' : 's'} gespeichert`);
  renderList();
}
$('cam').onchange = (e) => { addFiles([...e.target.files]); e.target.value = ''; };
$('filepick').onchange = (e) => { addFiles([...e.target.files]); e.target.value = ''; };

let viewOrder = [];
async function openViewer(id) {
  const p = await getItem(id); if (!p) return;
  const i = viewOrder.indexOf(id);
  $('viewer-pos').textContent = viewOrder.length > 1 && i >= 0 ? `${i + 1} / ${viewOrder.length}` : '';
  current = p;
  const u = URL.createObjectURL(new Blob([await unpack(p.main)], { type: 'image/jpeg' })); urls.push(u);
  $('viewer-img').src = u;
  $('viewer-note').value = await unpackText(p.note);
  $('viewer-move').textContent = p.sec ? 'Nach offen' : 'Geheim machen';
  $('viewer').hidden = false;
}
let swX = null;
$('viewer-wrap').addEventListener('touchstart', (e) => { swX = e.touches[0].clientX; }, { passive: true });
$('viewer-wrap').addEventListener('touchend', async (e) => {
  if (swX === null) return; const dx = e.changedTouches[0].clientX - swX; swX = null;
  if (Math.abs(dx) < 50 || !current) return;
  const i = viewOrder.indexOf(current.id), j = i + (dx < 0 ? 1 : -1);
  if (i < 0 || j < 0 || j >= viewOrder.length) return;
  await saveViewerNote(); openViewer(viewOrder[j]);
});
$('grid').onclick = (e) => { const id = e.target.dataset && e.target.dataset.id; if (id) openViewer(id); };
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
  current = p || { id: newId(), t: Date.now(), kind: 'note', sec: mode === 'sec', isNew: true };
  $('ed-title').value = n.title || '';
  $('ed-body').innerHTML = n.html || '';
  $('ed-move').textContent = current.sec ? 'Nach offen' : 'Geheim machen';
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
$('notelist').onclick = (e) => { const c = e.target.closest('.notecard'); if (c) openEditor(c.dataset.id); };
$('ed-close').onclick = async () => { await saveEditor(); closeOverlays(); renderList(); };
$('ed-hand').onclick = async () => { await saveEditor(); const n = current; await openPaint(null, null, n.sec); const c = $('pt-canvas'); c.width = 1080; c.height = 720; paintBase(); noteDraw = n; };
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
  if (!/^\d{4,}$/.test(p1)) return ($('setup-msg').textContent = 'Mindestens 4 Ziffern.');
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
  const key = await keyFromPin(pin, getMeta());
  $('pin').value = '';
  if (!key) { failCount++; failUntil = Date.now() + (failCount >= 3 ? 2 ** (failCount - 2) * 1000 : 0); $('lock-msg').textContent = 'Falscher Code.'; return; }
  failCount = 0; $('lock-msg').textContent = '';
  vaultKey = key; touchIdle(); renderTresor();
}
$('btn-unlock').onclick = tryUnlock;
$('pin').onkeydown = (e) => { if (e.key === 'Enter') tryUnlock(); };
$('btn-lock').onclick = () => { lockVault(); };
$('btn-changepin').onclick = async () => {
  const r = await ask({ title: 'Neuer Code', text: 'Mindestens 4 Ziffern.', type: 'password', placeholder: 'Neuer Code', second: 'Wiederholen' });
  if (!r) return;
  if (!/^\d{4,}$/.test(r[0]) || r[0] !== r[1]) return toast('Codes ungültig oder verschieden');
  toast('Wird umgeschlüsselt …', 10000);
  const { meta, key } = await makeMeta(r[0]);
  for (const p of (await allItems()).filter((x) => x.sec)) {
    for (const f of ['main', 'thumb', 'note']) if (p[f]) p[f] = await encWith(key, await unpack(p[f]));
    await putItem(p);
  }
  localStorage.setItem(META_KEY, JSON.stringify(meta)); vaultKey = key;
  toast('Code geändert');
};

/* ---- Backup ---- */
const ser = (p) => (p ? { iv: p.iv ? b64(p.iv) : null, d: b64(p.d) } : null);
const deser = (p) => (p ? (p.iv ? { iv: new Uint8Array(unb64(p.iv)), d: unb64(p.d) } : { d: unb64(p.d) }) : null);
$('btn-export').onclick = async () => {
  const list = await allItems();
  const out = { app: 'gehirn-mappe', v: 1, meta: getMeta(), items: list.map((p) => ({ id: p.id, t: p.t, kind: p.kind, sec: !!p.sec, main: ser(p.main), thumb: ser(p.thumb), note: ser(p.note) })) };
  const blob = new Blob([JSON.stringify(out)], { type: 'application/json' });
  const file = new File([blob], `mappe-backup-${dayStr()}.json`, { type: 'application/json' });
  if (navigator.canShare && navigator.canShare({ files: [file] })) {
    try { await navigator.share({ files: [file] }); return; } catch (e) { if (e.name === 'AbortError') return; }
  }
  const a = document.createElement('a'); a.href = URL.createObjectURL(blob); a.download = file.name; a.click();
};
$('importfile').onchange = async (e) => {
  const f = e.target.files[0]; e.target.value = ''; if (!f) return;
  try {
    const j = JSON.parse(await f.text());
    if (j.app !== 'gehirn-mappe') throw new Error('Keine Mappe-Backup-Datei');
    const hasSec = j.items.some((x) => x.sec);
    let oldKey = null;
    if (hasSec) {
      if (!vaultKey) return toast('Das Backup hat geheime Sachen: erst den geheimen Bereich anlegen/öffnen', 4000);
      const pin = await ask({ title: 'Code des Backups', text: 'Mit welchem Code wurde das Backup gemacht?', type: 'password', placeholder: 'Code' });
      if (!pin) return;
      oldKey = await keyFromPin(pin, j.meta);
      if (!oldKey) return toast('Falscher Code für dieses Backup');
    }
    let n = 0;
    for (const x of j.items) {
      const p = { id: x.id, t: x.t, kind: x.kind, sec: x.sec };
      for (const fld of ['main', 'thumb', 'note']) {
        const v = deser(x[fld]); if (!v) continue;
        p[fld] = x.sec ? await encWith(vaultKey, await unpack(v, oldKey)) : v;
      }
      await putItem(p); n++;
    }
    toast(`${n} Sachen wiederhergestellt`); renderTresor();
  } catch (err) { toast('Fehler: ' + err.message); }
};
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
if (chatMeta.coachKi === undefined) chatMeta.coachKi = true;
saveMeta();
const kiMode = () => chatMeta.ki;
const kiOn = () => chatMeta.ki !== 'off';
const KI_URL = 'https://text.pollinations.ai/openai';
const IMG_URL = 'https://image.pollinations.ai/prompt/';
function kiSystem(short) {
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
async function kiFetch(body, ms = 30000) {
  const ctl = new AbortController(); const tm = setTimeout(() => ctl.abort(), ms);
  try { return await fetch(KI_URL, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body), signal: ctl.signal }); }
  finally { clearTimeout(tm); }
}
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
async function fastKI(messages, onWait, opts = {}) {
  const ms = opts.ms || 30000;
  let body = { model: 'openai-fast', messages, private: true };
  let r = await kiFetch(body, ms);
  if (r.status === 402 || r.status === 429) { // Gratis-Limit: kurz warten, einmal nochmal
    const wait = Math.min(30, parseInt(r.headers.get('Retry-After'), 10) || 10);
    if (onWait) onWait();
    await sleep(wait * 1000); r = await kiFetch(body, ms);
  }
  if (r.status === 400 || r.status === 404) { body = { messages }; r = await kiFetch(body, ms); } // Modellname nicht (mehr) bekannt
  if (!r.ok) throw new Error('KI ' + r.status);
  const raw = await r.text(); let t = raw;
  try { const j = JSON.parse(raw); t = (j.choices && j.choices[0] && j.choices[0].message && j.choices[0].message.content) || j.content || j.text || ''; } catch { /* reiner Text */ }
  if (!opts.raw) t = kiClean(t);
  if (!t || !String(t).trim()) throw new Error('KI leer');
  return t;
}
async function askKI() {
  const t = await fastKI([{ role: 'system', content: kiSystem() }, ...kiHistory()], () => ($('chat-status').textContent = 'KI wartet kurz …'));
  return { t: t.length > 1500 ? shortText(t, 1500) : t, tag: 'Schnelle KI · kann sich irren' };
}

/* Privat-KI (wllama). Wird nur geladen, wenn man es in den Einstellungen will. */
const PK_MODELS = {
  mini: { name: 'Mini', mb: 105, url: 'https://huggingface.co/bartowski/SmolLM2-135M-Instruct-GGUF/resolve/main/SmolLM2-135M-Instruct-Q4_K_M.gguf', note: 'Sehr klein, aber kann fast nur Englisch. Auf Deutsch kommt oft Quatsch.' },
  klein: { name: 'Klein', mb: 183, url: 'https://huggingface.co/unsloth/gemma-3-270m-it-GGUF/resolve/main/gemma-3-270m-it-UD-IQ2_M.gguf', note: 'Versteht Deutsch, ist aber stark zusammengedrückt und macht dadurch mehr Fehler.' },
  normal: { name: 'Normal', mb: 220, url: 'https://huggingface.co/LiquidAI/LFM2-350M-GGUF/resolve/main/LFM2-350M-Q4_0.gguf', note: 'Kann Deutsch am besten von den dreien. Empfohlen.' },
};
if (!PK_MODELS[chatMeta.pkModel]) { chatMeta.pkModel = 'normal'; saveMeta(); }
const pkModel = () => PK_MODELS[chatMeta.pkModel];
// Die KI-Bibliothek (wllama, MIT) liegt in der App selbst: kein fremder Server außer einmal Hugging Face für das Modell.
const WL_DIR = new URL('wllama/', location.href).href;
let wl = null, wlLoading = null;
async function pkLoad(onProg) {
  if (wl) return wl;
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
  const it = await w.createChatCompletion({ messages, max_tokens: 220, temperature: 0.6, stream: true });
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
  btn.disabled = true; btn.textContent = 'Speichere …';
  const prev = mode;
  try {
    const r = await fetch(url); if (!r.ok) throw new Error(r.status);
    const img = await loadImage(await r.blob());
    mode = 'open';
    await saveImage('photo', img, img.naturalWidth, img.naturalHeight);
    btn.textContent = 'In der Mappe gespeichert ✓';
  } catch { btn.disabled = false; btn.textContent = 'Speichern ging nicht. Nochmal?'; }
  finally { mode = prev; }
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
async function chatReply(txt, onPart) {
  const pdfT = pdfAsk(txt);
  if (pdfT) return pdfReply(pdfT);
  const vid = videoAsk(txt);
  if (vid) return videoReply(vid);
  const pic = imageAsk(txt);
  if (pic) return PREVIEW ? { t: 'Bilder malen geht hier in der Vorschau nicht, nur auf dem iPhone-Link.' } : imageReply(pic);
  { const ma = mathAnswer(txt); if (ma) return ma; }
  for (const [re, fn] of RULES_CHAT) {
    if (re === Q_GENERIC) break; // allgemeine Fragen zuerst bei KI/Wikipedia versuchen
    if (kiActive() && !KI_LOCAL.some((k) => re.source.includes(k))) continue;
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
    catch {
      return { t: !chatMeta.pk && !wl
        ? 'Die Privat-KI ist noch nicht geladen. Das geht unter Einstellungen › KI von Chatyashhehi.'
        : 'Die Privat-KI hat gerade nicht geklappt. Vielleicht ist zu wenig Speicher frei. Schließ ein paar Apps und versuch es nochmal.' };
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
    const im = document.createElement('img'); im.className = 'loading'; im.alt = m.t; im.src = m.img;
    im.onload = () => im.classList.remove('loading');
    im.onerror = () => { im.remove(); cap.textContent = 'Das Bild kam gerade nicht an. Der Gratis-Dienst ist vielleicht überlastet, versuch es gleich nochmal.'; sv.remove(); };
    const cap = document.createElement('div'); cap.className = 'cap'; cap.textContent = m.t;
    const sv = document.createElement('button'); sv.type = 'button'; sv.className = 'pic-save'; sv.textContent = 'In Mappe speichern';
    sv.onclick = () => saveChatImage(m.img, sv);
    d.append(im, cap, sv);
  } else d.textContent = m.t;
  if (!m.me && m.t && !m.anim && !m.img && 'speechSynthesis' in window) {
    const sp = document.createElement('button'); sp.type = 'button'; sp.className = 'say-btn'; sp.setAttribute('aria-label', 'Vorlesen'); sp.textContent = '🔊';
    sp.onclick = () => speak(m.t); d.appendChild(sp);
  }
  if (m.note) {
    const row = document.createElement('div'); row.className = 'anim-row';
    const ob = document.createElement('button'); ob.type = 'button'; ob.className = 'pic-save'; ob.textContent = 'Bearbeiten';
    ob.onclick = async () => { if (!(await getItem(m.note))) { toast('Die Notiz gibt es nicht mehr.'); return; } location.hash = '#tresor'; mode = 'open'; kind = 'note'; await openEditor(m.note); };
    const pb = document.createElement('button'); pb.type = 'button'; pb.className = 'pic-save'; pb.textContent = 'Als PDF teilen';
    pb.onclick = async () => { const it = await getItem(m.note); if (!it) { toast('Die Notiz gibt es nicht mehr.'); return; } const n = JSON.parse(await unpackText(it.main)); const box = document.createElement('div'); box.innerHTML = n.html; notePdf(n.title || 'Notiz', box); };
    row.append(ob, pb); d.appendChild(row);
  }
  if (m.tag) { const g = document.createElement('span'); g.className = 'src'; g.textContent = m.tag; d.appendChild(g); }
  if (m.src) { const a = document.createElement('a'); a.href = m.src; a.target = '_blank'; a.rel = 'noopener'; a.className = 'src'; a.textContent = m.srcName || 'Quelle'; d.appendChild(a); }
  return d;
}
function renderChat() {
  const log = $('chat-log'); log.innerHTML = '';
  if (!chatLog.length) chatLog.push({ t: 'Hi, ich bin Chatyashhehi 🤏 Frag mich was, z. B. „Was ist ein Vulkan?“, schreib „Bild von einem Hund mit Sonnenbrille“, „Video von einem Raumschiff“ oder „PDF über Vulkane“.' });
  chatLog.forEach((m) => log.appendChild(bubble(m)));
  if (PREVIEW) { const n = document.createElement('div'); n.className = 'chat-note'; n.textContent = NOTE_PREVIEW; log.appendChild(n); }
  log.scrollTop = log.scrollHeight;
  $('chat-sugg').innerHTML = ['Bild von einer Katze im Weltall', 'Video von einem Raumschiff', 'PDF über Vulkane', 'Erzähl einen Witz', 'Wie geht\'s meinem Gehirn?', 'Würfel', 'Schnick Schnack Schnuck', '12 x 8'].map((x) => `<button type="button">${esc(x)}</button>`).join('');
  chatStatus();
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
    if (voiceCfg().auto) speak(r.say || (r.anim || r.img ? '' : r.t));
  }, Math.max(0, (600 + Math.random() * 500) - (Date.now() - started))));
}
$('chat-form').onsubmit = (e) => { e.preventDefault(); voiceUnlock(); if (chatBusy) return; sendChat($('chat-in').value); $('chat-in').value = ''; };
$('chat-sugg').onclick = (e) => { const b = e.target.closest('button'); if (b) sendChat(b.textContent); };
function chatStatus() {
  $('chat-status').textContent = PREVIEW ? 'Vorschau · KI aus' : { off: 'online · sehr klein', fast: 'schnelle KI · online', private: 'Privat-KI · nur auf dem iPhone' }[kiMode()];
}
/* Einstellungen der KI */
const KI_DESC = {
  off: '<b>Aus.</b> Nur Spaß-Antworten und Wikipedia. Nichts geht an eine KI.',
  fast: '<b>Schnell und schlauer.</b> Gratis über den freien Dienst Pollinations, ohne Konto. Deine Nachrichten gehen dorthin, also nichts Privates schreiben. Kann mal langsam oder weg sein. Bilder malen geht nur hier.',
  private: '<b>Privat.</b> Eine kleine KI läuft direkt auf deinem iPhone. Deine Nachrichten verlassen nie das Gerät, auch Coach, Wikipedia und Bilder bleiben aus. Nur einmal wird das Modell (105 bis 220 MB, je nach Größe, am besten im WLAN) von Hugging Face geladen, danach geht es sogar ohne Internet. Sie ist langsamer und deutlich weniger schlau. Experiment: ob dein iPhone genug Speicher hat, kann ich nicht garantieren.',
};
function renderKiSettings() {
  document.querySelectorAll('#ki-mode button').forEach((b) => b.classList.toggle('on', b.dataset.m === kiMode()));
  $('ki-desc').innerHTML = (PREVIEW ? '<b>Vorschau:</b> hier ist jede KI aus, auf dem iPhone-Link geht sie.<br>' : '') + KI_DESC[kiMode()];
  $('pk-box').hidden = kiMode() !== 'private';
  const has = !!(chatMeta.pk || wl), M = pkModel();
  $('pk-load').hidden = has; $('pk-del').hidden = !has;
  $('pk-pick').hidden = has;
  document.querySelectorAll('#pk-size button').forEach((b) => b.classList.toggle('on', b.dataset.s === chatMeta.pkModel));
  $('pk-note').textContent = `${M.name}: ca. ${M.mb} MB. ${M.note}`;
  if (!$('pk-load').disabled) $('pk-load').textContent = `${M.name} laden (ca. ${M.mb} MB)`;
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
    await pkLoad((f) => { $('pk-bar').style.width = Math.max(2, Math.round(f * 100)) + '%'; $('pk-state').textContent = Math.round(f * 100) + ' %'; });
    toast('Privat-KI ist bereit.');
  } catch (e) {
    toast('Laden hat nicht geklappt' + (/memory|speicher|oom/i.test(String(e && e.message)) ? ': zu wenig Speicher.' : '.'), 4000);
  }
  $('pk-load').disabled = false; $('pk-prog').hidden = true;
  renderKiSettings();
};
$('pk-size').onclick = (e) => { const b = e.target.closest('button'); if (!b) return; chatMeta.pkModel = b.dataset.s; saveMeta(); renderKiSettings(); };
$('pk-del').onclick = async () => { await pkDelete(); toast('Privat-KI gelöscht.'); renderKiSettings(); };
$('set-nosave').onchange = () => {
  chatMeta.noSave = $('set-nosave').checked; saveMeta(); saveChat();
  toast(chatMeta.noSave ? 'Chat wird nicht mehr gespeichert.' : 'Chat wird auf dem iPhone gespeichert.');
};
$('set-coachki').onchange = () => { chatMeta.coachKi = $('set-coachki').checked; saveMeta(); };
renderKiSettings();
$('chat-clear').onclick = () => { chatLog = []; saveChat(); renderChat(); };

/* ---------------- Code-KI: kleine Spiele bauen lassen (Spielwiese) ----------------
   Das Spiel läuft in einem abgeschotteten iframe (sandbox ohne allow-same-origin + CSP ohne Netz):
   kein Zugriff auf Gehirn, Mappe, Chat oder Speicher der App, kein Internet. */
const CODE_KEY = 'codeki.v1';
let codeCur = null; // { id, title, html }
const CODE_SYS = [
  'Du bist ein Spiele-Programmierer. Antworte NUR mit einem einzigen, vollständigen HTML-Dokument in einem ```html Codeblock, ohne Erklärung davor oder danach.',
  'Alles in einer Datei: CSS in <style>, JavaScript in <script>. Keine externen Dateien, keine Bibliotheken, keine Bilder-URLs, kein fetch, kein Internet. Grafik mit Canvas, CSS oder Emojis.',
  'Für ein iPhone im Hochformat: füllt den Bildschirm, große Knöpfe, Steuerung per Antippen oder Wischen (keine Tastatur nötig). Kein Zoomen und Scrollen beim Spielen.',
  'Alle Texte im Spiel auf Deutsch. Mit Punktestand und Neustart-Knopf. Jugendfrei.',
  'Halte den Code kurz und fehlerfrei, höchstens etwa 250 Zeilen.',
].join(' ');
const SANDBOX_HEAD = '<meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no">'
  + '<meta http-equiv="Content-Security-Policy" content="default-src \'none\'; script-src \'unsafe-inline\'; style-src \'unsafe-inline\'; img-src data: blob:; media-src data: blob:; font-src data:">'
  + '<script>(function(){var m={},s={getItem:function(k){return k in m?m[k]:null},setItem:function(k,v){m[k]=String(v)},removeItem:function(k){delete m[k]},clear:function(){m={}},key:function(i){return Object.keys(m)[i]||null},get length(){return Object.keys(m).length}};try{window.localStorage.length}catch(e){try{Object.defineProperty(window,"localStorage",{value:s});Object.defineProperty(window,"sessionStorage",{value:s})}catch(e2){}}})();<\/script>';
function sandboxDoc(html) {
  if (/<head[^>]*>/i.test(html)) return html.replace(/<head[^>]*>/i, (m) => m + SANDBOX_HEAD);
  if (/<html[^>]*>/i.test(html)) return html.replace(/<html[^>]*>/i, (m) => m + '<head>' + SANDBOX_HEAD + '</head>');
  return '<!DOCTYPE html><html><head>' + SANDBOX_HEAD + '</head><body>' + html + '</body></html>';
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
function codeShow() {
  const has = !!codeCur;
  $('code-stage').hidden = !has; $('code-new').hidden = !has;
  $('code-go').textContent = has ? 'Ändern' : 'Erstellen';
  $('code-in').placeholder = has ? 'Was soll anders sein? z. B. Mach es schneller und füge Herzen hinzu' : 'z. B. Ein Spiel, bei dem man fallende Sterne fängt';
  if (has) $('code-frame').srcdoc = sandboxDoc(codeCur.html);
  codeRenderList();
}
function codeSaved() { try { return JSON.parse(localStorage.getItem(CODE_KEY) || '[]'); } catch { return []; } }
function codeRenderList() {
  const list = codeSaved();
  $('code-saved-h').hidden = !list.length;
  $('code-list').innerHTML = list.map((g) => `<div class="cell"><button type="button" class="link" data-open="${g.id}">${esc(g.title)}</button><button type="button" class="del" data-del="${g.id}">Löschen</button></div>`).join('');
}
async function codeGenerate() {
  const want = $('code-in').value.trim();
  if (!want) { $('code-in').focus(); return; }
  if (PREVIEW) { $('code-status').textContent = 'In der Vorschau geht die Code-KI nicht, nur auf dem iPhone-Link. Probier hier das Demo-Spiel: schreib „Demo“.'; if (/demo/i.test(want)) { codeCur = { id: newId(), title: 'Sterne fangen (Demo)', html: DEMO_GAME }; codeShow(); $('code-status').textContent = 'Demo-Spiel: Tippe die Sterne an, nicht die Bomben!'; } return; }
  if (navigator.onLine === false) { $('code-status').textContent = 'Du bist offline. Die Code-KI braucht Internet.'; return; }
  if (codeCur && codeCur.html.length > 12000) { $('code-status').textContent = 'Das Spiel ist zu groß, um es mit der Gratis-KI zu ändern. Tippe auf „Neu anfangen“.'; return; }
  const user = codeCur
    ? `Hier ist mein aktuelles Spiel:\n\`\`\`html\n${codeCur.html}\n\`\`\`\nÄndere es so: ${want}\nGib das komplette, neue HTML-Dokument zurück.`
    : `Programmiere dieses Spiel: ${want}`;
  $('code-go').disabled = true; $('code-status').className = 'code-status busy';
  $('code-status').textContent = codeCur ? 'Die KI baut dein Spiel um … (kann bis zu einer Minute dauern)' : 'Die KI programmiert dein Spiel … (kann bis zu einer Minute dauern)';
  try {
    const raw = await fastKI([{ role: 'system', content: CODE_SYS }, { role: 'user', content: user }], () => ($('code-status').textContent = 'Die Gratis-KI braucht kurz Pause, gleich geht\'s weiter …'), { raw: true, ms: 120000 });
    const html = extractHtml(String(raw));
    if (!html) throw new Error('kein Code');
    codeCur = { id: codeCur ? codeCur.id : newId(), title: codeCur ? codeCur.title : shortText(want, 40), html };
    $('code-in').value = '';
    codeShow();
    $('code-status').className = 'code-status';
    $('code-status').textContent = 'Fertig! Spiel es unten. Wenn etwas nicht klappt, schreib, was anders sein soll.';
  } catch (e) {
    $('code-status').className = 'code-status';
    $('code-status').textContent = String(e && e.message) === 'kein Code'
      ? 'Die KI hat diesmal keinen brauchbaren Code geschickt. Versuch es nochmal, vielleicht etwas einfacher beschrieben.'
      : 'Die Gratis-KI antwortet gerade nicht. Probier es in einer Minute nochmal.';
  }
  $('code-go').disabled = false;
}
$('code-go').onclick = codeGenerate;
$('code-new').onclick = () => { codeCur = null; $('code-status').textContent = ''; $('code-frame').srcdoc = ''; codeShow(); };
$('code-restart').onclick = () => { if (codeCur) $('code-frame').srcdoc = sandboxDoc(codeCur.html); };
$('code-full').onclick = () => { if (!codeCur) return; $('code-frame-full').srcdoc = sandboxDoc(codeCur.html); $('code-overlay').hidden = false; };
$('code-close').onclick = () => { $('code-overlay').hidden = true; $('code-frame-full').srcdoc = ''; };
$('code-save').onclick = () => {
  if (!codeCur) return;
  const list = codeSaved().filter((g) => g.id !== codeCur.id);
  list.unshift({ id: codeCur.id, title: codeCur.title, html: codeCur.html, t: Date.now() });
  try { localStorage.setItem(CODE_KEY, JSON.stringify(list.slice(0, 20))); toast('Spiel gespeichert'); } catch { toast('Speicher ist voll'); }
  codeRenderList();
};
$('code-list').onclick = (e) => {
  const o = e.target.closest('[data-open]'), d = e.target.closest('[data-del]');
  if (o) { const g = codeSaved().find((x) => x.id === o.dataset.open); if (g) { codeCur = { id: g.id, title: g.title, html: g.html }; $('code-status').textContent = `„${g.title}“ geladen.`; codeShow(); } }
  if (d) { localStorage.setItem(CODE_KEY, JSON.stringify(codeSaved().filter((x) => x.id !== d.dataset.del))); codeRenderList(); }
};
$('chat-seg').onclick = (e) => {
  const b = e.target.closest('button'); if (!b) return;
  const code = b.dataset.v === 'code';
  document.querySelectorAll('#chat-seg button').forEach((x) => x.classList.toggle('on', x === b));
  $('code-view').hidden = !code; $('chat-log').hidden = code; $('chat-sugg').hidden = code; $('chat-form').hidden = code; $('chat-clear').hidden = code;
  if (code) codeShow();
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
    const raw = await fastKI([{ role: 'system', content: ANIM_SYS }, { role: 'user', content: `Zeichenvideo: ${what}` }], () => ($('chat-status').textContent = 'KI wartet kurz …'), { raw: true, ms: 120000 });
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
  const t = await fastKI([{ role: 'system', content: sys }, { role: 'user', content: info }]);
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

if ('serviceWorker' in navigator) navigator.serviceWorker.register('sw.js').catch(() => {});
