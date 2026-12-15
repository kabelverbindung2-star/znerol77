/* Mappe: Fotos und Notizen. Offen oder geheim (mit Code, verschlüsselt mit AES-256-GCM).
   Alles bleibt in der App auf dem iPhone, nichts geht in iCloud oder ins Internet. */
import { Directory, File, Paths } from 'expo-file-system';
import { AESEncryptionKey, AESSealedData, aesDecryptAsync, aesEncryptAsync, getRandomBytes } from 'expo-crypto';
import { pbkdf2Async } from '@noble/hashes/pbkdf2.js';
import { sha256 } from '@noble/hashes/sha2.js';

export type Item = { id: string; kind: 'photo' | 'note'; t: number; title?: string; text?: string; w?: number; h?: number };

const ITER = 30000; // Code → Schlüssel. Mehr wäre auf dem iPhone XS spürbar langsam.
const openDir = new Directory(Paths.document, 'mappe');
const secDir = new Directory(Paths.document, 'tresor');
const openIndex = new File(openDir, 'index.json');
const secIndex = new File(secDir, 'index.enc');
const secMeta = new File(secDir, 'meta.json');

function ensure(d: Directory) { if (!d.exists) d.create({ intermediates: true }); }
async function wr(f: File, data: string | Uint8Array) { if (!f.exists) f.create({ intermediates: true }); await f.write(data); }
const newId = () => Date.now().toString(36) + Math.random().toString(36).slice(2, 8);

/* ---------- Abo, damit die Ansicht neu zeichnet ---------- */
let ver = 0; const subs = new Set<() => void>();
export const mappeSub = (cb: () => void) => { subs.add(cb); return () => { subs.delete(cb); }; };
export const mappeVer = () => ver;
const bump = () => { ver++; subs.forEach((f) => f()); };

/* ---------- Offener Bereich ---------- */
let openItems: Item[] | null = null;
export async function listOpen(): Promise<Item[]> {
  if (openItems) return openItems;
  try { openItems = openIndex.exists ? JSON.parse(await openIndex.text()) : []; } catch { openItems = []; }
  return openItems!;
}
async function saveOpen() { ensure(openDir); await wr(openIndex, JSON.stringify(openItems || [])); bump(); }
export const photoUri = (id: string) => new File(openDir, id + '.jpg').uri;

/* ---------- Geheimer Bereich ---------- */
let key: AESEncryptionKey | null = null;
let secItems: Item[] = [];
export const isUnlocked = () => !!key;
export const hasCode = () => secMeta.exists;

const b64 = {
  enc: (u: Uint8Array) => { let s = ''; for (let i = 0; i < u.length; i++) s += String.fromCharCode(u[i]); return btoa(s); },
  dec: (s: string) => { const b = atob(s); const u = new Uint8Array(b.length); for (let i = 0; i < b.length; i++) u[i] = b.charCodeAt(i); return u; },
};
async function pinKey(pin: string, salt: Uint8Array, iter: number) {
  const raw = await pbkdf2Async(sha256, pin, salt, { c: iter, dkLen: 32, asyncTick: 20 });
  return AESEncryptionKey.import(raw);
}
async function enc(data: string | Uint8Array, k: AESEncryptionKey) { return (await aesEncryptAsync(data, k)).combined() as Promise<Uint8Array>; }
async function decBytes(data: Uint8Array, k: AESEncryptionKey) { return aesDecryptAsync(AESSealedData.fromCombined(data), k) as Promise<Uint8Array>; }
async function decB64(data: Uint8Array, k: AESEncryptionKey) { return aesDecryptAsync(AESSealedData.fromCombined(data), k, { output: 'base64' }) as Promise<string>; }

/* Zufälliger Daten-Schlüssel, eingepackt mit dem Code. So kann man den Code ändern, ohne alles neu zu verschlüsseln. */
export async function setupCode(pin: string) {
  ensure(secDir);
  const salt = getRandomBytes(16);
  const data = await AESEncryptionKey.generate();
  const wrapped = await enc(await data.bytes(), await pinKey(pin, salt, ITER));
  await wr(secMeta, JSON.stringify({ v: 1, salt: b64.enc(salt), iter: ITER, wrapped: b64.enc(wrapped) }));
  key = data; secItems = [];
  await saveSec();
}
export async function unlock(pin: string): Promise<boolean> {
  try {
    const m = JSON.parse(await secMeta.text());
    const raw = await decBytes(b64.dec(m.wrapped), await pinKey(pin, b64.dec(m.salt), m.iter));
    key = await AESEncryptionKey.import(raw);
    secItems = secIndex.exists ? JSON.parse(new TextDecoder().decode(await decBytes(await secIndex.bytes(), key))) : [];
    bump();
    return true;
  } catch { key = null; return false; }
}
export async function changeCode(oldPin: string, newPin: string): Promise<boolean> {
  try {
    const m = JSON.parse(await secMeta.text());
    const raw = await decBytes(b64.dec(m.wrapped), await pinKey(oldPin, b64.dec(m.salt), m.iter));
    const salt = getRandomBytes(16);
    const wrapped = await enc(raw, await pinKey(newPin, salt, ITER));
    const tmp = new File(secDir, 'meta.neu');
    await wr(tmp, JSON.stringify({ v: 1, salt: b64.enc(salt), iter: ITER, wrapped: b64.enc(wrapped) }));
    tmp.moveSync(secMeta, { overwrite: true }); // absturzsicher: erst fertig schreiben, dann ersetzen
    return true;
  } catch { return false; }
}
export function lock() { if (key) { key = null; secItems = []; bump(); } }
export function listSecret() { return secItems; }
async function saveSec() { if (!key) return; ensure(secDir); await wr(secIndex, await enc(JSON.stringify(secItems), key)); bump(); }
/* Geheimes Foto als data:-Adresse (nur im Arbeitsspeicher entschlüsselt) */
const cache = new Map<string, string>();
export async function secretPhoto(id: string): Promise<string> {
  if (!key) throw new Error('gesperrt');
  if (cache.has(id)) return cache.get(id)!;
  const u = 'data:image/jpeg;base64,' + (await decB64(await new File(secDir, id + '.enc').bytes(), key));
  cache.set(id, u); if (cache.size > 30) cache.delete(cache.keys().next().value!);
  return u;
}
export function clearPhotoCache() { cache.clear(); }

/* ---------- Gemeinsam ---------- */
export async function addPhoto(srcUri: string, secret: boolean, w?: number, h?: number) {
  const id = newId();
  const it: Item = { id, kind: 'photo', t: Date.now(), w, h };
  const src = new File(srcUri);
  if (secret) {
    if (!key) throw new Error('gesperrt');
    ensure(secDir);
    await wr(new File(secDir, id + '.enc'), await enc(await src.bytes(), key));
    secItems.unshift(it); await saveSec();
  } else {
    ensure(openDir);
    src.copySync(new File(openDir, id + '.jpg'));
    (await listOpen()).unshift(it); await saveOpen();
  }
}
export async function addImageFromUrl(url: string) {
  ensure(openDir);
  const tmp = new File(Paths.cache, 'dl-' + newId() + '.jpg');
  const f = await File.downloadFileAsync(url, tmp);
  await addPhoto(f.uri, false);
  try { f.delete(); } catch { /* egal */ }
}
export async function saveNote(secret: boolean, id: string | null, title: string, text: string) {
  const list = secret ? secItems : await listOpen();
  const old = id ? list.find((x) => x.id === id) : null;
  if (old) { old.title = title; old.text = text; old.t = Date.now(); list.splice(list.indexOf(old), 1); list.unshift(old); }
  else list.unshift({ id: newId(), kind: 'note', t: Date.now(), title, text });
  if (secret) await saveSec(); else await saveOpen();
}
/* Löschen ist endgültig (so gewünscht). */
export async function remove(secret: boolean, id: string) {
  const list = secret ? secItems : await listOpen();
  const i = list.findIndex((x) => x.id === id); if (i < 0) return;
  const [it] = list.splice(i, 1);
  if (it.kind === 'photo') { try { new File(secret ? secDir : openDir, id + (secret ? '.enc' : '.jpg')).delete(); } catch { /* egal */ } cache.delete(id); }
  if (secret) await saveSec(); else await saveOpen();
}
/* Zwischen offen und geheim verschieben */
export async function move(fromSecret: boolean, id: string) {
  if (!key) throw new Error('gesperrt');
  const from = fromSecret ? secItems : await listOpen();
  const to = fromSecret ? await listOpen() : secItems;
  const i = from.findIndex((x) => x.id === id); if (i < 0) return;
  const it = from[i];
  if (it.kind === 'photo') {
    ensure(openDir); ensure(secDir);
    const plain = new File(openDir, id + '.jpg'), sealed = new File(secDir, id + '.enc');
    if (fromSecret) { await wr(plain, await decBytes(await sealed.bytes(), key)); sealed.delete(); }
    else { await wr(sealed, await enc(await plain.bytes(), key)); plain.delete(); }
  }
  from.splice(i, 1); to.unshift(it);
  await saveSec(); await saveOpen();
}
/* Alles Geheime löschen (z. B. Code vergessen) */
export function wipeSecret() { try { secDir.delete(); } catch { /* egal */ } key = null; secItems = []; cache.clear(); bump(); }
