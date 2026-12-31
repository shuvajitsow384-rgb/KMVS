const CACHE_NAME = "kmvs-shop-shell-v13";
const STATIC_ASSETS = [
  "/shop/",
  "/shop/index.html",
  "/shop/style.css?v=13",
  "/shared/theme.css?v=13",
  "/shared/theme.js",
  "/shared/web-helpers.js",
  "/shared/firestore-rest.js",
  "/shop/manifest.webmanifest",
  "/shop/icon.svg",
  "/shop/icon-192.png",
  "/shop/icon-512.png"
];

self.addEventListener("install", (event) => {
  self.skipWaiting();
  event.waitUntil(
    caches.open(CACHE_NAME).then((cache) =>
      Promise.allSettled(STATIC_ASSETS.map((url) => cache.add(url)))
    )
  );
});

self.addEventListener("activate", (event) => {
  event.waitUntil(
    caches.keys().then((keys) =>
      Promise.all(keys.filter((k) => k !== CACHE_NAME).map((k) => caches.delete(k)))
    ).then(() => self.clients.claim())
  );
});

self.addEventListener("fetch", (event) => {
  const req = event.request;
  if (req.method !== "GET") return;

  const url = new URL(req.url);
  // Never intercept cross-origin APIs (Firestore, Google Auth, Leaflet tiles, etc.)
  if (url.origin !== self.location.origin) return;
  if (!url.pathname.startsWith("/shop/") && !url.pathname.startsWith("/shared/")) return;

  // Cache-first for static app icons
  if (/\.(png|svg|ico)$/i.test(url.pathname)) {
    event.respondWith(
      caches.match(req).then((cached) =>
        cached || fetch(req).then((res) => {
          if (res && res.ok) {
            const copy = res.clone();
            caches.open(CACHE_NAME).then((c) => c.put(req, copy));
          }
          return res;
        })
      )
    );
    return;
  }

  // Network-first for HTML/CSS/JS so updates appear immediately after deploy
  event.respondWith(
    fetch(req)
      .then((res) => {
        if (res && res.ok) {
          const copy = res.clone();
          caches.open(CACHE_NAME).then((c) => c.put(req, copy));
        }
        return res;
      })
      .catch(() => caches.match(req))
  );
});
