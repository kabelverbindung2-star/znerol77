// Offline-Cache: zuerst Netz (für Updates), sonst Cache.
const C = 'gehirn-v23';
const FILES = ['./', 'index.html', 'style.css', 'app.js', 'manifest.webmanifest', 'icons/icon-180.png', 'icons/icon-192.png', 'anleitung.html'];
self.addEventListener('install', (e) => { e.waitUntil(caches.open(C).then((c) => c.addAll(FILES))); self.skipWaiting(); });
self.addEventListener('activate', (e) => { e.waitUntil(caches.keys().then((k) => Promise.all(k.filter((x) => x !== C).map((x) => caches.delete(x))))); self.clients.claim(); });
self.addEventListener('fetch', (e) => {
  if (e.request.method !== 'GET' || new URL(e.request.url).origin !== location.origin) return;
  // Immer beim Server nachfragen (an GitHubs 10-Minuten-Cache vorbei), ohne Netz aus dem Cache
  const req = e.request.headers.has('range') ? e.request : new Request(e.request.url, { cache: 'no-cache', credentials: 'same-origin' });
  e.respondWith(fetch(req).then((r) => { if (!r.ok || r.status === 206) return r; const cp = r.clone(); caches.open(C).then((c) => c.put(e.request, cp)); return r; })
    .catch(() => caches.match(e.request, { ignoreSearch: true })));
});
