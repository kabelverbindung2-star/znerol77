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
document.addEventListener('visibilitychange', () => { if (document.hidden) lockVault(); });
['click', 'touchstart'].forEach((ev) => document.addEventListener(ev, touchIdle, { passive: true }));

$('btn-mode').onclick = () => { mode = mode === 'open' ? 'sec' : 'open'; renderTresor(); };
$('kinds').onclick = (e) => { const k = e.target.closest('button'); if (k) { kind = k.dataset.k; renderTresor(); } };

async function renderTresor() {
  const meta = getMeta(), sec = mode === 'sec';
  $('btn-mode').textContent = sec ? '🔐 Geheim' : '🔓 Offen';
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
  const list = (await allItems()).filter((x) => x.kind === kind && !!x.sec === sec).sort((a, b) => b.t - a.t);
  const names = { photo: ['Foto', 'Fotos'], note: ['Notiz', 'Notizen'], drawing: ['Bild', 'Bilder'] }[kind];
  $('tresor-info').textContent = list.length ? `${list.length} ${list.length === 1 ? names[0] : names[1]}${sec ? ' – verschlüsselt' : ''}` : `Noch keine ${names[1]}.`;
  const grid = $('grid'), nl = $('notelist'); grid.innerHTML = ''; nl.innerHTML = '';
  for (const p of list) {
    try {
      if (kind === 'note') {
        const n = JSON.parse(await unpackText(p.main));
        const tmp = document.createElement('div'); tmp.innerHTML = n.html || '';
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
  if (n) toast(`${n} Foto${n === 1 ? '' : 's'} gespeichert ${mode === 'sec' ? '🔐' : '✅'}`);
  renderList();
}
$('cam').onchange = (e) => { addFiles([...e.target.files]); e.target.value = ''; };
$('filepick').onchange = (e) => { addFiles([...e.target.files]); e.target.value = ''; };

async function openViewer(id) {
  const p = await getItem(id); if (!p) return;
  current = p;
  const u = URL.createObjectURL(new Blob([await unpack(p.main)], { type: 'image/jpeg' })); urls.push(u);
  $('viewer-img').src = u;
  $('viewer-note').value = await unpackText(p.note);
  $('viewer-move').textContent = p.sec ? '🔓 Nach offen' : '🔐 Geheim';
  $('viewer').hidden = false;
}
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
    toast(getMeta() ? 'Erst den geheimen Bereich öffnen (oben auf 🔓 tippen)' : 'Erst einen Code anlegen (oben auf 🔓 tippen)', 3500);
    return false;
  }
  for (const f of ['main', 'thumb', 'note']) if (p[f]) p[f] = await pack(toSec, await unpack(p[f]));
  p.sec = toSec; await putItem(p);
  toast(toSec ? 'In den geheimen Bereich verschoben 🔐' : 'In den offenen Bereich verschoben 🔓');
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
  $('ed-move').textContent = current.sec ? '🔓 Nach offen' : '🔐 Geheim';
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
$('notelist').onclick = (e) => { const c = e.target.closest('.notecard'); if (c) openEditor(c.dataset.id); };
$('ed-close').onclick = async () => { await saveEditor(); closeOverlays(); renderList(); };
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
  const c = b.dataset.c;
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
$('pt-close').onclick = () => { closeOverlays(); };
$('pt-save').onclick = async () => {
  const m = mode; mode = pSec ? 'sec' : 'open';
  await saveImage('drawing', cv, cv.width, cv.height, pEdit);
  mode = m; closeOverlays();
  kind = 'drawing'; renderTresor(); toast('Bild gespeichert 🎨');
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
  touchIdle(); renderTresor(); toast('Geheimer Bereich angelegt ✅');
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
  toast('Code geändert ✅');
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
