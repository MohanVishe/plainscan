// Keeps the app working offline. VERSION ends in a hash of the files below, so
// any change makes a new sw.js and installed copies update. test/offline.test.mjs
// prints the right value when it is out of date.
const VERSION = "plainscan-1.0.0-187b74cc90";
const FILES = [
  "./",
  "index.html",
  "app.js",
  "scan.js",
  "style.css",
  "manifest.webmanifest",
  "icon.svg",
  "icon-512.png",
  "vendor/zxing-wasm/dist/es/reader/index.js",
  "vendor/zxing-wasm/dist/es/share.js",
  "vendor/zxing-wasm/dist/reader/zxing_reader.wasm",
];

self.addEventListener("install", (event) => {
  event.waitUntil(caches.open(VERSION).then((cache) => cache.addAll(FILES)).then(() => self.skipWaiting()));
});

self.addEventListener("activate", (event) => {
  event.waitUntil(
    caches.keys()
      .then((keys) => Promise.all(keys.filter((key) => key !== VERSION).map((key) => caches.delete(key))))
      .then(() => self.clients.claim()),
  );
});

self.addEventListener("fetch", (event) => {
  event.respondWith(caches.match(event.request, { ignoreSearch: true }).then((hit) => hit ?? fetch(event.request)));
});
