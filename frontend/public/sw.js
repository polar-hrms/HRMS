/* POLAR HRMS service worker.
 * Security rule: cache static shell assets only.
 * Never cache API responses, personal data, documents or authenticated pages.
 */
const SHELL_CACHE = 'polar-shell-v2'
const SHELL_ASSETS = [
  '/',
  '/index.html',
  '/manifest.webmanifest',
  '/favicon.svg',
  '/brand/pwa-icon-192.png',
  '/brand/pwa-icon-512.png',
  '/brand/polar-hrms-icon.png',
]

const STATIC_EXTENSIONS = /\.(?:css|js|mjs|png|jpg|jpeg|svg|webp|ico|woff2?|ttf|webmanifest)$/i

function isApiRequest(url) {
  return url.pathname === '/api' || url.pathname.startsWith('/api/')
}

function isStaticAsset(url) {
  return url.pathname.startsWith('/assets/') || STATIC_EXTENSIONS.test(url.pathname)
}

self.addEventListener('install', (event) => {
  event.waitUntil(
    caches.open(SHELL_CACHE).then((cache) => cache.addAll(SHELL_ASSETS)).then(() => self.skipWaiting())
  )
})

self.addEventListener('activate', (event) => {
  event.waitUntil(
    caches
      .keys()
      .then((keys) => Promise.all(keys.filter((key) => key !== SHELL_CACHE).map((key) => caches.delete(key))))
      .then(() => self.clients.claim())
  )
})

self.addEventListener('fetch', (event) => {
  const request = event.request
  if (request.method !== 'GET') {
    return
  }
  const url = new URL(request.url)
  if (url.origin !== self.location.origin || isApiRequest(url)) {
    // API and cross-origin requests always go straight to the network.
    return
  }
  if (request.mode === 'navigate') {
    // Network first for pages; fall back to the cached app shell when offline.
    event.respondWith(fetch(request).catch(() => caches.match('/index.html')))
    return
  }
  if (isStaticAsset(url)) {
    event.respondWith(
      caches.match(request).then((cached) => {
        if (cached) {
          return cached
        }
        return fetch(request).then((response) => {
          if (response.ok && response.type === 'basic') {
            const copy = response.clone()
            caches.open(SHELL_CACHE).then((cache) => cache.put(request, copy))
          }
          return response
        })
      })
    )
  }
})
