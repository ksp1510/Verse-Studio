# ADR 0010: Creative Insights (phase 9)

- Status: Accepted (the owner asked for phase 9 to be started, 2026-12-05, and chose typed-in engagement and observations on the Insights page only)
- Date: 2026-12-05
- Requirements: [Phase 9 PRD](../prd/phase-9-creative-insights.md) (INS-01 to INS-12)

## Context

The data is already in MongoDB: poems (`writtenAt`, `updatedAt`, status, language, tags, word count), poem versions (saved at most every 10 minutes while editing), collections (sections of poem ids) and posts (ADR 0009). A personal library is thousands of poems at most. There is no chart library in the web app.

## Decision

**1. Engagement on posts (INS-01).** `posts` gains `engagement: { likes, comments, saves, reach (each ≥ 0 or null), updatedAt } | null`. `PUT /api/v1/publishing/posts/{id}/engagement {likes?, comments?, saves?, reach?}` works only on posted posts (else `VALIDATION_FAILED`), doesn't change the status, and isn't affected by `POST_CLOSED`. Reopening keeps it. Score for ranking: likes + 2 × comments + 3 × saves.

**2. An `insights` module (API), computed on request.** `GET /api/v1/insights?zone=Area/City` (an IANA zone from the browser; invalid → `VALIDATION_FAILED`; absent → UTC) loads the writer's poems outside the trash (without bodies), the versions of the last year (only `poemId` and `createdAt`), collections and posts, and computes in memory:

- `totals`, `activity` (365 days: poems written, poems last edited (on another day) and versions saved per local day; current and longest streak of days with activity, where today without activity yet doesn't break the streak), `months` (12), `rhythm` (7 × 4: Monday first; night 0–6, morning 6–12, afternoon 12–18, evening 18–24, by `writtenAt`), `languages`, `tags` (top 15, `rising` when used in more poems in the last 90 days than the 90 before, and at least twice), `collections`, `publishing`, `timeline`, `noticed`.
- Nothing is stored or cached: at this size it takes milliseconds, and it's always current. Revisit if a library grows past ~20,000 poems.
- A `Clock` gives "now", so tests are deterministic.

**3. Noticed (INS-10)** is a list of rules, each producing at most one observation with a weight; the five heaviest are returned, as `{kind, text, href?}`. Rules (thresholds in brackets):

| Kind | When |
| --- | --- |
| `STALE_DRAFT` | the oldest draft or revising poem not updated for [60] days (with how many others) |
| `GAP` | no activity for [14] days |
| `STREAK` | a current streak of [3]+ days |
| `RHYTHM` | the most common weekday and part of the day, if it has [25%]+ of the last year's poems (at least [8]) |
| `RISING_TAG` | the strongest rising tag |
| `COLLECTION_NEAR` | a collection with [75%]+ finished but not all (and 4+ poems) |
| `POSTS_DUE` / `NOTHING_PLANNED` | posts due; or something posted in the last 60 days but nothing scheduled in the next 7 |
| `TOP_POST` | the best post of the last 90 days, if its score is at least twice the average of the others (3+ with engagement) |
| `MISSING_ENGAGEMENT` | posts posted 3+ days ago without engagement |

**4. Reflection (INS-11).** `POST /api/v1/insights/reflection {zone}`: the everyday model, strict schema `{reflection}`, given the last 30 days' numbers (poems, words, active days, languages, tags, statuses), the titles of that month's poems visible to the companion, and the *Noticed* texts that don't name kept-away poems. No poem text is sent. Companion must be on (`AI_DISABLED`). Purpose `INSIGHTS_REFLECTION`. Not stored.

**5. Web.** `/insights`: *Noticed* with *Ask the companion about this month*, then the sections of the PRD. Charts are small React components drawing SVG or CSS (a year heatmap of 53 × 7 squares, bars, a 7 × 4 grid, progress bars), each with a text alternative (a table or a sentence) for screen readers. The post editor shows an *Engagement* form for posted posts.

## Testing

- API integration tests with a fixed clock and a seeded library: totals, activity and streaks across a time zone boundary, rhythm, rising tags, collections, publishing with engagement, timeline milestones, each *Noticed* rule firing and not firing, the zone validation; engagement endpoint rules; reflection through the scripted provider (no kept-away titles, companion off).
- Web: component tests for the Insights page (sections render from a fixture, empty library) and the engagement form.
- A real browser on a seeded library; the reflection on the real model in the evaluation.

## Delivery slices

1. PRD and ADR; engagement on posts (API, post editor, Publishing Manager); tests. **Done.**
2. The insights endpoint: everything but *Noticed*; tests. **Done.**
3. *Noticed* and the reflection; tests. **Done.** Poems missing a language, status or date (old or imported data) are read with defaults (language `und`).
4. Web: the Insights page; user guide. **Done.**
5. Browser check, reflection in the evaluation; README; phase 9 done. **Done.** Real model: 33/33 in the evaluation; the reflection stuck to the month's numbers and visible titles. In the browser (seeded year, India time): every section, no console errors, no sideways scroll on a phone; fixed fainter activity squares, a clipped month label, the phone heatmap opening at the oldest weeks, and decimals in average likes.

## Consequences

- Always-current insights with no new collections or background jobs; the cost is computing on each visit, fine at personal scale.
- Engagement is only as current as the writer keeps it.
- Observations are predictable and free; the model is used only on request.
