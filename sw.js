// Only manage this installation's own static shell on the shared Pages origin.
const SCOPE = new URL(self.registration.scope);
const PREFIX = 'chatgptbackup-shell-v4:' + encodeURIComponent(SCOPE.href) + ':';
const CACHE = PREFIX + 'CHATGPTBACKUP_BUILD_ID';
const FILES = ['./', './index.html', './styles.css', './app.js', './zip.js',
  './parser.worker.js', './icon.svg', './manifest.webmanifest']
  .map(path => new URL(path, SCOPE).href);
const STATIC = new Set(FILES);

self.addEventListener('install', event => {
  event.waitUntil(caches.open(CACHE).then(cache => cache.addAll(FILES)));
  // Do not skip waiting: keep active archive imports and open readers alone.
});
self.addEventListener('activate', event => {
  event.waitUntil(caches.keys().then(keys => Promise.all(keys
    .filter(key => key.startsWith(PREFIX) && key !== CACHE)
    .map(key => caches.delete(key)))));
});
self.addEventListener('fetch', event => {
  const request = event.request;
  if (request.method !== 'GET' || !STATIC.has(request.url)) return;
  event.respondWith((async () => {
    const cache = await caches.open(CACHE);
    try {
      const response = await fetch(request);
      if (response.ok && response.type === 'basic' && !response.redirected) {
        try { await cache.put(request, response.clone()); } catch { /* Quota may be full. */ }
      }
      return response;
    } catch (error) {
      const stored = await cache.match(request);
      if (stored) return stored;
      throw error;
    }
  })());
});
