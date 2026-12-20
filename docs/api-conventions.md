# API conventions

Applies to every endpoint under `/api/v1` (TDD §12).

## Envelope

Every JSON response, success or failure:

```json
{ "success": true, "data": { }, "error": null, "timestamp": "2026-12-04T10:00:00Z" }
```

```json
{
  "success": false,
  "data": null,
  "error": {
    "code": "VALIDATION_FAILED",
    "message": "Some fields are invalid.",
    "details": [{ "field": "title", "message": "must not be blank" }],
    "requestId": "8f0c..."
  },
  "timestamp": "2026-12-04T10:00:00Z"
}
```

`204 No Content` responses have no body.

## Error codes

| Code | HTTP | Meaning |
| --- | --- | --- |
| `VALIDATION_FAILED` | 400 | Body or parameters failed validation; see `details`. |
| `MALFORMED_REQUEST` | 400 | Unreadable JSON, wrong parameter type, missing parameter. |
| `INVALID_IMPORT_FILE` | 400 | An uploaded backup can't be read; `message` says what to export instead. |
| `UNAUTHENTICATED` | 401 | No valid session. |
| `INVALID_CREDENTIALS` | 401 | Login failed. Same message for unknown email and wrong password. |
| `FORBIDDEN` | 403 | Authenticated but not allowed. |
| `AI_DISABLED` | 403 | The companion is switched off, or no OpenAI key is configured on the server. |
| `CSRF_INVALID` | 403 | Missing or stale CSRF token; fetch a new one and retry once. |
| `NOT_FOUND` | 404 | No such resource, or it belongs to another user. |
| `METHOD_NOT_ALLOWED` | 405 | |
| `REVISION_CONFLICT` | 409 | `expectedRevision` is stale. The server keeps both versions. |
| `MEMORY_LIMIT_REACHED` | 409 | The writer already has 200 memories; delete one to add or accept another. |
| `PROPOSAL_CLOSED` | 409 | The companion's proposal was already applied or dismissed. |
| `POST_CLOSED` | 409 | The post is marked as posted; reopen it to change or approve it. |
| `SYNC_RESET` | 410 | The sync cursor is older than the 90-day deletion record; download everything again (call `/sync/changes` without `since`). |
| `PAYLOAD_TOO_LARGE` | 413 | Upload over 50 MB. |
| `UNSUPPORTED_MEDIA_TYPE` | 415 | Send `application/json` (or `multipart/form-data` for uploads). |
| `TOO_MANY_ATTEMPTS` | 429 | Login throttled. |
| `AI_BUDGET_REACHED` | 429 | This month's companion budget is spent; it resets on the 1st (UTC). |
| `INTERNAL_ERROR` | 500 | Unexpected; report the `requestId`. |
| `AI_IMAGES_REFUSED` | 503 | The image provider refused the server's key (billing off on a free tier, or a wrong key). The message says which; retrying won't help. |
| `AI_UNAVAILABLE` | 503 | The AI provider failed or timed out. Nothing was changed; safe to retry. |

Codes are stable: add new ones, never repurpose.

## Request IDs

Every response carries `X-Request-Id`. A well-formed incoming `X-Request-Id` (8–64 characters of `A-Z a-z 0-9 . _ -`) is reused. The ID is in every log line and in `error.requestId`.

## Rules for new endpoints

- Controllers return `ApiResponse<T>` and delegate to an application service. No business logic in controllers.
- Throw `DomainException` subclasses for expected failures; never build error responses by hand.
- Exception messages reach the client: no poem text, secrets or internals.
- Lists return `PageResponse<T>` (`items, page, size, totalItems, totalPages`).
- Mutations of revisioned content take `expectedRevision` and throw `RevisionConflictException` on mismatch.
- Every query filters by the authenticated owner's `userId`. A resource owned by someone else is `NOT_FOUND`.
- Logs never contain request bodies or query strings.

## Authentication endpoints

| Method | Path | Auth | Notes |
| --- | --- | --- | --- |
| GET | `/api/v1/auth/csrf` | none | Issues the `XSRF-TOKEN` cookie. |
| POST | `/api/v1/auth/login` | CSRF | `{email, password}` → current user; sets `VS_SESSION`. |
| GET | `/api/v1/auth/me` | session | Current user. |
| POST | `/api/v1/auth/logout` | session + CSRF | 204. |
| GET | `/actuator/health` | none | `{"status":"UP"}`. |

## Poem endpoints

All require a session; mutations also need the CSRF header.

| Method | Path | Notes |
| --- | --- | --- |
| POST | `/api/v1/poems` | `{title?, body?, language?, status?, tags?, clientId?, writtenAt?}` → 201 poem. Title and body may be omitted to start an empty poem. With `clientId` (a UUID) the call is idempotent: a repeat returns 200 and the poem made the first time. `writtenAt` keeps when an offline poem was started (a future time becomes now). |
| GET | `/api/v1/poems` | Library list → `PageResponse<PoemSummary>`. Query: `q` (case-insensitive substring of title or body), `status`, `tag`, `language`, `trashed` (default false), `sort` (`updated` \| `written` \| `title`), `page`, `size` (1–100, default 20). |
| GET | `/api/v1/poems/tags` | Tags in use outside the trash, alphabetical. |
| GET | `/api/v1/poems/{id}` | Full poem, including one in the trash. |
| PUT | `/api/v1/poems/{id}` | `{title, body, language, status, tags, expectedRevision}` replaces the editable fields. 409 `REVISION_CONFLICT` if stale. |
| DELETE | `/api/v1/poems/{id}` | Moves to the trash (204). `?permanent=true` deletes a poem already in the trash, with its versions. |
| POST | `/api/v1/poems/{id}/restore` | Takes a poem out of the trash. |
| GET | `/api/v1/poems/{id}/export` | Downloads the poem. `format` `md` (default) or `txt`; `tz` an IANA time zone such as `Asia/Kolkata` for dates (default UTC). |
| GET | `/api/v1/poems/export` | Every poem outside the trash as a zip, one file per poem named `YYYY-MM-DD title.md`. Same `format` and `tz`. |
| GET | `/api/v1/poems/{id}/versions` | Newest first → `PageResponse<VersionSummary>` (`size` default 50). |
| POST | `/api/v1/poems/{id}/versions` | `{label?}` saves the current text as a MANUAL version → 201. |
| GET | `/api/v1/poems/{id}/versions/{versionId}` | Full version text. |
| POST | `/api/v1/poems/{id}/versions/{versionId}/restore` | `{expectedRevision}` puts that version's title and body back → poem. |

Field rules: title ≤ 200 characters, body ≤ 100,000, up to 20 tags of ≤ 40 characters (trimmed, lower-cased, de-duplicated), `language` a code such as `en`, `gu`, `hi`, `status` one of `DRAFT`, `REVISING`, `FINISHED`. Line endings are stored as `\n`.

Exports are the only responses that aren't the JSON envelope (errors still are): `Content-Disposition: attachment` with a UTF-8 file name, `Cache-Control: no-store`. Markdown has YAML front matter (`title`, `written`, `status`, `language`, `tags`), hard line breaks so every line survives rendering, and escaped line starts that Markdown would read as lists or headings. PDF is made in the browser from `/print/poems/{id}`, which shapes Gujarati and Devanagari correctly.

Every save increments `revision`, including moving to and from the trash.

`writtenAt` is when the poem was written: its creation time, or the original date of an imported poem. `sort=written` orders by it, newest first.

Versions are never lost silently:

- **AUTO**: before an edit changes the text, the previous text is saved if the newest version is older than `verse.poems.auto-version-interval` (default 10 minutes).
- **MANUAL**: saved by the writer.
- **BEFORE_RESTORE**: the text just before a restore, unless the newest version already holds it.
- **CONFLICT**: the text of an edit rejected with 409, so the writer can recover it.

## Import endpoints

| Method | Path | Notes |
| --- | --- | --- |
| POST | `/api/v1/imports/diaro` | `multipart/form-data` with the backup in `file` (Diaro's unencrypted `.zip`, or `DiaroBackup.xml`). `dryRun` defaults to `true`: the report without saving. Returns `{dryRun, imported, alreadyImported, skipped, items[]}`; each item has `action` `IMPORT` \| `ALREADY_IMPORTED` \| `SKIP` and a `reason` when skipped. |

Diaro rules: empty, archived and prose entries (average line over 150 characters) are skipped. Imported poems keep the Diaro date as `writtenAt`, Diaro tags and folder become tags (without "poems"), "posted" makes the status `FINISHED`, and the language comes from the script. Each poem remembers its Diaro entry, so importing the same or a newer backup never duplicates a poem, even one edited or trashed since. Encrypted backups (`.denc`) are rejected.

## Collection endpoints

| Method | Path | Notes |
| --- | --- | --- |
| POST | `/api/v1/collections` | `{title, description, clientId?}`; starts with one untitled section. `clientId` makes it idempotent, as for poems (repeat → 200). |
| GET | `/api/v1/collections` | Most recently edited first; summaries with `poemCount` and `sectionCount`. |
| GET | `/api/v1/collections/{id}` | Sections in order, each with its poems as summaries. Trashed poems are included with `deletedAt` set. |
| PUT | `/api/v1/collections/{id}` | Saves title, description and the whole structure: `sections: [{id, title, poemIds}]` and `expectedRevision`. A missing section id gets a new one. |
| DELETE | `/api/v1/collections/{id}` | Deletes the collection; its poems stay in the library. |
| PUT | `/api/v1/collections/{id}/poems/{poemId}` | Adds a poem at the end of `sectionId` (default: the last section). No revision needed; no-op if it's already in. |
| DELETE | `/api/v1/collections/{id}/poems/{poemId}` | Removes a poem from the collection. |
| GET | `/api/v1/collections/{id}/manuscript` | Full text for preview and print: trashed poems and empty sections left out. |
| GET | `/api/v1/collections/{id}/export` | The manuscript as one file, `format` `md` (default) or `txt`. |
| GET | `/api/v1/poems/{poemId}/collections` | `[{id, title}]` of the collections containing the poem. |

Rules: a poem appears at most once per collection (any section) but can be in many collections; every poem must be the owner's (otherwise `VALIDATION_FAILED`). Limits: 200 sections, 2,000 poems. Moving a poem to the trash keeps it in its collections (shown as trashed, left out of the manuscript); deleting it for good removes it from every collection. Adding a poem bumps the collection's `revision`, so an editor open elsewhere gets `REVISION_CONFLICT` on its next save and must reload.

## Sync endpoint

For offline clients ([ADR 0004](adr/0004-offline-sync.md)).

| Method | Path | Notes |
| --- | --- | --- |
| GET | `/api/v1/sync/changes` | `since` (an opaque cursor; omit for everything) and `limit` (per kind, 1–500, default 200). Returns `{poems[], collections[], deletions[], cursor, hasMore}`. |

- `poems` are full poems (as `GET /poems/{id}`), trashed ones included with `deletedAt` set. `collections` carry their structure as `sections: [{id, title, poemIds}]`. `deletions` are `{kind: POEM | COLLECTION, id, deletedAt}` for items deleted for good.
- Store `cursor` and send it next time. While `hasMore` is true, call again straight away with the new cursor.
- Each change is sent once per cursor; repeating a call with the same cursor is safe. Apply changes by `revision` (keep the higher one).
- Changes from the last 2 seconds are held back until the next call, so a save that's still being written can't be skipped.
- Deletion records are kept 90 days. An older cursor gets `410 SYNC_RESET`.
- Poems and collections include `clientId` when an offline client created them, so the client can match its local item to the server's id.

## Companion (ADR 0005)

| Method | Path | |
| --- | --- | --- |
| GET / PUT | `/api/v1/companion/settings` | `{enabled}` (PUT) → `{enabled, available}`. Off: nothing is sent to the AI provider. `available` is false without an OpenAI key. |
| GET | `/api/v1/companion/usage` | This month's usage: `{available, month, calls, spentUsd, budgetUsd, budgetReached}`. |
| POST | `/api/v1/companion/conversations` | Optional `{context: {type: NONE \| POEM \| COLLECTION, referenceId}}`. 201 with the conversation. The poem or collection must be the writer's (404 otherwise). |
| GET | `/api/v1/companion/conversations` | Newest first, paged (`page`, `size` ≤ 100). `about=<poem or collection id>` lists only conversations about it (the editors' panel). |
| GET | `/api/v1/companion/conversations/{id}` | `{conversation, messages[]}`, the newest 200 messages in reading order. |
| PATCH | `/api/v1/companion/conversations/{id}` | `{title?, context?}`: omitted fields are unchanged; a blank title clears it. |
| DELETE | `/api/v1/companion/conversations/{id}` | Deletes it and all its messages. 204. |
| POST | `/api/v1/companion/conversations/{id}/messages` | `{message, clientMessageId?, thinkHarder?}`. Answers with Server-Sent Events (below). |

**Sending a message.** Problems found before the reply starts are ordinary JSON errors: `AI_DISABLED` (switched off or no key), `AI_BUDGET_REACHED`, `NOT_FOUND`, `VALIDATION_FAILED`. Otherwise the response is `text/event-stream` with these events, each with JSON data:

| Event | Data |
| --- | --- |
| `tool` | `{label}`: what the companion is looking up, e.g. "Searching your poems for “rain”" |
| `delta` | `{text}`: more of the reply; append in order |
| `done` | `{conversation, userMessage, reply, usage, replayed}`: the saved messages; the conversation has its new title |
| `error` | `{code, message}`: e.g. `AI_UNAVAILABLE`. The writer's message is kept |

- Send a `clientMessageId` (a UUID) with every message. Sending the same one again after a failure retries the turn without adding a second message; after a success it returns the saved reply with `replayed: true` and costs nothing.
- If the connection drops mid-reply, the server finishes and saves the reply; reload the conversation to see it.
- The response is marked `Cache-Control: no-cache, no-transform` so proxies (including the Next.js server's compression) pass events on as they come.
- A message has `references` (poems and collections the companion looked at: `{type, id, title}`) and `toolUses` (`{name, summary}`).

**Poems kept away from the companion.** Poems have `aiExcluded` (default false), sent and returned like `tags`. Omitting it on `PUT /poems/{id}` leaves it unchanged. Such poems are never searched, read or sent to the AI provider; collections show them to the companion only as "(private poem)".

- Every model call is recorded in `ai_interactions` (tokens, estimated cost, model, outcome), never with prompt or reply text.
- The month is the calendar month in UTC. Cost is estimated from the prices in `verse.ai.prices`.

## Memory (ADR 0006)

| Method | Path | |
| --- | --- | --- |
| GET | `/api/v1/memory/status` | `{memoryEnabled, remembered, suggested, limit, index}`; `index` is `{available, searchable, waiting, model}` for meaning search. |
| PUT | `/api/v1/memory/settings` | `{memoryEnabled}` → the status. Off: memories are kept but not sent, and nothing is suggested. |
| GET | `/api/v1/memory/memories` | Newest first. `status=ACTIVE` (default) or `SUGGESTED`; `conversationId=` for one conversation's suggestions. |
| POST | `/api/v1/memory/memories` | `{kind: ABOUT_ME \| PREFERENCE \| PROJECT \| STYLE, text}` (1–300 characters). 201. |
| PATCH | `/api/v1/memory/memories/{id}` | `{kind?, text?, accept?}`; `accept: true` remembers a suggestion. |
| DELETE | `/api/v1/memory/memories/{id}` | Deletes a memory; a suggestion is dismissed and never suggested again. 204. |
| DELETE | `/api/v1/memory/memories?confirm=FORGET_EVERYTHING` | Deletes every memory and suggestion, and what meaning search stored. 204. Without `confirm`: 400. |
| GET | `/api/v1/memory/memories/export` | `verse-studio-memories.json`: remembered and suggested memories. |

A memory is `{id, kind, text, status, source: WRITER | COMPANION, conversationId, createdAt, updatedAt}`. The audit log records memory changes by id and kind, never the text.

## Literary (ADR 0007)

Everything that calls a model needs the companion on (`AI_DISABLED`, 403) and counts toward the monthly budget. A poem kept away from the companion, or in the trash, is not found (404).

| Method | Path | |
| --- | --- | --- |
| GET | `/api/v1/literary/poems/{id}/analysis` | The kept analysis, or `data: null`. `{analysis, model, createdAt, current}`; `current` is false once the poem's title or text changed. Free. |
| POST | `/api/v1/literary/poems/{id}/analysis` | Analyses the poem now (deep model) and keeps it, replacing the last one. |
| GET | `/api/v1/literary/proposals?conversationId=` | The conversation's pending and applied proposals, newest first. |
| POST | `/api/v1/literary/proposals/{id}/apply` | `{expectedRevision}` for a revision (else `REVISION_CONFLICT`); no body for a new poem. The replaced text is kept as a `BEFORE_COMPANION` version. |
| POST | `/api/v1/literary/proposals/{id}/dismiss` | 204. |
| GET | `/api/v1/literary/inspiration` | The last set of prompts, or `data: null`. Free. |
| POST | `/api/v1/literary/inspiration` | A new set of six prompts from the writer's visible poems and remembered memories; the latest 10 sets are kept. |

An analysis is `{summary, originality: {score 1–10, reason}, imagery: [{quote, note}], sound: [{quote, note}], form, tone, strongest: {quote, why} | null, toWorkOn: [{quote, suggestion}], titles: [3]}`; every quote is in the poem.

A proposal is `{id, conversationId, kind: REVISION | NEW_POEM, poemId, title, body, language, note, status: PENDING | APPLIED, resultPoemId, poemChanged, current: {title, body, revision} | null, createdAt}`. `poemChanged` means the poem was edited after the revision was proposed; `current` is the poem now, to show what would change.

A set of prompts is `{prompts: [{kind: THEME | FORM | REVISIT | WILDCARD, title, prompt, poemId}], createdAt}`; only a REVISIT has a `poemId`, always one of the writer's visible poems.

## Design (ADR 0008)

| Method | Path | |
| --- | --- | --- |
| GET | `/api/v1/design/designs` | Newest first; `poemId=` for one poem's designs. |
| POST | `/api/v1/design/designs` | `{poemId, name?, format?, template?, style?}` → 201. Defaults: the poem's title, Portrait, the brand kit's template, the Paper style in the brand kit's font. A trashed poem: 404. |
| GET | `/api/v1/design/designs/{id}` | One design. |
| PUT | `/api/v1/design/designs/{id}` | `{name, format, template, style, lines, expectedRevision, carousel?}`; a stale revision: `REVISION_CONFLICT`. `carousel` left out keeps it as it is. |
| POST | `/api/v1/design/designs/{id}/duplicate` | A copy named "… (copy)" → 201. |
| DELETE | `/api/v1/design/designs/{id}` | 204. |
| POST | `/api/v1/design/designs/{id}/background` | `{idea? (≤ 300), style? (WATERCOLOUR \| FILM_PHOTO \| INK_WASH \| RISOGRAPH \| PAPER_CUT \| OIL)}` → the design with a new painted `backgroundImage`, replacing any earlier one (10–30 s). Needs the companion and a Gemini key (`AI_DISABLED`); a refused key: `AI_IMAGES_REFUSED`. |
| POST | `/api/v1/design/designs/{id}/background/photo` | multipart/form-data, the image in the `file` part (≤ 10 MB; JPEG, PNG, GIF or BMP) → the design with the writer's photo as its `backgroundImage` (`photo: true`). Re-encoded as a JPEG ≤ 1920 px, without metadata. No AI. Not a picture: `VALIDATION_FAILED`. |
| PUT / DELETE | `/api/v1/design/designs/{id}/background` | PUT `{scrimOpacity 0–0.9}` changes the shade; DELETE removes the picture and makes the text readable on the colours again. |
| GET | `/api/v1/design/backgrounds/{imageId}` | The picture's bytes; cached as private and immutable (a new picture gets a new id). |
| GET / PUT | `/api/v1/design/brand` | `{signature (≤ 60), palette (≤ 6 colours), font, template}`. |
| POST | `/api/v1/design/suggestions` | `{poemId}` → `{lines (0-based), template, font, background (1 or 2), textColor, accentColor, reason}`. The everyday model; 2 to 8 lines with no blank lines at the edges; bad colours fall back; text below 4.5 : 1 contrast becomes near-black or near-white. Nothing stored. Companion off: `AI_DISABLED`; a poem kept away: 404. |

A design is `{id, poemId, name, format: SQUARE | PORTRAIT | STORY | LANDSCAPE, template, style, lines, backgroundImage, carousel, revision, createdAt, updatedAt}`. `backgroundImage` is null or `{imageId, averageColor, scrimColor, scrimOpacity, idea, reason, style, photo}`; `carousel` means the web splits the text into slides. `style` is `{font: SERIF | SANS | DISPLAY | HAND, textScale 0.6–1.6, lineHeight 1.1–2.2, align: LEFT | CENTER, background: [1 or 2 colours], textColor, accentColor, frame: NONE | LINE | DOUBLE, showTitle, showSignature}`; colours are `#rrggbb`. `lines` is the 0-based line numbers of the poem to show, or null for the whole poem. Deleting a poem permanently deletes its designs.

## Publishing (ADR 0009)

Posts prepared for Instagram; the writer posts them by hand. Hashtags are stored without `#`; the caption and hashtags together (caption, a blank line, `#a #b`) are at most 2,200 code points, with at most 30 hashtags of letters, numbers and underscores.

| Method | Path | Notes |
| --- | --- | --- |
| GET | `/api/v1/publishing/posts?from=&to=` | Posts dated within `[from, to)`, by date; without both, every post, latest change first. |
| POST | `/api/v1/publishing/posts` | `{poemId, designId?, kind? (FEED \| STORY), scheduledAt?}` → 201, a Draft. The poem must not be in the trash; the design must be of that poem. |
| GET / DELETE | `/api/v1/publishing/posts/{id}` | |
| PUT | `/api/v1/publishing/posts/{id}` | `{designId, kind, caption, hashtags, altText, scheduledAt, expectedRevision, slideAltTexts?}`. `slideAltTexts` (≤ 19, each ≤ 1,000) is a carousel's alt text for slides 2 onward; left out, it's kept; trailing empty ones are dropped. Changing anything but the date returns an Approved post to Draft. A posted post: `POST_CLOSED`. |
| POST | `/api/v1/publishing/posts/{id}/approve` | Needs a caption and a design. |
| POST | `/api/v1/publishing/posts/{id}/posted` | `{postUrl?}` (an `https://` Instagram link); records `postedAt`. |
| POST | `/api/v1/publishing/posts/{id}/reopen` | Back to Draft; clears `postedAt` and `postUrl` (engagement is kept). |
| PUT | `/api/v1/publishing/posts/{id}/engagement` | `{likes?, comments?, saves?, reach?}` (whole numbers ≥ 0) for a posted post only; all empty clears them. Returns the post with `engagement {…, updatedAt}`. |
| POST | `/api/v1/publishing/captions` | `{poemId, designId?, kind?}` → `{caption, hashtags}` from the everyday model, told which lines the design shows. Hashtags cleaned (no `#`, spaces and hyphens become `_`, invalid and duplicate dropped, at most 20); a caption too long is cut at a word. Nothing stored. Companion off: `AI_DISABLED`; a poem kept away: 404. |

Deleting a design removes it from its posts (approved ones return to Draft); deleting a poem permanently deletes its posts.

## Insights (ADR 0010)

| Method | Path | Notes |
| --- | --- | --- |
| GET | `/api/v1/insights?zone=Area/City` | Computed on request from the writer's poems outside the trash (without their text), versions, collections and posts. Days, months and parts of the day are in `zone` (an IANA time zone; default UTC; unknown: `VALIDATION_FAILED`). Returns `totals`, `activity` (365 days, `currentStreak`, `longestStreak`), `months` (12), `rhythm` (`counts[weekday][part]`, Monday first; night, morning, afternoon, evening), `languages`, `tags` (top 15, with `rising`), `collections`, `publishing` (posted, engagement totals, `top`, averages `byLanguage` and `byKind`), `timeline` (milestones) and `noticed` (up to five `{kind, text, href?}`). A poem without a language counts as `und`. |
| POST | `/api/v1/insights/reflection` | `{zone?}` → `{reflection}`: a few sentences from the everyday model on the last 30 days, given numbers and the titles of poems visible to the companion (never poem text). Not stored. Companion off: `AI_DISABLED`. |
