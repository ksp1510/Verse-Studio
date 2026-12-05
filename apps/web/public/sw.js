/*
 * Verse Studio service worker (ADR 0004 §6).
 *
 * Keeps the app itself (page shells, scripts, styles) so Verse Studio opens
 * without a connection after one online visit. It never stores API responses:
 * the writer's poems live only in IndexedDB, written by the app.
 *
 * - Pages: from the network, saved as they arrive; offline (or after a few
 *   seconds without an answer), the saved copy.
 * - Poems, collections and conversations (/write/<id>, /collections/<id>,
 *   /companion/<id>): Next.js serves
 *   one generic page for every id (a "fallback shell") that, on load, fetches
 *   its content (the "resume" request, marked `next-router-segment-prefetch:
 *   /_full`). Both are kept once, under /write/offline-shell, and offline
 *   they answer for any id; the app reads the id from the address.
 * - /_next/static: build output with hashed names, so a saved copy is never
 *   stale; saved on first use.
 * - Everything else (API, page data for in-app navigation, print views)
 *   goes to the network untouched. When in-app navigation fails offline,
 *   Next.js falls back to loading the page, which is answered from here.
 */

const CACHE = "verse-app-v1";
/** What the app needs to open offline, saved when the signed-in app asks. */
const SHELLS = [
  "/",
  "/write",
  "/library",
  "/collections",
  "/companion",
  "/write/offline-shell",
  "/collections/offline-shell",
  "/companion/offline-shell",
];
/** Records which build's files are saved, to drop the previous build's. */
const ASSETS_RECORD = "/__verse-sw/assets";
const NAVIGATION_TIMEOUT_MS = 4000;
const REFRESH_INTERVAL_MS = 10 * 60 * 1000;

let lastRefresh = 0;

/** /write/<id> → "/write/offline-shell"; null for other pages. */
function itemShell(url) {
  const item = /^\/(write|collections|companion)\/[^/]+\/?$/.exec(url.pathname);
  return item ? `/${item[1]}/offline-shell` : null;
}

/** The saved page that answers an address. */
function pageKey(url) {
  return itemShell(url) ?? (url.pathname.replace(/\/+$/, "") || "/");
}

const resumeKey = (shell) => `${shell}?__verse-resume`;
const isResume = (request) => request.headers.get("next-router-segment-prefetch") === "/_full";

/** The shell's resume request, as written in its HTML (`__NEXT_CLIENT_RESUME=fetch(...)`). */
function resumeRequestIn(html) {
  const found = /__NEXT_CLIENT_RESUME=fetch\(location\.pathname\+'(\?[^']*)',\{[^}]*?headers:\{([^}]*)\}/.exec(html);
  if (!found) return null;
  const headers = {};
  for (const [, name, value] of found[2].matchAll(/'([^']+)':\s*'([^']*)'/g)) headers[name] = value;
  return { search: found[1], headers };
}

/** Pages the app can show offline: not the API, sign-in, or print views (those need the server). */
function isAppPage(url) {
  return !/^\/(api|login|print|_next|__verse-sw)(\/|$)/.test(url.pathname) && !url.pathname.endsWith(".js");
}

function assetsIn(text) {
  return [...new Set(text.match(/\/_next\/static\/[\w\-.~%/]+/g) ?? [])];
}

const isHtml = (response) => (response.headers.get("content-type") ?? "").includes("text/html");
const keepable = (response) => response.ok && !response.redirected && response.type === "basic" && isHtml(response);
const delay = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

async function handleNavigation(request) {
  const url = new URL(request.url);
  const key = pageKey(url);
  const cache = await caches.open(CACHE);
  const network = fetch(request).then(async (response) => {
    if (keepable(response)) await cache.put(key, response.clone());
    return response;
  });
  const saved = await cache.match(key);
  try {
    if (!saved) return await network;
    // A slow connection shouldn't keep the writer waiting for code they already have.
    return await Promise.race([network, delay(NAVIGATION_TIMEOUT_MS).then(() => saved.clone())]);
  } catch {
    return saved ?? offlinePage();
  }
}

/** A poem or collection page's content: from the network, else the saved copy (same for every id). */
async function handleResume(request, shell) {
  const cache = await caches.open(CACHE);
  try {
    const response = await fetch(request);
    if (response.ok && response.type === "basic") await cache.put(resumeKey(shell), response.clone());
    return response;
  } catch (error) {
    const saved = await cache.match(resumeKey(shell));
    if (saved) return saved;
    throw error;
  }
}

async function handleAsset(request) {
  const cache = await caches.open(CACHE);
  const saved = await cache.match(request);
  if (saved) return saved;
  const response = await fetch(request);
  if (response.ok) await cache.put(request, response.clone());
  return response;
}

/**
 * Saves the shells and every file they use; once a new build's files are in,
 * drops the previous build's. Skipped while signed out (pages redirect to the
 * sign-in page) or offline.
 */
async function refresh() {
  const cache = await caches.open(CACHE);
  const pages = [];
  for (const path of SHELLS) {
    let response;
    try {
      response = await fetch(path, { credentials: "same-origin" });
    } catch {
      return; // offline: try another time
    }
    if (!keepable(response)) return;
    pages.push([path, response, await response.clone().text()]);
  }
  const assets = new Set(pages.flatMap(([, , html]) => assetsIn(html)));
  for (const asset of assets) {
    if (await cache.match(asset)) continue;
    const response = await fetch(asset).catch(() => null);
    if (!response?.ok) return; // keep the previous complete set rather than a partial one
    await cache.put(asset, response);
  }
  for (const [path, response, html] of pages) {
    await cache.put(path, response);
    const resume = resumeRequestIn(html);
    if (!resume) continue;
    const content = await fetch(path + resume.search, { headers: resume.headers, credentials: "same-origin" }).catch(() => null);
    if (content?.ok) await cache.put(resumeKey(path), content);
  }

  const previous = await cache.match(ASSETS_RECORD).then((r) => (r ? r.json() : null));
  const current = [...assets].sort();
  if (previous && JSON.stringify(previous) !== JSON.stringify(current)) {
    for (const request of await cache.keys()) {
      const path = new URL(request.url).pathname;
      if (path.startsWith("/_next/static/") && !assets.has(path)) await cache.delete(request);
    }
  }
  await cache.put(ASSETS_RECORD, new Response(JSON.stringify(current), { headers: { "content-type": "application/json" } }));
  lastRefresh = Date.now();
}

function offlinePage() {
  const html = `<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Offline · Verse Studio</title></head>
<body style="font-family:system-ui,sans-serif;max-width:32rem;margin:4rem auto;padding:0 1rem;line-height:1.5">
<h1 style="font-family:Georgia,serif;font-weight:normal">You're offline</h1>
<p>This page hasn't been opened on this device yet, so it isn't available without a connection.</p>
<p><a href="/write">Go to the Writing Studio</a> &middot; <a href="/library">Poetry Library</a></p>
</body></html>`;
  return new Response(html, { status: 503, headers: { "content-type": "text/html; charset=utf-8" } });
}

self.addEventListener("install", (event) => {
  event.waitUntil(refresh().catch(() => undefined).then(() => self.skipWaiting()));
});

self.addEventListener("activate", (event) => {
  event.waitUntil(
    caches
      .keys()
      .then((names) => Promise.all(names.filter((n) => n.startsWith("verse-app-") && n !== CACHE).map((n) => caches.delete(n))))
      .then(() => self.clients.claim()),
  );
});

self.addEventListener("message", (event) => {
  if (event.data === "refresh" && Date.now() - lastRefresh > REFRESH_INTERVAL_MS) {
    event.waitUntil(refresh().catch(() => undefined));
  }
});

self.addEventListener("fetch", (event) => {
  const request = event.request;
  if (request.method !== "GET") return;
  const url = new URL(request.url);
  if (url.origin !== self.location.origin) return;
  const shell = itemShell(url);
  if (request.mode === "navigate" && isAppPage(url)) {
    event.respondWith(handleNavigation(request));
  } else if (shell && isResume(request)) {
    event.respondWith(handleResume(request, shell));
  } else if (url.pathname.startsWith("/_next/static/")) {
    event.respondWith(handleAsset(request));
  }
});
