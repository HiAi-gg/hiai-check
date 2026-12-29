const cacheName = 'hiai-check-REVISION';
const assets = ['/check/app', '/check/manifest.webmanifest', '/check/192.png', '/check/512.png'];
self.addEventListener('install', (e) =>
  e.waitUntil(
    caches
      .open(cacheName)
      .then((cache) => cache.addAll(assets.map((url) => new Request(url, { cache: 'reload' })))),
  ),
);
self.addEventListener('activate', (e) =>
  e.waitUntil(
    caches
      .keys()
      .then((keys) =>
        Promise.all(
          keys.filter((k) => k.startsWith('hiai-check-') && k !== cacheName).map((k) => caches.delete(k)),
        ),
      ),
  ),
);
self.addEventListener('fetch', (e) => {
  const url = new URL(e.request.url);
  if (
    e.request.method === 'GET' &&
    url.origin === self.location.origin &&
    assets.includes(url.pathname) &&
    !url.search
  )
    e.respondWith(caches.open(cacheName).then(async (c) => (await c.match(e.request)) ?? fetch(e.request)));
});
