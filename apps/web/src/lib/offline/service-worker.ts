/**
 * The service worker (public/sw.js) keeps the app itself so it opens without
 * a connection (ADR 0004 §6). Only in production builds: in development it
 * would serve stale code, so any earlier registration is removed instead.
 */
export function registerServiceWorker(): void {
  if (typeof navigator === "undefined" || !("serviceWorker" in navigator)) return;
  const workers = navigator.serviceWorker;
  if (process.env.NODE_ENV !== "production") {
    void workers.getRegistrations().then((all) => all.forEach((registration) => void registration.unregister()));
    return;
  }
  void workers
    .register("/sw.js", { scope: "/", updateViaCache: "none" })
    // Signed in and online: make sure the pages and code to open offline are saved.
    .then(() => workers.ready)
    .then((registration) => registration.active?.postMessage("refresh"))
    .catch(() => undefined); // offline support is a bonus; the app works without it
}
