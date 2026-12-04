# ADR 0004: Offline writing and sync (phase 3)

- Status: Accepted (owner approved 2026-12-04)
- Date: 2026-12-04

## Context

Phase 3 lets the writer keep writing without a connection (a train, a flaky café Wi-Fi, a laptop that sleeps) and have the work reach the server when the connection returns. The iOS app (phase 10) will need the same sync protocol, so it should be a server API, not a browser-only trick.

What already exists and is reused:

- Every poem and collection has a `revision`; writes send `expectedRevision` and get `409 REVISION_CONFLICT` when stale.
- A rejected poem edit is already kept as a `CONFLICT` version, so replaying an old offline edit can never lose text.
- The editor's `Autosaver` already retries failed saves and blocks closing the tab with unsaved text.

What's missing: the browser forgets everything on reload, new poems need the server to make an id, and there is no cheap way to ask "what changed since I last looked?", including what was deleted.

## Decision

**1. Local copy in IndexedDB (web).** Poems (full text), collections and the tag list are kept in IndexedDB via a small store module, not TanStack Query persistence, so the outbox and the cache commit together. Reads come from the local copy first and refresh from the server in the background.

**2. An outbox of pending changes.** Every poem create, edit, trash, restore and collection change is written to the local copy and appended to an outbox in the same IndexedDB transaction. A sync worker drains the outbox in order whenever the browser is online: on start, on the `online` event, after each local change and every 30 seconds. One change at a time per item, oldest first, with backoff on network errors.

**3. Client-made ids for offline creates.** `POST /api/v1/poems` and `/collections` accept an optional `clientId` (a UUID made by the browser). The server stores it with a unique `{userId, clientId}` index and returns the existing item if the same `clientId` arrives again, so a create retried after a lost response never makes a duplicate. The browser maps `clientId` to the server id once it knows it and rewrites queued changes that refer to it.

**4. A change feed.** `GET /api/v1/sync/changes?since=<cursor>` returns poems and collections changed after the cursor (by `updatedAt` with an id tie-break), plus **tombstones** for items deleted forever (a new `deletions` collection, kept 90 days). The response carries the next cursor. A cursor older than the tombstone window answers `410 SYNC_RESET`, and the browser re-downloads everything.

**5. Conflicts.** Offline edits replay with the `expectedRevision` they were made against. On `409`, the server has already kept the offline text as a `CONFLICT` version ("From another tab or device"); the browser takes the server's copy, marks the poem *Has a conflicting version*, and the writer picks one in the Versions panel. Collections, which have no versions, take the server's copy and reapply the queued structural change when it still applies (add/remove a poem); otherwise the writer is told it was dropped.

**6. App shell offline.** A service worker caches the built app (JavaScript, CSS, fonts, the app routes' HTML) so the app opens without a connection after one online visit. API requests are never cached by the service worker; offline data comes only from IndexedDB.

**7. Session.** While offline the app trusts the last confirmed session. When back online, a `401` pauses sync, keeps the outbox, and asks the writer to sign in again; nothing is discarded.

**8. What's online-only** (shown greyed out with "Needs a connection"): Diaro import, exports, Delete forever, deleting a collection, and the version history panel.

## Delivery slices

1. API: `clientId` idempotent creates, deletion tombstones, `GET /sync/changes`, tests. **Done.**
2. Web: IndexedDB store, outbox and sync worker (framework-free, unit-tested with fake IndexedDB), online/offline status in the shell. **Done.**
3. Web: editor, library and collections read and write through the store; offline creates. **Done.** Editors pass the text they last saw (`basedOn`); a mismatch means an edit arrived from elsewhere, so the save is refused (`LocalConflictError`) and the editor's text is queued as `poem.keep`, sent against an older revision so the server keeps it as a CONFLICT version. Where IndexedDB is unavailable, an in-memory copy (fake-indexeddb) stands in.
4. Web: service worker for the app shell; online-only actions disabled offline. **Done.** `public/sw.js`, registered only in production builds after the session is confirmed. Pages are network-first (saved copy after 4 s or offline); `/_next/static` is cache-first; the API, in-app navigation data (`?_rsc`), sign-in and print views are never answered from the cache. With Cache Components, every `/write/<id>` (and `/collections/<id>`) page is one generic *fallback shell* that fetches its content on load (`__NEXT_CLIENT_RESUME`, a `next-router-segment-prefetch: /_full` request); the worker keeps that shell and its content once and serves them for any id, so screens read the id from the address (`useRouteId`), not the route params. The app shell opens offline on the stored account (`SyncEngine.storedAccount`) when `/auth/me` can't be reached, and rechecks every 15 s. React Query runs with `networkMode: "always"`, since screens read the local copy. Online-only actions use `useOnline()` (browser connectivity and the last sync). Verified end to end in headless Chromium against a production build: offline reload, navigation, a fresh tab, writing and creating offline, then syncing and the address change on reconnect.
5. Guide update, manual offline test (DevTools → Network → Offline), docs. **Done.** Checklist in `docs/offline-testing.md`. Two-device runs in headless Chromium (separate profiles, production build) found and fixed: an opened item could show a stale copy for up to 30 s, because the feed holds back the last 2 s (opening an item now fetches it directly, throttled to once per 10 s per item, and the scheduler also syncs on window focus); and the conflict notice could be lost when the sync's two events reached the editor in the other order (the notice now follows the poem's `conflictAt`).

## Consequences

- Data lives in two places; the server stays the source of truth and the local copy can always be rebuilt from the change feed.
- Poem text is stored unencrypted in the browser's IndexedDB on this computer. Signing out clears it.
- The iOS app can reuse the same `clientId`, change feed and conflict rules.
