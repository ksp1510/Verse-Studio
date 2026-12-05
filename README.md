# Verse Studio

A private, AI-powered creative companion for poetry: write, organise, refine and publish, while the writer keeps their voice and ownership.

Single-user, web first (iOS later). **What the app can do and how to use it: [`docs/user-guide.md`](docs/user-guide.md).** See the PRD and TDD in the project documents (phases 5 and 6 are in [`docs/prd`](docs/prd), with ADRs [0006](docs/adr/0006-memory.md) and [0007](docs/adr/0007-literary-intelligence.md)); decisions made since then are in [`docs/adr`](docs/adr).

## Repository layout

```
apps/
  api/   Java 21 · Spring Boot 4.2 · MongoDB   (modular monolith, com.versestudio.*)
  web/   Next.js 16 · React 19 · TypeScript · Tailwind CSS 4
tools/
  companion-eval/      Asks the real companion known questions and checks the answers
docs/
  adr/                 Architecture decision records
  prd/                 Product requirements written in this repository (phase 5 onward)
  api-conventions.md   Envelope, error codes, request IDs, rules for new endpoints
  user-guide.md        What the app can do, for the writer (updated every phase)
  offline-testing.md   Checklist for trying offline writing by hand
.github/workflows/ci.yml
docker-compose.yml     Optional local MongoDB
```

## Prerequisites

- Java 21 (Maven comes with the repo: `apps/api/mvnw`)
- Node.js 22.22.2+ (or 24.15+; required by Next.js 16)
- Docker for the local MongoDB and the API integration tests, or any MongoDB server (see Checks)

## First run

1. **Database.** Either start the local one:

   ```bash
   docker compose up -d mongo
   ```

   or set `VERSE_MONGODB_URI` to your Atlas development cluster.

2. **API** (port 8080):

   ```bash
   cd apps/api
   cp .env.example .env        # then edit: owner email, a 12+ character password
   set -a; source .env; set +a
   ./mvnw spring-boot:run
   ```

   On first start the API creates your owner account from `VERSE_OWNER_EMAIL` and `VERSE_OWNER_PASSWORD`. Once you see `Created owner account`, delete `VERSE_OWNER_PASSWORD` from `.env`. There is no sign-up page.

3. **Web** (port 3000):

   ```bash
   cd apps/web
   cp .env.example .env.local
   npm install
   npm run dev
   ```

   Open http://localhost:3000 and sign in. The browser only talks to Next.js; `/api/*` is forwarded to the API, so cookies stay first-party.

## Checks

| | Command |
| --- | --- |
| API unit + integration tests (needs Docker) | `cd apps/api && ./mvnw verify` |
| Same, against a MongoDB you already run (no Docker) | `cd apps/api && VERSE_TEST_MONGODB_URI=mongodb://localhost:27017 ./mvnw verify` |
| API unit tests only | `cd apps/api && ./mvnw test` |
| One real OpenAI call (needs the key; costs well under a cent) | `cd apps/api && ./mvnw test -Dtest=OpenAiProviderLiveTest -Dverse.ai.live=true` |
| Companion evaluation: 25 real checks against a seeded test account (about 8 cents) | see [`tools/companion-eval`](tools/companion-eval/README.md) |
| Web lint / types / tests / build | `cd apps/web && npm run lint && npm run typecheck && npm test && npm run build` |

CI runs all of these on every push to `main` and every pull request.

## Configuration

| Variable | Where | Default | Purpose |
| --- | --- | --- | --- |
| `VERSE_MONGODB_URI` | api | `mongodb://localhost:27017/verse_studio` | Database connection |
| `VERSE_OWNER_EMAIL` / `VERSE_OWNER_PASSWORD` | api | — | First-run owner account only |
| `VERSE_OWNER_DISPLAY_NAME` | api | `Writer` | Shown in the app |
| `VERSE_COOKIE_SECURE` | api | `true` | `false` only for plain-HTTP local dev (the `local` profile sets it) |
| `SPRING_PROFILES_ACTIVE` | api | — | `local` for development, `prod` for JSON logs |
| `VERSE_OPENAI_API_KEY` | api | — | Turns the companion on. Secret: `.env` or a secrets manager only |
| `VERSE_AI_EVERYDAY_MODEL` / `VERSE_AI_EVERYDAY_EFFORT` | api | `gpt-6.1-terra` / `low` | Model for conversation turns |
| `VERSE_AI_DEEP_MODEL` / `VERSE_AI_DEEP_EFFORT` | api | `gpt-6.2-sol` / `medium` | Model for collection reviews and *Think harder* |
| `VERSE_AI_MONTHLY_BUDGET_USD` | api | `10` | The companion stops for the month once estimated spend reaches this |
| `VERSE_AI_EMBEDDING_MODEL` / `VERSE_AI_EMBEDDING_DIMENSIONS` | api | `text-embedding-3-small` / `512` | Meaning search; changing either re-embeds every poem |
| `VERSE_API_ORIGIN` | web | `http://localhost:8080` | Where Next.js forwards `/api/*` |

Model prices for the usage estimate are in `apps/api/src/main/resources/application.yml` (`verse.ai.prices`, from OpenAI's pricing page on 2026-12-05). If you switch a tier to another model, add its price there.

Secrets (database credentials, the OpenAI key, later AWS keys) live only in the environment or a secrets manager, never in the repository or the browser.

## Roadmap status

| Phase | Focus | Status |
| --- | --- | --- |
| 0 | Foundation: skeletons, conventions, CI, authentication | Done |
| 1 | Writing foundation: poems, editor, versions, library, search, exports, Diaro import | Done |
| 2 | Collections: sections, ordered poems, manuscript preview and export | Done |
| 3 | Offline sync: write without a connection, sync on reconnect | Done |
| 4 | Companion: conversation, recent work, suggestions | Done |
| 5 | Memory: memories the writer approves, finding poems by meaning | Done |
| 6 | Literary intelligence: analysis, revisions and translations you apply, Inspiration prompts | Done |
| 7 | Design Studio: poems as images in English, Gujarati and Hindi, brand kit, suggested designs | Done |
| 8 | Publishing Manager and Content Calendar: Instagram posts prepared, approved, planned and handed over to post | Done |
| 9 | Creative Insights: activity, rhythm, themes, collections and posts shown back to you, things worth noticing, and a reflection from the companion on request | Done |
| 10 | iOS | Planned |
