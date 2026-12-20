# Deployment plan

- Status: **Chosen: free tier. Vercel (web) + Render free (API) + MongoDB Atlas M0** (2026-12-06). Nothing is deployed yet.
- History: written 2026-12-05 after phase 9 (one server); revised 2026-12-06 for Render Starter, then for the free tier at the owner's request.
- Config: [`render.yaml`](../render.yaml) (API) and [`apps/web/vercel.json`](../apps/web/vercel.json) (web). Steps marked **You** need the owner's accounts or secrets.

## What runs where

```
Browser ──HTTPS──▶ Vercel: Next.js (verse-web) ──/api + secret──▶ Render free: Spring Boot (verse-api) ──▶ MongoDB Atlas M0
                                                                                                          ▲
                                                               your computer: deploy/backup.sh ──▶ your S3 bucket, encrypted
```

| Part | Where | Cost | Notes |
| --- | --- | --- | --- |
| Web (Next.js 16) | **Vercel** Hobby, functions in Singapore (`sin1`) | free | The address the writer uses. `/api/*` is forwarded to the API, so cookies stay first-party and no CORS is needed. Doesn't sleep. |
| API (Spring Boot 4, Java 21) | **Render** free web service, Docker, Singapore | free | **Sleeps after 15 idle minutes**; the next request waits while it starts (expect 1–2 minutes on the free CPU). 512 MB. |
| Database | **MongoDB Atlas** M0, AWS Singapore | free | 512 MB of storage, plenty for a personal library. Meaning search runs in the API (ADR 0006), so no Atlas Vector Search. |

**What the sleeping API means for the writer:** the app is offline-first, so opening it and writing work at once. Sync, the companion, analysis and other server features wait until the API is awake. The first request after a quiet spell wakes it.

**Free-tier limits to know:**
- Render's free services share 750 hours a month per workspace; one API that sleeps when idle stays within it.
- Render may restart free services at any time. Nothing is lost: everything lives in Atlas.
- Vercel Hobby is for personal, non-commercial use, which fits one writer's studio.

## The API's public address, and how it's protected

On Render's free tier the API can't be private, so it has a public `onrender.com` address. Two things keep that safe:

1. **A shared secret.** Render generates `VERSE_PROXY_SECRET`, and the same value is set in Vercel. The web app (`apps/web/src/proxy.ts`) adds it to every request it forwards, and the API (`ProxySecretFilter`) refuses any request without it (403). Health checks are the only exception, so Render can probe the API.
2. **The visitor's real address.** The web app also sends the visitor's address (from Vercel's `x-real-ip`, which a browser can't set), and the API uses it for sign-in throttling. Without it, every visitor would share Vercel's address, and someone guessing passwords could lock the writer out. Headers with these names sent by a browser are removed before forwarding.

Tested locally (2026-12-06) with a production build of the web app and the API jar:
- requests without the secret, or with a guessed one, get 403;
- health checks work;
- five wrong passwords from one visitor lock out only that visitor, and the writer signs in normally from another;
- a browser claiming another visitor's address is recorded under its own.

With no secret set (local development), nothing changes.

## Memory

The API runs with `JAVA_OPTS` from `render.yaml`: a 256 MB heap, the serial collector and smaller thread stacks. Measured 2026-12-06 with those flags, against a throwaway database:
- 266 MB after start;
- **301 MB at peak**, after creating 500 poems and serving the full sync, the export and insights.

That's within the 512 MB limit. **Not measured:** a large Diaro import (zip up to 50 MB). Prefer copying the local database (below) over importing in production.

## Secrets

| Variable | Where | Value |
| --- | --- | --- |
| `VERSE_MONGODB_URI` | Render | The **`verse-app`** user's string: `mongodb+srv://verse-app:<password>@cluster0.l5fltuo.mongodb.net/verse_studio?retryWrites=true&w=majority`. That user has `readWrite` on `verse_studio` only. |
| `VERSE_OPENAI_API_KEY` | Render | A **separate OpenAI project key** for production, with a monthly limit in OpenAI's dashboard, on top of the app's own `VERSE_AI_MONTHLY_BUDGET_USD` (10). |
| `VERSE_GEMINI_API_KEY` | Render | Optional. A Google AI Studio key on a paid plan (Gemini's free tier makes no images), for design backgrounds. Each picture (about US$0.03) counts toward the same monthly budget. Pictures are kept in Atlas (GridFS), roughly 0.2–0.5 MB each. The model is `gemini-nano-banana-3` unless `VERSE_GEMINI_IMAGE_MODEL` says otherwise (e.g. `gemini-3.1-flash-lite-image`, the fastest, at the same price). Check it once with `./mvnw test -Dtest=GeminiImageProviderLiveTest -Dverse.ai.live=true` and the key in the environment. |
| `VERSE_OWNER_EMAIL`, `VERSE_OWNER_PASSWORD` | Render | Create the writer's account on first start. A new long password used only here; remove both after the first sign-in. |
| `VERSE_PROXY_SECRET` | Render (generated) **and** Vercel | Copy Render's generated value into Vercel. |
| `VERSE_API_ORIGIN` | Vercel | The API's Render address, e.g. `https://verse-api.onrender.com`. Not secret. Read at build time, so redeploy Vercel after changing it. |

## Launch steps

1. **You: Atlas** (done): M0 on AWS Singapore. Users `verse-app` (readWrite) and `backup` (read) on `verse_studio`.
2. **You: Render.** New → **Blueprint** → `Verse-Studio`. Enter the `sync: false` values, then Apply. No card is needed for the free plan.
3. **Allow Render in Atlas.** Copy the service's outbound IPs (Render: `verse-api` → Connect → Outbound) into Atlas **Network Access**. Until then the API can't reach the database, and its health check fails.
4. **You: Vercel.** Add New → Project → import `Verse-Studio`, with these settings:
   - **Root Directory:** `apps/web` (Vercel detects Next.js).
   - **Environment Variables:** `VERSE_API_ORIGIN` and `VERSE_PROXY_SECRET` (Production).
   - Deploy.
5. **Check:**
   - Open the Vercel address and sign in (the first time may wait while the API wakes).
   - The session cookie should be `Secure` and `HttpOnly`.
   - Opening `https://<api>.onrender.com/api/v1/auth/csrf` directly should give 403.
6. **Move your data:** copy the local database as it is (keeps everything):
   - locally: `mongodump --db verse_studio --archive --gzip > verse.archive.gz`
   - then: `mongorestore --archive=verse.archive.gz --gzip --uri "<admin URI>"`

   Or re-import from Diaro. Then restart the API so meaning search loads the vectors.
7. **Backups:** a first `deploy/backup.sh`, then a restore drill (below).
8. **Custom domain (optional):** add it in Vercel (Settings → Domains); Vercel handles the certificate.
9. Install the app on your phone ("Add to Home Screen") and test offline writing and sync.

## Backups

**Atlas M0 has no backups,** so the app has its own. **Chosen (2026-12-06): manual backups to the owner's S3 bucket,** run from the owner's computer: [`deploy/README.md`](../deploy/README.md).

- `deploy/backup.sh`: `mongodump --archive --gzip`, encrypted with the owner's gpg key, uploaded with an **upload-only** AWS key to a private bucket with versioning on.
- `deploy/restore.sh`: the latest backup (or a chosen one) into a scratch database on the owner's computer; `--live` restores over production after a typed confirmation.
- Atlas gets a **read-only** backup user, and the owner's IP is allowed **temporarily** for each run.
- **When:** weekly, and before anything risky (a large import, a deploy that changes data). The most that can be lost is the work since the last backup.
- **Tested** (2026-12-06, against the local database): 17 collections backed up and restored into a scratch database with identical content checksums (`dbHash`). The encrypted file is unreadable without the key. A wrong database name and an unreachable server both fail with a clear message, and leave no file behind.
- **Restore drill:** once before launch, then every few months.
- **If manual backups get skipped:** the same script can run nightly as a Render cron job (about $1 a month) with no changes. Or Atlas Flex (about $8 a month) includes daily snapshots.
- Your browser's offline copy is **not** a backup: it's emptied on sign-out.

## Updates and operations

- **Deploys:**
  - Push to `main` → CI → Render rebuilds the API (only when `apps/api` changed), and Vercel rebuilds the web app.
  - A failed deploy leaves the previous version running.
- **Rollback:**
  - Render: Events → an earlier deploy → Rollback.
  - Vercel: Deployments → an earlier one → Promote.
- **Logs:**
  - Render: `verse-api` → Logs; JSON lines with a `requestId`. `render logs` works too, once the CLI is signed in.
  - Vercel: the project's Logs.
- **Uptime:** checks would keep waking the API and use up free hours, so skip uptime monitoring on the free tier.
- **Database changes:** no migration framework; documents are read leniently. A deploy that needs a data change ships a one-off script, run after a backup.
- **Service worker:** pages are network-first, so an open tab picks up new code on its next load.

## Running costs

| Item | Per month |
| --- | --- |
| Vercel Hobby, Render free, Atlas M0 | free |
| Backups in S3 (a few MB a week) | cents |
| Domain (optional) | about $1, bought yearly |
| OpenAI | as used; capped by the app budget (default $10) and the OpenAI project limit. A typical companion turn costs $0.002–0.02. |

## If the free tier isn't enough

- **The API's start-up wait is annoying:** switch `verse-api` to Render Starter ($7 a month, never sleeps) by changing `plan: free` to `plan: starter`.
- **The database grows past 512 MB or wants managed backups:** move to Atlas Flex.
- **One server instead** (the original plan): a 4 GB VPS running everything with Docker Compose. Cheapest when always on, but you look after the server.
