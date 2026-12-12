'use strict';
/* Gehirn – persönliche Web-App. Alle Daten bleiben lokal auf dem Gerät. */

const SHORTCUT_NAME = 'Gehirn Freigabe';
const KEY = 'gehirn.v1';
const $ = (id) => document.getElementById(id);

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
const round1 = (v) => (Math.round(v * 10) / 10).toLocaleString('de-DE');
function fmtPct(v) { return (Math.round(v * 10) / 10).toLocaleString('de-DE') + ' %'; }
let toastT;
function toast(msg, ms = 2800) {
  const t = $('toast'); t.textContent = msg; t.hidden = false;
  clearTimeout(toastT); toastT = setTimeout(() => (t.hidden = true), ms);
}
function esc(s) { return String(s).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c])); }

/* ---------------- Zustand ---------------- */
function defaultState() {
  return {
    level: 100, lastDay: dayStr(), days: {}, passStart: null,
    settings: { goal: 60, threshold: 25, cooldown: 15, hard: false, mode: 'pauschal' },
    cards: [], learned: [],
  };
}
let S;
try { S = Object.assign(defaultState(), JSON.parse(localStorage.getItem(KEY) || 'null') || {}); }
catch { S = defaultState(); }
S.settings = Object.assign(defaultState().settings, S.settings);
function save() { localStorage.setItem(KEY, JSON.stringify(S)); }
function today() {
  const k = dayStr();
  if (!S.days[k]) S.days[k] = { yt: 0, opens: 0, resist: 0, deducted: 0, bonus: 0, manual: null, end: S.level };
  return S.days[k];
}

/* Neuer Tag: +10 % pro vergangenem Tag */
function rollover() {
  const t = dayStr();
  if (S.lastDay !== t) {
    const n = daysBetween(S.lastDay, t);
    if (n > 0) {
      const before = S.level;
      S.level = clamp(S.level + 10 * n, 0, 100);
      if (S.level > before) setTimeout(() => toast(`Guten Morgen! Neuer Tag: +${round1(S.level - before)} % 🌅`), 600);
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
/* 10 Min = −1 % */
function deductMinutes(min) {
  const d = today();
  const pen = min / 10;
  d.yt += min; d.deducted += pen;
  changeLevel(-pen);
  return pen;
}
function addBonus(amount) {
  const d = today();
  const room = Math.max(0, 15 - d.bonus);
  const b = Math.min(room, amount);
  d.bonus += b; changeLevel(b);
  return b;
}

/* ---------------- Gehirn zeichnen ---------------- */
function brainColor(l) {
  // rosa (glücklich) -> grau-blau (traurig)
  const a = [255, 143, 184], b = [120, 120, 150];
  const t = l / 100;
  const c = a.map((v, i) => Math.round(b[i] + (v - b[i]) * t));
  return `rgb(${c.join(',')})`;
}
function drawBrain(svg, l) {
  const col = brainColor(l);
  const dark = '#1b1530';
  const smile = (l - 50) / 50; // -1 .. 1
  const my = 112, mx1 = 80, mx2 = 120;
  const eyeR = l < 20 ? 5 : 7;
  const tear = l < 35 ? `<path d="M70 92 q-5 10 0 14 q5 -4 0 -14z" fill="#7cc4ff"><animate attributeName="opacity" values="1;0.3;1" dur="2s" repeatCount="indefinite"/></path>` : '';
  const cheeks = l > 70 ? `<circle cx="62" cy="104" r="8" fill="#ff5c93" opacity=".45"/><circle cx="138" cy="104" r="8" fill="#ff5c93" opacity=".45"/>` : '';
  const brows = l < 50 ? `<path d="M64 78 l18 -7 M136 78 l-18 -7" stroke="${dark}" stroke-width="4" stroke-linecap="round"/>` : '';
  const sparkle = l > 85 ? `<text x="168" y="40" font-size="20">✨</text>` : '';
  const zz = l < 15 ? `<text x="160" y="40" font-size="18" fill="#b4a9d8">z z</text>` : '';
  const bob = l > 50 ? '0 -4;0 0;0 -4' : '0 2;0 0;0 2';
  const dur = l > 50 ? '1.6s' : '3.5s';
  svg.innerHTML = `
  <g><animateTransform attributeName="transform" type="translate" values="${bob}" dur="${dur}" repeatCount="indefinite"/>
    <g fill="${col}">
      <circle cx="62" cy="70" r="38"/><circle cx="100" cy="52" r="42"/><circle cx="140" cy="70" r="38"/>
      <circle cx="56" cy="104" r="34"/><circle cx="100" cy="108" r="40"/><circle cx="146" cy="104" r="34"/>
    </g>
    <g fill="none" stroke="${dark}" stroke-opacity=".25" stroke-width="3" stroke-linecap="round">
      <path d="M100 22 q-8 20 0 40 q8 20 0 40"/><path d="M42 50 q12 0 18 10"/><path d="M158 50 q-12 0 -18 10"/>
      <path d="M40 112 q12 -4 22 6"/><path d="M160 112 q-12 -4 -22 6"/>
    </g>
    ${brows}
    <circle cx="78" cy="90" r="${eyeR}" fill="${dark}"/><circle cx="122" cy="90" r="${eyeR}" fill="${dark}"/>
    <circle cx="80" cy="87" r="2" fill="#fff"/><circle cx="124" cy="87" r="2" fill="#fff"/>
    <path d="M${mx1} ${my} Q100 ${my + smile * 26} ${mx2} ${my}" stroke="${dark}" stroke-width="5" fill="none" stroke-linecap="round"/>
    ${cheeks}${tear}
  </g>${sparkle}${zz}`;
}
function moodText(l) {
  if (l >= 90) return 'Topfit und neugierig! 🤩';
  if (l >= 70) return 'Gut gelaunt 🙂';
  if (l >= 50) return 'Geht so … ein bisschen müde 😐';
  if (l >= 30) return 'Traurig. Zu viel geschaut 😟';
  if (l >= 15) return 'Sehr traurig und erschöpft 😢';
  return 'Völlig leer. Bitte Pause! 😵';
}
function levelColor(l) { return l >= 60 ? 'var(--good)' : l >= 30 ? 'var(--warn)' : 'var(--bad)'; }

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
  drawBrain($('brain'), l);
  $('level').textContent = fmtPct(l);
  $('level').style.color = levelColor(l);
  $('mood').textContent = moodText(l);
  $('levelbar').style.width = l + '%';
  $('levelbar').style.background = levelColor(l);
  $('st-yt').textContent = Math.round(d.yt);
  $('st-opens').textContent = d.opens;
  $('st-resist').textContent = d.resist;
  const g = S.settings.goal;
  $('goal-txt').textContent = `${Math.round(d.yt)} / ${g} Min`;
  const gp = g ? clamp(d.yt / g * 100, 0, 100) : 100;
  $('goalbar').style.width = gp + '%';
  $('goalbar').style.background = d.yt > g ? 'var(--bad)' : 'var(--good)';
  const s = streak();
  $('streak').textContent = s ? `🔥 ${s} ${s === 1 ? 'Tag' : 'Tage'} im Ziel` : '🔥 0 Tage';
  // Diagramm
  const cols = []; const dt = new Date(); dt.setDate(dt.getDate() - 13);
  const maxYt = Math.max(30, ...Object.values(S.days).map((x) => x.yt));
  for (let i = 0; i < 14; i++) {
    const k = dayStr(dt); const rec = S.days[k];
    const yt = rec ? rec.yt : 0;
    const lv = rec ? rec.end : null;
    cols.push(`<div class="col"><div class="yt" style="height:${(yt / maxYt) * 85}%"></div>${lv !== null ? `<div class="lv" style="bottom:${12 + lv * 0.85 * 0.88}%"></div>` : ''}<div class="d">${dt.getDate()}.</div></div>`);
    dt.setDate(dt.getDate() + 1);
  }
  $('chart').innerHTML = cols.join('');
  const L = S.learned.slice(-8).reverse();
  $('learned-card').hidden = !L.length;
  $('learned-list').innerHTML = L.map((x) => `<li><span class="muted small">${esc(x.d.slice(8, 10) + '.' + x.d.slice(5, 7) + '.')}</span> ${esc(x.t)}</li>`).join('');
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

async function learnFlow() {
  const t = await ask({ title: 'Was hast du gelernt? 🧠', text: 'Schreib einen Satz. Dein Gehirn freut sich (+3 %).', placeholder: 'Heute habe ich gelernt, dass …' });
  if (t === null) return;
  if (t.trim().length < 5) { toast('Schreib ruhig ein bisschen mehr 🙂'); return; }
  S.learned.push({ d: dayStr(), t: t.trim().slice(0, 300) });
  const b = addBonus(3);
  toast(b > 0 ? `Super! +${round1(b)} % 🎉` : 'Gespeichert! (Heute schon +15 % Bonus erreicht)');
  renderGehirn();
}
async function manualFlow() {
  const d = today();
  const v = await ask({
    title: 'Bildschirmzeit heute',
    text: 'Schau in Einstellungen › Bildschirmzeit und trag die Gesamtzeit von heute in Minuten ein (z. B. 2 Std 30 Min = 150). Was schon abgezogen wurde, wird nicht doppelt gezählt.',
    type: 'number', placeholder: 'Minuten', value: d.manual ?? '',
  });
  if (v === null || v === '') return;
  const min = Number(v);
  if (!isFinite(min) || min < 0 || min > 1440) { toast('Bitte eine Zahl zwischen 0 und 1440'); return; }
  d.manual = min;
  const extra = min / 10 - d.deducted;
  if (extra > 0) { d.deducted += extra; changeLevel(-extra); toast(`Gehirn −${round1(extra)} %`); }
  else { save(); toast('Passt, nichts mehr abgezogen.'); }
  renderGehirn();
}

/* ---------------- Wartezeit (Cooldown) ---------------- */
const FACTS = [
  ['Wie viele Nervenzellen hat ein Gehirn ungefähr?', 'Etwa 86 Milliarden.'],
  ['Wie viel Prozent der Energie deines Körpers verbraucht das Gehirn?', 'Rund 20 %, obwohl es nur ca. 2 % des Körpergewichts ausmacht.'],
  ['Was hilft dem Gedächtnis beim Lernen am meisten?', 'Schlaf! Im Schlaf wird Gelerntes gefestigt.'],
  ['Hauptstadt von Australien?', 'Canberra (nicht Sydney).'],
  ['Wie viele Knochen hat ein erwachsener Mensch?', '206.'],
  ['Was ist schneller: Licht oder Schall?', 'Licht – etwa 900.000-mal schneller.'],
  ['Woraus besteht Wasser?', 'Aus Wasserstoff und Sauerstoff (H₂O).'],
  ['Wie heißt der größte Planet unseres Sonnensystems?', 'Jupiter.'],
  ['Was passiert im Gehirn bei kurzen Videos wie Shorts?', 'Jedes neue Video kann einen kleinen Dopamin-Kick auslösen. Darum fällt Aufhören so schwer.'],
  ['Wie lange dauert es ungefähr, bis eine neue Gewohnheit sitzt?', 'Im Schnitt etwa 2 Monate, je nach Person sehr unterschiedlich.'],
];
let cdTimer = null;
function cooldownSeconds() {
  return Math.round(S.settings.cooldown + (100 - S.level) * 0.45);
}
function showCard() {
  const pool = S.cards.length ? S.cards.map((c) => [c.q, c.a]) : FACTS;
  const [q, a] = pool[Math.floor(Math.random() * pool.length)];
  $('cd-card').innerHTML = `<div class="q">${esc(q)}</div><button class="btn">Antwort zeigen</button><div class="a" hidden>${esc(a)}</div>`;
  const btn = $('cd-card').querySelector('button');
  btn.onclick = () => { btn.hidden = true; $('cd-card').querySelector('.a').hidden = false; };
}
function startCount(sec, onDone) {
  clearInterval(cdTimer);
  let left = sec; $('cd-count').textContent = left;
  cdTimer = setInterval(() => {
    left--; $('cd-count').textContent = Math.max(0, left);
    if (left <= 0) { clearInterval(cdTimer); onDone(); }
  }, 1000);
}
function openCooldown() {
  const d = today(); d.opens++; save();
  const l = S.level, blocked = S.settings.hard || l < S.settings.threshold;
  drawBrain($('cd-brain'), l);
  $('cooldown').hidden = false;
  $('cd-go').disabled = true; $('cd-go').hidden = blocked;
  $('cd-emerg').hidden = true; $('cd-direct').hidden = true;
  showCard();
  $('cd-no').textContent = blocked ? 'Okay, dann nicht 💪' : 'Lieber nicht 💪';
  if (blocked) {
    $('cd-title').textContent = S.settings.hard ? 'YouTube ist gesperrt 🚫' : 'Dein Gehirn braucht Pause 🚫';
    $('cd-sub').textContent = S.settings.hard
      ? 'Du hast die Komplett-Sperre eingeschaltet.'
      : `Gehirn bei ${fmtPct(l)} – unter deiner Grenze von ${S.settings.threshold} %. Morgen gibt's +10 %, oder lern was mit Claude.`;
    $('cd-count').textContent = '🛑';
    clearInterval(cdTimer);
    if (!S.settings.hard) $('cd-emerg').hidden = false;
    return;
  }
  const sec = cooldownSeconds();
  $('cd-title').textContent = 'Kurz durchatmen …';
  $('cd-sub').textContent = `Gehirn bei ${fmtPct(l)}. Willst du wirklich YouTube öffnen?` + (S.settings.mode === 'pauschal' ? ' (kostet 1 %)' : '');
  startCount(sec, () => { $('cd-go').disabled = false; $('cd-direct').hidden = false; });
}
function closeCooldown() { clearInterval(cdTimer); $('cooldown').hidden = true; renderGehirn(); }
function goYouTube() {
  S.passStart = Date.now();
  if (S.settings.mode === 'pauschal') deductMinutes(10);
  save();
  closeCooldown();
  location.href = 'shortcuts://run-shortcut?name=' + encodeURIComponent(SHORTCUT_NAME);
}
$('cd-go').onclick = goYouTube;
$('cd-direct').onclick = () => { S.passStart = Date.now(); if (S.settings.mode === 'pauschal') deductMinutes(10); save(); };
$('cd-no').onclick = () => {
  const d = today(); d.resist++;
  const b = addBonus(1);
  closeCooldown();
  toast(b > 0 ? 'Stark! +1 % 💪' : 'Stark! 💪');
};
$('cd-emerg').onclick = () => {
  $('cd-emerg').hidden = true;
  $('cd-title').textContent = 'Notfall-Freigabe';
  $('cd-sub').textContent = 'Wenn du nach 2 Minuten immer noch willst, darfst du.';
  startCount(120, () => { $('cd-go').hidden = false; $('cd-go').disabled = false; $('cd-direct').hidden = false; });
};

/* YouTube wurde geschlossen (genaue Zeitmessung) */
function ytClosed() {
  if (!S.passStart) return;
  const min = clamp(Math.round((Date.now() - S.passStart) / 60000), 0, 300);
  const wasPauschal = S.settings.mode === 'pauschal';
  S.passStart = null;
  if (wasPauschal) { S.settings.mode = 'genau'; }
  const extra = wasPauschal ? Math.max(0, min - 10) : min;
  const pen = extra > 0 ? deductMinutes(extra) : 0;
  if (wasPauschal && min < 10) { today().yt -= (10 - min); today().deducted -= (10 - min) / 10; changeLevel((10 - min) / 10); }
  save();
  renderGehirn();
  toast(`${min} Min YouTube → Gehirn ${pen > 0 ? '−' + round1(pen) : '±0'} %`, 4000);
}

/* ---------------- Einstellungen ---------------- */
function renderMehr() {
  $('set-goal').value = S.settings.goal;
  $('set-threshold').value = S.settings.threshold;
  $('set-cooldown').value = S.settings.cooldown;
  $('set-hard').checked = S.settings.hard;
  $('set-mode').value = S.settings.mode;
  $('card-list').innerHTML = S.cards.map((c, i) => `<li>${esc(c.q)} → <span class="muted">${esc(c.a)}</span> <button data-i="${i}">✕</button></li>`).join('') || '<li class="muted">Noch keine eigenen Karten – es werden Wissens-Fakten gezeigt.</li>';
}
function bindNum(id, key, lo, hi) {
  $(id).onchange = () => { const v = Number($(id).value); if (isFinite(v)) { S.settings[key] = clamp(Math.round(v), lo, hi); save(); } renderMehr(); };
}
bindNum('set-goal', 'goal', 0, 600); bindNum('set-threshold', 'threshold', 0, 100); bindNum('set-cooldown', 'cooldown', 3, 300);
$('set-hard').onchange = () => { S.settings.hard = $('set-hard').checked; save(); };
$('set-mode').onchange = () => { S.settings.mode = $('set-mode').value; save(); };
$('btn-addcard').onclick = () => {
  const q = $('card-q').value.trim(), a = $('card-a').value.trim();
  if (!q || !a) return toast('Frage und Antwort ausfüllen');
  S.cards.push({ q, a }); save(); $('card-q').value = $('card-a').value = ''; renderMehr();
};
$('card-list').onclick = (e) => { const i = e.target.dataset.i; if (i !== undefined) { S.cards.splice(+i, 1); save(); renderMehr(); } };
$('btn-test-yt').onclick = () => openCooldown();
$('btn-reset').onclick = async () => {
  const v = await ask({ title: 'Wirklich zurücksetzen?', text: 'Gehirn, Verlauf und Gelerntes werden gelöscht. Fotos bleiben. Tippe JA.', placeholder: 'JA' });
  if (v && v.trim().toUpperCase() === 'JA') { const keep = S.cards; S = defaultState(); S.cards = keep; save(); renderAll(); toast('Zurückgesetzt'); }
};
$('btn-learn').onclick = learnFlow;
$('btn-manual').onclick = manualFlow;

/* ---------------- Tresor (verschlüsselte Fotos) ---------------- */
const META_KEY = 'tresor.meta';
const ITER = 310000;
let vaultKey = null, idleT = null, viewerId = null, failCount = 0, failUntil = 0;
const urls = [];
const te = new TextEncoder(), td = new TextDecoder();
const b64 = (buf) => { let s = ''; const a = new Uint8Array(buf); for (let i = 0; i < a.length; i += 0x8000) s += String.fromCharCode.apply(null, a.subarray(i, i + 0x8000)); return btoa(s); };
const unb64 = (s) => Uint8Array.from(atob(s), (c) => c.charCodeAt(0));

function db() {
  return new Promise((res, rej) => {
    const r = indexedDB.open('tresor', 1);
    r.onupgradeneeded = () => r.result.createObjectStore('fotos', { keyPath: 'id' });
    r.onsuccess = () => res(r.result); r.onerror = () => rej(r.error);
  });
}
async function tx(mode, fn) {
  const d = await db();
  return new Promise((res, rej) => {
    const t = d.transaction('fotos', mode); const st = t.objectStore('fotos');
    const out = fn(st);
    t.oncomplete = () => res(out && out.result !== undefined ? out.result : out);
    t.onerror = () => rej(t.error);
  });
}
const allPhotos = () => tx('readonly', (st) => st.getAll());
const putPhoto = (p) => tx('readwrite', (st) => st.put(p));
const delPhoto = (id) => tx('readwrite', (st) => st.delete(id));

async function deriveKey(pin, salt, iter = ITER) {
  const base = await crypto.subtle.importKey('raw', te.encode(pin), 'PBKDF2', false, ['deriveKey']);
  return crypto.subtle.deriveKey({ name: 'PBKDF2', salt, iterations: iter, hash: 'SHA-256' }, base, { name: 'AES-GCM', length: 256 }, false, ['encrypt', 'decrypt']);
}
async function enc(key, data) {
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const ct = await crypto.subtle.encrypt({ name: 'AES-GCM', iv }, key, data);
  return { iv, ct };
}
const dec = (key, iv, ct) => crypto.subtle.decrypt({ name: 'AES-GCM', iv }, key, ct);
const getMeta = () => { try { return JSON.parse(localStorage.getItem(META_KEY) || 'null'); } catch { return null; } };

async function makeMeta(pin) {
  const salt = crypto.getRandomValues(new Uint8Array(16));
  const key = await deriveKey(pin, salt);
  const c = await enc(key, te.encode('tresor-ok'));
  return { meta: { v: 1, salt: b64(salt), iter: ITER, iv: b64(c.iv), check: b64(c.ct) }, key };
}
async function keyFromPin(pin, meta) {
  const key = await deriveKey(pin, unb64(meta.salt), meta.iter);
  try { const r = await dec(key, unb64(meta.iv), unb64(meta.check)); return td.decode(r) === 'tresor-ok' ? key : null; }
  catch { return null; }
}

function lockVault() {
  vaultKey = null; urls.forEach((u) => URL.revokeObjectURL(u)); urls.length = 0;
  $('grid').innerHTML = ''; $('viewer').hidden = true; $('viewer-img').src = '';
  renderTresor();
}
function touchIdle() { clearTimeout(idleT); if (vaultKey) idleT = setTimeout(lockVault, 3 * 60 * 1000); }
document.addEventListener('visibilitychange', () => { if (document.hidden && vaultKey) lockVault(); });
['click', 'touchstart'].forEach((ev) => document.addEventListener(ev, touchIdle, { passive: true }));

async function renderTresor() {
  const meta = getMeta();
  $('tresor-setup').hidden = !!meta;
  $('tresor-lock').hidden = !meta || !!vaultKey;
  $('tresor-open').hidden = !vaultKey;
  $('btn-lock').hidden = !vaultKey;
  $('tresor-safari').hidden = STANDALONE;
  if (vaultKey) await renderGrid();
}
async function renderGrid() {
  urls.forEach((u) => URL.revokeObjectURL(u)); urls.length = 0;
  const list = (await allPhotos()).sort((a, b) => b.t - a.t);
  $('tresor-info').textContent = list.length ? `${list.length} Foto${list.length === 1 ? '' : 's'} – verschlüsselt, nur in dieser App` : 'Noch keine Fotos. Mach dein erstes!';
  const grid = $('grid'); grid.innerHTML = '';
  for (const p of list) {
    try {
      const raw = await dec(vaultKey, p.tiv, p.thumb);
      const u = URL.createObjectURL(new Blob([raw], { type: 'image/jpeg' })); urls.push(u);
      const img = document.createElement('img'); img.src = u; img.dataset.id = p.id; grid.appendChild(img);
    } catch { /* beschädigt */ }
  }
}
function loadImage(file) {
  return new Promise((res, rej) => {
    const u = URL.createObjectURL(file); const img = new Image();
    img.onload = () => { URL.revokeObjectURL(u); res(img); };
    img.onerror = () => { URL.revokeObjectURL(u); rej(new Error('Bild konnte nicht gelesen werden')); };
    img.src = u;
  });
}
function scaled(img, max, q) {
  let w = img.naturalWidth, h = img.naturalHeight;
  const s = Math.min(1, max / Math.max(w, h)); w = Math.round(w * s); h = Math.round(h * s);
  const c = document.createElement('canvas'); c.width = w; c.height = h;
  c.getContext('2d').drawImage(img, 0, 0, w, h);
  return new Promise((res) => c.toBlob((b) => res(b), 'image/jpeg', q));
}
function squareThumb(img, size) {
  const c = document.createElement('canvas'); c.width = c.height = size;
  const w = img.naturalWidth, h = img.naturalHeight, m = Math.min(w, h);
  c.getContext('2d').drawImage(img, (w - m) / 2, (h - m) / 2, m, m, 0, 0, size, size);
  return new Promise((res) => c.toBlob((b) => res(b), 'image/jpeg', 0.8));
}
async function addFiles(files) {
  if (!vaultKey) return;
  let n = 0;
  for (const f of files) {
    try {
      const img = await loadImage(f);
      const full = await (await scaled(img, 2400, 0.88)).arrayBuffer();
      const th = await (await squareThumb(img, 300)).arrayBuffer();
      const a = await enc(vaultKey, full), b = await enc(vaultKey, th);
      await putPhoto({ id: Date.now().toString(36) + Math.random().toString(36).slice(2, 7), t: Date.now(), iv: a.iv, data: a.ct, tiv: b.iv, thumb: b.ct });
      n++;
    } catch (e) { toast('Fehler: ' + e.message); }
  }
  if (n) toast(`${n} Foto${n === 1 ? '' : 's'} sicher gespeichert 🔐`);
  renderGrid();
}
$('cam').onchange = (e) => { addFiles([...e.target.files]); e.target.value = ''; };
$('filepick').onchange = (e) => { addFiles([...e.target.files]); e.target.value = ''; };

$('btn-setpin').onclick = async () => {
  const p1 = $('pin1').value, p2 = $('pin2').value;
  if (!/^\d{4,}$/.test(p1)) return ($('setup-msg').textContent = 'Mindestens 4 Ziffern.');
  if (p1 !== p2) return ($('setup-msg').textContent = 'Die Codes stimmen nicht überein.');
  $('setup-msg').textContent = '';
  const { meta, key } = await makeMeta(p1);
  localStorage.setItem(META_KEY, JSON.stringify(meta));
  vaultKey = key; $('pin1').value = $('pin2').value = '';
  if (navigator.storage && navigator.storage.persist) navigator.storage.persist().catch(() => {});
  touchIdle(); renderTresor(); toast('Tresor angelegt ✅');
};
async function tryUnlock() {
  const now = Date.now();
  if (now < failUntil) { $('lock-msg').textContent = `Bitte ${Math.ceil((failUntil - now) / 1000)} s warten.`; return; }
  const pin = $('pin').value; if (!pin) return;
  $('lock-msg').textContent = '…';
  const key = await keyFromPin(pin, getMeta());
  $('pin').value = '';
  if (!key) {
    failCount++; failUntil = Date.now() + (failCount >= 3 ? 2 ** (failCount - 2) * 1000 : 0);
    $('lock-msg').textContent = 'Falscher Code.'; return;
  }
  failCount = 0; $('lock-msg').textContent = '';
  vaultKey = key; touchIdle(); renderTresor();
}
$('btn-unlock').onclick = tryUnlock;
$('pin').onkeydown = (e) => { if (e.key === 'Enter') tryUnlock(); };
$('btn-lock').onclick = lockVault;

$('grid').onclick = async (e) => {
  const id = e.target.dataset && e.target.dataset.id; if (!id) return;
  const p = (await allPhotos()).find((x) => x.id === id); if (!p) return;
  const raw = await dec(vaultKey, p.iv, p.data);
  const u = URL.createObjectURL(new Blob([raw], { type: 'image/jpeg' })); urls.push(u);
  viewerId = id; $('viewer-img').src = u; $('viewer').hidden = false;
};
$('viewer-close').onclick = () => { $('viewer').hidden = true; $('viewer-img').src = ''; };
$('viewer-del').onclick = async () => {
  const v = await ask({ title: 'Foto löschen?', text: 'Es ist danach endgültig weg. Tippe JA.', placeholder: 'JA' });
  if (v && v.trim().toUpperCase() === 'JA') { await delPhoto(viewerId); $('viewer').hidden = true; renderGrid(); toast('Gelöscht'); }
};
$('btn-changepin').onclick = async () => {
  const r = await ask({ title: 'Neuer Code', text: 'Mindestens 4 Ziffern.', type: 'password', placeholder: 'Neuer Code', second: 'Wiederholen' });
  if (!r) return;
  if (!/^\d{4,}$/.test(r[0]) || r[0] !== r[1]) return toast('Codes ungültig oder verschieden');
  toast('Wird umgeschlüsselt …', 10000);
  const { meta, key } = await makeMeta(r[0]);
  const list = await allPhotos();
  const re = [];
  for (const p of list) {
    const a = await enc(key, await dec(vaultKey, p.iv, p.data));
    const b = await enc(key, await dec(vaultKey, p.tiv, p.thumb));
    re.push({ ...p, iv: a.iv, data: a.ct, tiv: b.iv, thumb: b.ct });
  }
  for (const p of re) await putPhoto(p);
  localStorage.setItem(META_KEY, JSON.stringify(meta)); vaultKey = key;
  toast('Code geändert ✅');
};
$('btn-export').onclick = async () => {
  const list = await allPhotos();
  const out = { app: 'gehirn-tresor', v: 1, meta: getMeta(), photos: list.map((p) => ({ id: p.id, t: p.t, iv: b64(p.iv), data: b64(p.data), tiv: b64(p.tiv), thumb: b64(p.thumb) })) };
  const blob = new Blob([JSON.stringify(out)], { type: 'application/json' });
  const file = new File([blob], `tresor-backup-${dayStr()}.json`, { type: 'application/json' });
  if (navigator.canShare && navigator.canShare({ files: [file] })) {
    try { await navigator.share({ files: [file] }); return; } catch (e) { if (e.name === 'AbortError') return; }
  }
  const a = document.createElement('a'); a.href = URL.createObjectURL(blob); a.download = file.name; a.click();
};
$('importfile').onchange = async (e) => {
  const f = e.target.files[0]; e.target.value = ''; if (!f) return;
  try {
    const j = JSON.parse(await f.text());
    if (j.app !== 'gehirn-tresor') throw new Error('Keine Tresor-Datei');
    const pin = await ask({ title: 'Code des Backups', text: 'Mit welchem Code wurde das Backup gemacht?', type: 'password', placeholder: 'Code' });
    if (!pin) return;
    const oldKey = await keyFromPin(pin, j.meta);
    if (!oldKey) return toast('Falscher Code für dieses Backup');
    let n = 0;
    for (const p of j.photos) {
      const a = await enc(vaultKey, await dec(oldKey, unb64(p.iv), unb64(p.data)));
      const b = await enc(vaultKey, await dec(oldKey, unb64(p.tiv), unb64(p.thumb)));
      await putPhoto({ id: p.id, t: p.t, iv: a.iv, data: a.ct, tiv: b.iv, thumb: b.ct }); n++;
    }
    toast(`${n} Fotos wiederhergestellt`); renderGrid();
  } catch (err) { toast('Fehler: ' + err.message); }
};

/* ---------------- Navigation & Start ---------------- */
const STANDALONE = window.navigator.standalone === true || matchMedia('(display-mode: standalone)').matches;
function showTab() {
  // Als Home-Bildschirm-App nur der Tresor (eigener, sicherer Speicher). Gehirn läuft in Safari.
  const tab = STANDALONE ? 'tresor' : (location.hash || '#gehirn').slice(1);
  document.querySelector('.tabs').hidden = STANDALONE;
  const t = ['gehirn', 'tresor', 'mehr'].includes(tab) ? tab : 'gehirn';
  for (const v of ['gehirn', 'tresor', 'mehr']) $('view-' + v).hidden = v !== t;
  document.querySelectorAll('.tabs a').forEach((a) => a.classList.toggle('on', a.dataset.tab === t));
  if (t === 'gehirn') renderGehirn();
  if (t === 'tresor') renderTresor();
  if (t === 'mehr') renderMehr();
}
function renderAll() { showTab(); }
window.addEventListener('hashchange', showTab);

function handleEvent() {
  const p = new URLSearchParams(location.search);
  const e = p.get('e');
  if (!e) return;
  history.replaceState(null, '', location.pathname + location.hash);
  if (e === 'yt') openCooldown();
  else if (e === 'ytzu') ytClosed();
  else if (e === 'claude') setTimeout(learnFlow, 300);
}

rollover();
showTab();
handleEvent();
// Bei Rückkehr in die App (z. B. nach Mitternacht) neu berechnen
document.addEventListener('visibilitychange', () => { if (!document.hidden) { rollover(); showTab(); } });

if ('serviceWorker' in navigator) navigator.serviceWorker.register('sw.js').catch(() => {});
