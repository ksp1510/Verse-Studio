# Testing offline by hand

A checklist for trying offline writing in a real browser (ADR 0004). About
fifteen minutes. The automated tests cover the same ground with fakes; this
is for seeing it yourself, and after changes to the sync engine, the service
worker or Next.js.

## Setup

The service worker only runs in a production build, so `npm run dev` won't do:

```bash
cd apps/web
npm run build && npm start      # http://localhost:3000; the API must be running
```

Use Chrome or Edge. **Go offline** with DevTools → Network → throttling menu →
**Offline**, or turn off Wi-Fi. *Offline* in DevTools applies to one tab; to
test opening the app offline in a new tab, turn off Wi-Fi or stop the web
server (`npm start`) instead.

For two devices, use a normal window and a separate Chrome profile (or
another browser), signed in to the same account.

## 1. One device

| # | Do | Expect |
|---|---|---|
| 1 | Sign in, open the Library, wait a few seconds. | DevTools → Application → Service workers shows `sw.js` *activated*; Cache storage has `verse-app-v1`. |
| 2 | Open a poem. Go offline. | Sidebar shows *Offline*. Versions, Export and PDF/Print are greyed out ("Needs a connection" on hover). |
| 3 | Type a line. | *Saved…*; sidebar *Offline · 1 change waiting*. |
| 4 | Reload the page. | The poem opens with your new line. |
| 5 | Click Poetry Library, search, open the Trash. | All work; Export all and Delete forever are greyed out. |
| 6 | Click **New poem**, write something. | Address is `/write/local:…`; it saves. |
| 7 | New collection → add both poems. | Saves; *Delete collection* still works for it (never synced). |
| 8 | Go back online. | Within a few seconds: *All changes synced*; the new poem's address changes to a normal id without the editor flickering; Library shows everything. |

## 2. Opening without a connection

| # | Do | Expect |
|---|---|---|
| 1 | Close all Verse Studio tabs. Turn off Wi-Fi (or stop the web server). | |
| 2 | Open `localhost:3000/library` in a new tab. | The studio opens from this browser's copy; your name in the sidebar; *Offline*. |
| 3 | Open a poem you've never opened on this device. | It opens (its text came with the library download). |
| 4 | Open Content Calendar (never visited). | "You're offline… hasn't been opened on this device yet." |
| 5 | Turn Wi-Fi back on. | Within 15 s the session is confirmed and changes sync. |

## 3. Two devices, same poem

| # | Do | Expect |
|---|---|---|
| 1 | Open the same poem on A and B. | Same text on both. |
| 2 | A goes offline and adds a line. | A: *1 change waiting*. |
| 3 | B (online) adds a different line. | B saves; within ~30 s (or on clicking back into A's window later) nothing changes on A yet: it's offline. |
| 4 | A goes back online. | A shows: *This poem was changed on another device while you were offline…* and B's text. A's Versions panel has a *From another tab or device* entry with A's line. Restoring it brings A's line back. |
| 5 | On B, click into the window. | B catches up straight away (it syncs on focus). |

## 4. Sign-out and expiry

| # | Do | Expect |
|---|---|---|
| 1 | Offline, edit a poem, then click Sign out. | A warning that 1 change hasn't reached the server. Cancel. |
| 2 | Online, sign out. | Back at sign-in. DevTools → Application → IndexedDB → `verse-studio` is empty. |
| 3 | Offline after signing out, open `localhost:3000/write`. | "Verse Studio couldn't reach the server." (nothing of yours is left to open). |

## If something's off

- **Old code after a deploy:** pages come from the network when online, so a
  reload fixes it; *Update on reload* in DevTools → Service workers forces it.
- **Start clean:** DevTools → Application → Storage → *Clear site data*
  (removes the copy, the outbox and the service worker).
