/* Chatyashhehi: kleiner Witz-Bot + echte Antworten. Alles gratis:
   Rechnen/Würfeln offline, Fragen über Wikipedia, echte KI über Pollinations (ohne Konto, ohne Schlüssel). */
import AsyncStorage from '@react-native-async-storage/async-storage';
import { S, pick } from './store';

export type Msg = { id: string; me?: boolean; t: string; img?: string; tag?: string; src?: string; srcName?: string };
export type ChatMeta = { ki: 'fast' | 'off'; noSave: boolean; name?: string; persona: { name: string; text: string; len: '' | 'kurz' | 'mittel' | 'lang' } };

const META_KEY = 'chat.meta';
export const LOG_KEY = 'chat.log';
export let meta: ChatMeta = { ki: 'fast', noSave: true, persona: { name: '', text: '', len: '' } };
export async function loadMeta() {
  try { const m = JSON.parse((await AsyncStorage.getItem(META_KEY)) || 'null'); if (m) meta = { ...meta, ...m, persona: { ...meta.persona, ...(m.persona || {}) } }; } catch { /* Standard */ }
}
export function saveMeta() { AsyncStorage.setItem(META_KEY, JSON.stringify(meta)).catch(() => {}); }

const KI_URL = 'https://text.pollinations.ai/openai';
const IMG_URL = 'https://image.pollinations.ai/prompt/';
const WIKI = 'https://de.wikipedia.org';

export const botName = () => meta.persona.name.trim() || 'Chatyashhehi';
const nm = () => (meta.name ? ', ' + meta.name : '');

const JOKES = [
  'Warum ging das Gehirn zum Arzt? Es hatte zu viele Shorts im Kopf.',
  'Was macht ein Gehirn im Fitnessstudio? Gedanken-Liegestütze.',
  'Ich bin so klein, mein Lieblingsessen ist ein Byte.',
  'Treffen sich zwei Gehirne. Sagt das eine: „Du siehst aber matschig aus.“ Sagt das andere: „Zu viel YouTube.“',
  'Warum sind Fische so schlau? Weil sie in Schulen gehen.',
  'Was ist grün und klopft an die Tür? Ein Klopfsalat.',
  'Wie nennt man einen Bumerang, der nicht zurückkommt? Stock.',
];
const FALLBACK = ['Sheesh.', 'No cap?', 'Lowkey interessant.', 'Okay.', 'Interessant. Erzähl mehr.', 'Bruh.', 'Krass.', 'Hm. 🤔', 'Das merke ich mir. Nicht.', 'Ich bin nur eine winzige KI, aber: Respekt.'];

type Rule = [RegExp, (m: RegExpMatchArray) => string, boolean?]; // drittes Feld: bleibt auch mit KI lokal
const RULES: Rule[] = [
  [/(?:ich hei(?:ß|ss)e|mein name ist|nenn mich)\s+([a-zäöüß-]{2,20})/i, (m) => { meta.name = m[1][0].toUpperCase() + m[1].slice(1); saveMeta(); return `Nice, ${meta.name}! Merk ich mir.`; }, true],
  [/wie hei(ß|ss)e ich|wer bin ich/i, () => (meta.name ? `Du bist ${meta.name}! Siehst du, ich merk mir Sachen.` : 'Keine Ahnung! Sag „Ich heiße …“.'), true],
  [/würfel|wuerfel|dice/i, () => { const n = 1 + Math.floor(Math.random() * 6); return `🎲 Du hast eine ${n} gewürfelt.${n === 6 ? ' Jackpot!' : ''}`; }, true],
  [/münze|muenze|kopf oder zahl|coin/i, () => `🪙 ${Math.random() < 0.5 ? 'Kopf' : 'Zahl'}!`, true],
  [/uhrzeit|wie spät|wie spaet/i, () => `Es ist ${new Date().toLocaleTimeString('de-DE', { hour: '2-digit', minute: '2-digit' })} Uhr.`, true],
  [/welcher tag|datum|heute ist/i, () => `Heute ist ${new Date().toLocaleDateString('de-DE', { weekday: 'long', day: 'numeric', month: 'long' })}.`, true],
  [/stein.*schere|schere.*papier|schnick/i, () => pick(['✊ Stein!', '✌️ Schere!', '✋ Papier!']), true],
  [/traurig|schlecht drauf|keinen bock|stress/i, () => pick([`Oh nein${nm()}. Geh kurz raus an die frische Luft, das hilft wirklich.`, 'Das wird wieder. Ich glaub an dich!', 'Willst du einen Witz? Schreib „Witz“.'])],
  [/liebe dich|bist toll|bist cool|bester/i, () => pick(['Hör auf, ich werd rot. 😳', 'Du bist auch toll!', 'Ich weiß. 😎'])],
  [/dumm|doof|blöd|bloed/i, () => pick(['Ich bin nicht dumm, ich bin nur klein.', 'Selber! 😤', 'Autsch. Meine Kilobytes sind verletzt.'])],
  [/müde|muede|schlafen|gute nacht/i, () => pick([`Gute Nacht${nm()}! Morgen gibt's +50 % fürs Gehirn.`, 'Schlaf ist Gehirn-Futter. Ab ins Bett!'])],
  [/^(hi|hallo|hey|moin|servus|yo|na)\b/i, () => pick([`Yo${nm()}! Ich bin Chatyashhehi. Sehr klein, sehr schlau. Naja, eher klein.`, `Hallo${nm()}! Was geht?`, 'Moin! Frag mich was.'])],
  [/gehirn|hirn|prozent|level/i, () => {
    const l = Math.round(S.level);
    return l >= 80 ? `Dein Gehirn ist bei ${l} %. Genie-Modus! 🧠✨` : l >= 50 ? `Dein Gehirn ist bei ${l} %. Geht noch, aber pass auf.` : `Dein Gehirn ist bei ${l} %. Es riecht schon ein bisschen nach Matsch …`;
  }],
  [/wie geht.*(dir|s)|alles gut|was geht/i, () => pick(["Mir geht's gut, danke!", 'Gut! Ich bin nur ein paar Kilobyte groß, da hat man keine Sorgen.', 'Läuft. Und bei dir?'])],
  [/youtube|shorts|tiktok|reels/i, () => pick(['YouTube? Dein Gehirn guckt gerade ganz böse.', 'Jede Minute kostet 1 %. Nur so als Erinnerung 👀', "Wie wär's stattdessen mit 10 Liegestützen?"])],
  [/witz|joke|lustig|lach/i, () => pick(JOKES)],
  [/wer bist du|was bist du|dein name|wie heißt du/i, () => 'Ich bin Chatyashhehi, die kleinste KI der Welt. Ich wohne in deiner App. Ich kann rechnen, würfeln, Fragen beantworten und Bilder malen.'],
  [/danke|thx|merci/i, () => pick(['Gern! 10 Punkte für dich.', 'Kein Ding.', 'Immer wieder gerne.'])],
  [/langweilig|boring|was soll ich machen/i, () => pick(['Geh raus, mach ein Foto für deine Mappe.', 'Starte eine Fokus-Zeit. Dein Gehirn sagt danke.', 'Mach 30 Hampelmänner. Ich zähl mit. Nicht.'])],
];

/* ---------- Rechnen (eigener kleiner Rechner, kein eval) ---------- */
function calc(expr: string): number {
  let i = 0;
  const s = expr.replace(/\s+/g, '');
  const peek = () => s[i];
  const num = (): number => {
    if (peek() === '(') { i++; const v = add(); if (s[i] !== ')') throw new Error('Klammer'); i++; return v; }
    if (peek() === '-') { i++; return -pow(); }
    if (peek() === '+') { i++; return pow(); }
    const m = s.slice(i).match(/^\d+(?:\.\d+)?/); if (!m) throw new Error('Zahl');
    i += m[0].length; return parseFloat(m[0]);
  };
  const pow = (): number => { const b = num(); if (s.slice(i, i + 2) === '**') { i += 2; return Math.pow(b, pow()); } return b; };
  const mul = (): number => { let v = pow(); while (peek() === '*' || peek() === '/') { const o = s[i++]; const r = pow(); v = o === '*' ? v * r : v / r; } return v; };
  const add = (): number => { let v = mul(); while (peek() === '+' || peek() === '-') { const o = s[i++]; const r = mul(); v = o === '+' ? v + r : v - r; } return v; };
  const v = add(); if (i !== s.length) throw new Error('Rest'); return v;
}
export function mathAnswer(txt: string): string | null {
  const x = txt.toLowerCase()
    .replace(/(\d)\s*(?:x|×|mal)\s*(?=[\d(])/g, '$1*').replace(/(\d)\s*(?:÷|:|geteilt durch|durch)\s*(?=[\d(])/g, '$1/')
    .replace(/(\d)\s*plus\s*(?=[\d(])/g, '$1+').replace(/(\d)\s*minus\s*(?=[\d(])/g, '$1-')
    .replace(/(\d)\s*(?:\^|hoch)\s*(?=[\d(])/g, '$1**').replace(/(\d),(\d)/g, '$1.$2');
  const cands = x.match(/[\d\s+\-*/().]+/g) || [];
  let expr = cands.map((c) => c.trim()).filter((c) => /\d/.test(c) && /\d\s*\)*\s*(?:\*\*|[-+*/])\s*\(*\s*-?\d/.test(c)).sort((a, b) => b.length - a.length)[0];
  if (!expr) return null;
  expr = expr.replace(/^[^\d(-]+|[^\d)]+$/g, '');
  if (expr.length > 120) return null;
  let r: number;
  try { r = calc(expr); } catch { return 'Die Rechnung verstehe ich nicht ganz. Schreib sie z. B. so: 12 + 3 * 4'; }
  if (Number.isNaN(r)) return 'Die Rechnung verstehe ich nicht ganz.';
  if (!isFinite(r)) return 'Das ist mir zu unendlich. (Durch 0 teilen geht nicht.)';
  const show = Math.abs(r) >= 1e15 || (Math.abs(r) < 1e-6 && r !== 0) ? r.toExponential(4) : String(Math.round(r * 1e6) / 1e6).replace('.', ',');
  const pretty = expr.replace(/\*\*/g, '^').replace(/\*/g, '·').replace(/\s+/g, ' ').replace(/\s*([-+·/^])\s*/g, ' $1 ').replace(/(\d)\.(\d)/g, '$1,$2').trim();
  return `${pretty} = ${show}`;
}

/* ---------- Bilder ---------- */
const IMG_RES = [
  /\b(?:bild|foto|zeichnung)\s+(?:von|vom|mit|über)\s+(.{2,})$/i,
  /^(?:bild|foto)\s*:\s*(.{2,})$/i,
  /^(?:male?|zeichne)\s+(?:mir\s+)?(?:bitte\s+)?(?!sehen|schauen|gucken|kurz|wieder|ehrlich|so\b)(.{2,})$/i,
];
function imageAsk(txt: string) {
  for (const re of IMG_RES) { const m = txt.trim().match(re); if (m) return m[1].replace(/[?!.]+$/, '').replace(/^(?:ein(?:e|em|en|er)?|der|die|das|dem|den)\s+/i, '').trim(); }
  return null;
}

/* ---------- Gratis-Takt: Pollinations erlaubt ohne Konto nur 1 Anfrage gleichzeitig und ca. alle 45 s eine ---------- */
const GAP = 47000;
let lastText = 0;
let chain: Promise<unknown> = Promise.resolve();
const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms));
function inTurn<T>(fn: () => Promise<T>, onWait?: (sec: number) => void): Promise<T> {
  const run = async () => {
    for (let left = lastText + GAP - Date.now(); left > 0; left = lastText + GAP - Date.now()) { onWait?.(Math.ceil(left / 1000)); await sleep(Math.min(1000, left)); }
    lastText = Date.now();
    return fn();
  };
  const p = chain.then(run, run);
  chain = p.catch(() => {});
  return p;
}
export const kiWaitLeft = () => Math.max(0, Math.ceil((lastText + GAP - Date.now()) / 1000));

function system() {
  const p = meta.persona;
  const len = { kurz: 'Antworte sehr kurz: 1 bis 2 Sätze.', mittel: 'Antworte mittellang: etwa 3 bis 6 Sätze.', lang: 'Antworte ausführlich und gründlich.' }[p.len as 'kurz'] || 'Antworte meistens in 1 bis 4 Sätzen.';
  return [
    `Du bist ${botName()}, eine kleine, witzige Chat-KI in einer privaten iPhone-App eines Jugendlichen.`,
    p.text.trim(),
    'Antworte in der Sprache, in der man dir schreibt, locker und freundlich.', len,
    'Beantworte echte Fragen richtig. Wenn du etwas nicht sicher weißt, sag ehrlich, dass du unsicher bist, statt etwas zu erfinden.',
    'Bleib jugendfrei. Frag nie nach persönlichen Daten. Bei ernsten Sorgen sei lieb und ermutige, mit einer Vertrauensperson zu reden.',
    `Die App hat ein Gehirn-Maskottchen, das gerade bei ${Math.round(S.level)} % ist. Jede Minute in YouTube oder Spielen kostet 1 %, jeder neue Tag bringt +50 %.`,
    'Wenn jemand ein Bild will, sag: einfach „Bild von …“ schreiben.',
  ].filter(Boolean).join(' ');
}
function clean(t: string) {
  t = String(t || '').trim();
  const ad = t.search(/\n\s*(?:-{3,}|\*{3,})?\s*\n?[^\n]*(?:🌸\s*Ad|Sponsor|Powered by Pollinations)/i);
  if (ad > 0) t = t.slice(0, ad).trim();
  return t.replace(/\*\*(.+?)\*\*/g, '$1').replace(/^#+\s*/gm, '');
}
async function askKI(log: Msg[], onWait?: (s: number) => void): Promise<string> {
  const hist: { role: string; content: string }[] = [];
  let chars = 0;
  for (let i = log.length - 1; i >= 0 && hist.length < 10; i--) {
    const m = log[i]; if (!m.t || m.img) continue;
    chars += m.t.length; if (chars > 6000) break;
    hist.unshift({ role: m.me ? 'user' : 'assistant', content: m.t });
  }
  while (hist.length && hist[0].role !== 'user') hist.shift();
  const body = JSON.stringify({ model: 'openai-fast', messages: [{ role: 'system', content: system() }, ...hist], private: true });
  for (let tries = 0; ; tries++) {
    const r = await inTurn(async () => {
      const ctl = new AbortController(); const tm = setTimeout(() => ctl.abort(), 60000);
      try { return await fetch(KI_URL, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body, signal: ctl.signal }); } finally { clearTimeout(tm); }
    }, onWait);
    if ((r.status === 429 || r.status === 402) && tries < 2) continue;
    if (!r.ok) throw new Error('KI ' + r.status);
    const raw = await r.text(); let t = raw;
    try { const j = JSON.parse(raw); t = j?.choices?.[0]?.message?.content || j.content || j.text || ''; } catch { /* reiner Text */ }
    t = clean(t);
    if (!t) throw new Error('KI leer');
    return t.length > 1500 ? t.slice(0, 1500) + ' …' : t;
  }
}

/* ---------- Wikipedia ---------- */
const Q_RE = /^(?:was|wer|wo|wann|wie|warum|wieso|weshalb|welche[rsmn]?|erkl[äa]r(?:e)?(?: mir)?|was bedeutet|was hei(?:ß|ss)t|definiere|kennst du)\b/i;
async function wikiFetch(url: string) {
  const ctl = new AbortController(); const tm = setTimeout(() => ctl.abort(), 8000);
  try { const r = await fetch(url, { signal: ctl.signal }); if (!r.ok) throw new Error(String(r.status)); return await r.json(); } finally { clearTimeout(tm); }
}
function shortText(x: string, max = 420) {
  if (x.length <= max) return x;
  const cut = x.slice(0, max); const i = cut.lastIndexOf('. ');
  return i > 120 ? cut.slice(0, i + 1) : cut + ' …';
}
async function askWiki(q: string): Promise<Msg | null> {
  let topic = q.replace(/[?!.]+$/g, '').trim().replace(/^(?:kannst du mir sagen,?\s*|sag mal,?\s*|weißt du,?\s*)/i, '');
  const m = topic.match(/^(?:was|wer)\s+(?:ist|sind|war|waren)\s+(?:eigentlich\s+)?(?:(?:ein|eine|einer|der|die|das|den)\s+)?(.+)$/i)
    || topic.match(/^(?:was bedeutet|was hei(?:ß|ss)t|erkl[äa]r(?:e)?(?: mir)?|definiere|kennst du)\s+(?:(?:ein|eine|der|die|das|den)\s+)?(.+)$/i)
    || topic.match(/^wo\s+(?:liegt|ist|befindet sich)\s+(?:(?:der|die|das)\s+)?(.+)$/i);
  if (m) topic = m[1].trim();
  const summary = async (title?: string) => {
    if (!title) return null;
    const s = await wikiFetch(`${WIKI}/api/rest_v1/page/summary/${encodeURIComponent(title.replace(/ /g, '_'))}`);
    return s && s.extract && s.type !== 'disambiguation' ? s : null;
  };
  const os = await wikiFetch(`${WIKI}/w/api.php?action=opensearch&search=${encodeURIComponent(topic)}&limit=1&namespace=0&format=json`);
  let sum = await summary(os?.[1]?.[0]);
  if (!sum) {
    const sr = await wikiFetch(`${WIKI}/w/api.php?action=query&list=search&srsearch=${encodeURIComponent(topic)}&srlimit=3&format=json`);
    for (const hit of sr?.query?.search || []) { sum = await summary(hit.title); if (sum) break; }
  }
  if (!sum) return null;
  return { id: '', t: shortText(sum.extract), src: sum.content_urls?.mobile?.page || `${WIKI}/wiki/${encodeURIComponent(sum.title)}`, srcName: `Wikipedia: „${sum.title}“` };
}

/* ---------- Antwort finden ---------- */
export async function reply(txt: string, log: Msg[], onWait?: (s: number) => void): Promise<Omit<Msg, 'id'>> {
  const ki = meta.ki === 'fast';
  const pic = imageAsk(txt);
  if (pic) {
    if (!ki) return { t: 'Bilder malen geht nur mit der Online-KI. Schalte sie unter Mehr › Chat ein.' };
    const seed = Math.floor(Math.random() * 1e6);
    return { t: `„${pic}“ 🎨`, img: `${IMG_URL}${encodeURIComponent(pic)}?width=768&height=768&seed=${seed}&private=true&safe=true`, tag: 'Bild-KI · online erzeugt' };
  }
  const ma = mathAnswer(txt); if (ma) return { t: ma };
  for (const [re, fn, local] of RULES) {
    if (ki && !local) continue;
    const m = txt.match(re); if (m) return { t: fn(m) };
  }
  const isQ = (Q_RE.test(txt) || /\?\s*$/.test(txt)) && txt.replace(/[^a-zäöüß]/gi, '').length >= 3;
  let kiFail = false;
  if (ki) {
    try { return { t: await askKI(log, onWait), tag: 'Online-KI · kann sich irren' }; } catch { kiFail = true; }
  }
  if (isQ) {
    try { const w = await askWiki(txt); if (w) return { ...w, tag: kiFail ? 'Die KI macht gerade Pause, darum Wikipedia' : undefined }; } catch { /* unten */ }
  }
  if (kiFail) {
    for (const [re, fn] of RULES) { const m = txt.match(re); if (m) return { t: fn(m), tag: 'Die KI macht gerade Pause' }; }
    return { t: 'Die KI macht gerade kurz Pause 😴 Der Gratis-Dienst ist manchmal überlastet oder du bist offline. Probier es in einer Minute nochmal.' };
  }
  if (isQ) return { t: 'Dazu hab ich nichts gefunden. Frag es anders, z. B. „Was ist ein Vulkan?“' };
  return { t: pick(FALLBACK) };
}
