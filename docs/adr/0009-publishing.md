# ADR 0009: Publishing Manager and Content Calendar (phase 8)

- Status: Accepted (the owner asked for phase 8 to be started, 2026-12-05, and chose to prepare posts rather than post them, for Instagram only)
- Date: 2026-12-05
- Requirements: [Phase 8 PRD](../prd/phase-8-publishing.md) (PUB-01 to PUB-10)

## Context

Designs (ADR 0008) already produce Instagram-sized images in the browser. The companion can return structured replies (ADR 0007 §1). The owner doesn't want Verse Studio to hold Instagram credentials or post by itself.

## Decision

**1. A `publishing` module (API).** Collection:

```
posts { _id, userId, poemId, designId | null, kind: FEED | STORY,
        caption (text without hashtags), hashtags: [string] (without '#', ≤ 30), altText (≤ 1,000),
        status: DRAFT | APPROVED | POSTED, scheduledAt: Instant | null, postedAt, postUrl,
        revision (@Version), createdAt, updatedAt }
```

- Endpoints under `/api/v1/publishing`: `GET /posts?from=&to=` (by `scheduledAt`, for the calendar; without them, every post), `POST /posts {poemId, designId?, kind?, scheduledAt?}` → 201, `GET/PUT/DELETE /posts/{id}` (`PUT {designId, kind, caption, hashtags, altText, scheduledAt, expectedRevision}`), `POST /posts/{id}/approve`, `POST /posts/{id}/posted {postUrl?}`, `POST /posts/{id}/reopen`.
- The poem must be the writer's and not deleted; a design must be the writer's and of the same poem.
- Hashtags are stored without `#`, deduplicated ignoring case, each `[\p{L}\p{M}\p{N}_]{1,100}`. The caption plus hashtags (as Instagram shows them: caption, a blank line, `#a #b`) must be at most 2,200 code points: else `VALIDATION_FAILED`.
- Status rules (PUB-03): approve needs a caption and a design. A `PUT` that changes content of an approved post returns it to Draft; a `PUT` to a posted post is refused with the new code `POST_CLOSED` (409), as is approving it again; `reopen` returns any post to Draft and clears `postedAt`/`postUrl`. `posted` works from Draft or Approved (the writer may post without approving). `postUrl` must be an `https://` Instagram link.
- `DesignService.delete` publishes a `DesignDeletedEvent` (in `common.event`); publishing clears that design from its posts and returns approved ones to Draft. `PoemDeletedEvent` deletes the poem's posts.
- Times are instants; the web shows and edits them in the browser's time zone.

**2. Suggest a caption (PUB-04).** `POST /api/v1/publishing/captions {poemId, designId?, kind}`: the everyday model, strict schema `{caption, hashtags: [string]}`, given the poem (title, language, tags, text) and, with a design, the lines the image shows.

- The poem must be visible to the companion (`PoetryQueryService`), else 404; the companion must be on (`AI_DISABLED`).
- The server cleans the answer: hashtags lose `#`, invalid ones and duplicates are dropped, at most 20 are kept; a caption that would break the limit is cut at a line or word boundary.
- Nothing is stored; the web puts it in the editor, which saves as usual. Purpose `CAPTION_SUGGESTION`.

**3. Web.**

- `lib/publishing`: model (limits, `postText` = what Instagram shows, `hashtagCount`, kind/format fit, `defaultAltText` from the design's lines), API client.
- `/publishing`: the groups of PUB-07. `/publishing/[id]`: the post editor: poem, image (choose a design of the poem, or make one), kind, caption with count, hashtags as chips, alt text, date and time, *Suggest a caption*, *Approve*, *Post now* (PUB-05) and *Mark as posted*. Autosaves (debounced) with `expectedRevision`, like the design editor.
- *Post now* draws the image with the design renderer (`designPng`). *Share…* uses the Web Share API with the file when `navigator.canShare({files})` says yes; the caption is copied first, since Instagram ignores shared text.
- `/calendar`: month grid (weeks start on Monday), posts as chips; a list by day under `sm`.
- *Plan a post* in the poem editor's footer and the design editor.

## Testing

- API integration tests: create (ownership, design of another poem refused), validation (hashtags, the 2,200 limit), status rules (approve needs caption and image, editing returns to Draft, posted is closed, reopen), the calendar range, design and poem deletion; captions through the scripted provider (cleaning, kept-away 404, companion off).
- Web: unit tests for counting and fit; component tests for the editor (autosave, approve, suggestion, post now with clipboard and share stubbed), the Publishing Manager groups and the calendar.
- A real browser: a month planned and a post shared; captions on the real model in English and Gujarati.

## Delivery slices

1. PRD and ADR; the `publishing` module: posts, status, events; tests. **Done.**
2. Suggest a caption: endpoint; tests. **Done.**
3. Web: Publishing Manager, post editor, post now, *Plan a post* links; user guide. **Done.**
4. Web: Content Calendar; user guide. **Done.**
5. Browser check, real-model captions in the evaluation; README; phase 8 done. **Done.**
   - Headless Chromium: a post planned from a design (its image preselected), the companion's caption used, alt text filled from the image, a date set, approved; *Copy caption* put exactly the caption and hashtags on the clipboard; *Download image* saved a 1080 × 1080 PNG; marked posted with its link. A Gujarati post planned from the calendar's + landed on 6 pm that day. Groups and calendar chips were right; no console errors; nothing scrolls sideways at 390 px. The phone calendar's month heading was given its own row.
   - The real model: captions in 1–2 s for under $0.001, in the poem's language, opening with an image and ending with a light question; 9–10 hashtags including Gujarati ones for the Gujarati poem. The evaluation has 3 caption checks (31 / 31).
   - Not checkable headless: the share sheet (*Share…* appears only where the device can share files, i.e. most phones).

## Consequences

- No Instagram credentials are held, and nothing is posted without the writer; the cost is that the writer posts by hand and marks it posted.
- Reminders exist only inside the app (the *Due* group and the calendar).
- The data model leaves room for direct posting later (a post already has everything Instagram's API would need).
