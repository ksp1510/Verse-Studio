# Deployment plan

- Status: **Chosen: Render + MongoDB Atlas** (2026-12-06). Nothing is deployed yet.
- Date: 2026-12-05, after phase 9; revised 2026-12-06 when the owner chose Render.
- The blueprint is [`render.yaml`](../render.yaml). Steps marked **You** need the owner's accounts, payment or secrets.

## What runs where

```
Browser ──HTTPS──▶ verse-web (Render web service, Next.js) ──/api──▶ verse-api (Render private service, Spring Boot)
                                                                        │
                                                                        ▼
                                                     MongoDB Atlas (database verse_studio)
                                                                        ▲
                               your computer: deploy/backup.sh ──▶ your S3 bucket, encrypted
```

| Part | Render service | Notes |
| --- | --- | --- |
| Web (Next.js 16) | `verse-web`, web service, Node 22, Starter | The only public address. `/api/*` is forwarded to the API, so cookies stay first-party and no CORS is needed (ADR 0005 streaming works through it). |
| API (Spring Boot 4, Java 21) | `verse-api`, **private service**, Docker (`apps/api/Dockerfile`), Starter | No public address; only `verse-web` reaches it, over Render's private network. Profile `prod`: JSON logs, `Secure` cookies, health probes. |
| Database | MongoDB Atlas, M0 (free) to start | Render has no MongoDB. Meaning search runs in the API (ADR 0006), so Atlas Vector Search isn't needed. |

- **Region:** Render **Singapore**, and Atlas on **AWS Singapore (ap-southeast-1)**, so the API and database are close to each other and to India.
- **Why Starter, not Free:** free services sleep after 15 idle minutes and wake in about a minute, and private services aren't free. Starter instances don't sleep.

## Made in the repo (this change)

1. **`render.yaml`**: the two services, their region and plan, build and start commands, the web health check (`/login`), and every environment variable. Secrets are `sync: false`, so Render asks for them and they never live in git. Each service deploys on pushes to `main` **after CI passes** (`autoDeployTrigger: checksPass`), and only when its own folder changed.
2. **`apps/web/next.config.ts`**: the API address can come from `VERSE_API_HOST` (the private host name Render provides) and becomes `http://<host>:8080`. `VERSE_API_ORIGIN` still wins when set; without either, local development is unchanged. The address is written into the build, and Render provides it at build time.
3. **`apps/api/Dockerfile`**: JVM flags come from `JAVA_OPTS` (default unchanged). On Render, `render.yaml` sets a 256 MB heap, the serial collector and smaller thread stacks to fit the 512 MB instance.

**Memory check** (2026-12-06, the production jar with Render's flags, against a throwaway database): 266 MB after start; **301 MB peak** after creating 500 poems and serving the full sync, the export and insights. That leaves about 200 MB of headroom. **Not measured:** a large Diaro import (zip up to 50 MB). If the first import fails with an out-of-memory restart, switch `verse-api` to Standard (2 GB) for the import, then back.

## Secrets

All are entered in the Render dashboard (`verse-api` → Environment), never in git:

| Variable | Value |
| --- | --- |
| `VERSE_MONGODB_URI` | Atlas connection string **with the database name**: `mongodb+srv://<user>:<password>@<cluster>/verse_studio?retryWrites=true&w=majority`. The Atlas user only has `readWrite` on `verse_studio`. |
| `VERSE_OPENAI_API_KEY` | A **separate OpenAI project key** for production, with a monthly spending limit in OpenAI's dashboard, on top of the app's own `VERSE_AI_MONTHLY_BUDGET_USD` (10 by default). |
| `VERSE_OWNER_EMAIL`, `VERSE_OWNER_PASSWORD` | Create the writer's account on first start. Use a new long password used only here; remove both after the first sign-in. |

## Launch steps

1. **You: MongoDB Atlas.** Create a free M0 cluster on AWS Singapore. Then:
   - Add a database user with `readWrite` on `verse_studio` only.
   - Under Network Access, allow **Render's outbound IP ranges for Singapore** (shown in the Render dashboard under the service's Connect → Outbound). Avoid `0.0.0.0/0`.
2. **You: OpenAI.** Create a production project key with a monthly limit.
3. **You: Render.** New → **Blueprint** → the `Verse-Studio` repository. Approve GitHub access, enter the secrets above when asked, and confirm the two Starter services (about $7 a month each).
4. **Check the deploy:**
   - Open `https://verse-web-….onrender.com/login` and sign in.
   - In the browser's developer tools, the session cookie should be `Secure` and `HttpOnly`.
   - `verse-api` should have no public URL.
   - Write a poem on your phone and see it on the computer.
5. **Check visitor addresses:** sign-in throttling is per visitor. Render adds the visitor's address to `X-Forwarded-For`, Next.js passes it on, and the API trusts the header only from private addresses (`forward-headers-strategy: native`), so a visitor can't fake it. Confirm with two wrong passwords: the API log (`verse-api` → Logs) should show your own address, not a `10.x` one.
6. **Move your data:**
   - Either import your Diaro backup again in the app,
   - or copy the local database as it is (keeps versions, collections, designs, posts, memories and conversations): `mongodump --db verse_studio --archive --gzip` locally, then `mongorestore --archive --gzip --uri "<Atlas URI>"`.

   Then let the semantic index rebuild.
7. **Backups before relying on it:** the one-time setup in `deploy/README.md`, a first backup, then a restore drill.
8. **Custom domain (optional):** add it to `verse-web` (Settings → Custom Domains). Render issues and renews the certificate.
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

- **Deploys:** push to `main` → CI → Render builds and swaps in the new version once its health check passes. A failed deploy leaves the old version running.
- **Rollback:** in the service's Events, choose an earlier deploy → Rollback.
- **Logs:** each service's Logs tab; the API logs JSON with a `requestId` on each line.
- **Uptime:** an UptimeRobot or Healthchecks.io check on `https://<web address>/api/v1/auth/csrf` every 5 minutes (it passes through web and API).
- **Database changes:** the app has no migration framework; documents are read leniently. A deploy that needs a data change ships a one-off script, run after a backup.
- **Service worker:** pages are network-first, so an open tab picks up new code on its next load.

## Running costs (approximate)

| Item | Per month |
| --- | --- |
| `verse-web`, Render Starter | $7 |
| `verse-api`, Render Starter | $7 |
| MongoDB Atlas M0 | free (Flex from about $8, if you prefer its backups) |
| Backups (S3, a few MB a week) | cents |
| Domain (optional) | about $1, bought yearly |
| OpenAI | as used; capped by the app budget (default $10) and the OpenAI project limit. A typical companion turn costs $0.002–0.02. |

## Decisions for the owner

1. **Domain:** the free `onrender.com` address, or your own subdomain.
2. **Your data:** re-import from Diaro, or copy the local database as it is.

## Alternative considered: one server

One 4 GB VPS (Hetzner about €5 a month) running Caddy, web, API, MongoDB and a backup job with Docker Compose is cheaper and keeps the database private. It also means owning server updates, firewall, certificates and restarts. The owner chose Render for less to look after; the containers can move to a server later unchanged.
