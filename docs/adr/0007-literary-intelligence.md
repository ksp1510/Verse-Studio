# ADR 0007: Literary intelligence and Inspiration (phase 6)

- Status: Accepted (the owner asked for phase 6 to be started, 2026-12-05)
- Date: 2026-12-05
- Requirements: [Phase 6 PRD](../prd/phase-6-literary-intelligence.md) (LIT-01 to LIT-10)

## Context

The companion ([ADR 0005](0005-companion-foundation.md), [ADR 0006](0006-memory.md)) reads poems through read-only tools and talks about them. Phase 6 adds structured analysis, edits and translations the writer applies, and writing prompts. Carried over: every model call goes through `AiGateway`; the AI reaches data only through application services; kept-away poems never reach the provider; poem changes are revisioned and the web keeps an offline copy that it refreshes after server-side changes (as *Restore* does).

## Decision

**1. Structured replies.** `AiRequest` gains an optional `responseSchema` (name + JSON Schema). `OpenAiProvider` sends it as the Responses API's strict `json_schema` text format, so the reply is guaranteed to parse. The fake provider returns scripted JSON. Analysis and prompts use it; conversations don't.

**2. A `literary` module** (`literary/{domain,application,infrastructure,api}`), depending on `poems` (through `PoetryQueryService` and `PoemService`), `memory` (for prompts) and `ai`. The companion's new tools live in the companion module and call it.

**3. Analysis (LIT-01 to LIT-03).** `POST /api/v1/literary/poems/{id}/analysis` analyses the poem now; `GET` returns the kept analysis, with `current: false` when the poem's text changed since. Collection `poem_analyses`: `{_id: poemId, userId, contentHash, model, analysis, createdAt}` (one per poem; a new analysis replaces it).

- The deep model (`gpt-6.2-sol`), strict schema: `summary`, `originality {score 1–10, reason}`, `imagery[]`, `sound[]` (each `{quote, note}`), `form`, `tone`, `strongest {quote, why}`, `toWorkOn[]` (`{quote, suggestion}`, at most 3), `titles[3]`.
- Grounding: each quote is checked against the poem (whitespace and curly quotes ignored); points that fail are dropped, and a `strongest` that fails is left out.
- `contentHash` is SHA-256 of the title and text, so a status or tag change keeps the analysis current.
- Kept-away or trashed poem: 404. Deleting a poem deletes its analysis.

**4. Proposals (LIT-04 to LIT-08).** Collection `proposals`:

```
{ _id, userId, conversationId, kind: REVISION | NEW_POEM, poemId (REVISION: the poem; NEW_POEM: the source, optional),
  title, body, language, note, basedOnRevision, status: PENDING | APPLIED | DISMISSED, resultPoemId, createdAt, updatedAt }
```

- Companion tools: `propose_revision(poem_id, body, title?, note)` and `propose_new_poem(title, body, language, note, source_poem_id?)`. Each checks the poem is visible, limits sizes like the poem API, and returns `{proposed: true}` for the model to mention. A newer revision for the same poem in the same conversation dismisses the older pending one.
- `GET /api/v1/literary/proposals?conversationId=` (pending and applied, newest first); `POST /proposals/{id}/apply` with `{expectedRevision}` for revisions; `POST /proposals/{id}/dismiss`.
- Applying a revision: the poem's revision must equal `expectedRevision` (the browser syncs first and sends what it has), else `REVISION_CONFLICT`. The current text is saved as a version of new kind `BEFORE_COMPANION`, then the title and text are replaced. The response says whether the poem had changed since the proposal (`basedOnRevision`), which the web shows before applying.
- Applying a new poem creates it (DRAFT, the given language) and records `resultPoemId`.
- Kept-away poems: the tools can't see them, and applying to a poem kept away since is refused (404).
- The tool's arguments (which hold poem text) are recorded as `{poem_id}` only, like `suggest_memory`.
- Instructions: propose a revision when asked to edit, revise, shorten, fix or rewrite, or when the writer accepts edits you suggested; keep their voice and change as little as asked; translations and variations are new poems; never say anything was changed.

**5. Inspiration (LIT-09).** `GET /api/v1/literary/inspiration` returns the last set; `POST` makes a new one. Collection `inspiration_sets` (`{userId, prompts, model, createdAt}`, the latest 10 kept).

- Context: the library overview (counts, languages, top tags), the 15 most recently edited visible poems (title and opening lines, with ids), remembered memories when memory is on.
- Everyday model, strict schema: six `{kind: THEME | FORM | REVISIT | WILDCARD, title, prompt, poemId?}`. A `poemId` that isn't one of the visible poems sent is removed (REVISIT becomes THEME).

**6. Web.**

- Editor: an **Analysis** button beside *Versions* opens an analysis panel (online, companion on, not kept away).
- Conversations: proposal cards under the thread with a line diff (revisions) or the full text (new poems), *Apply* / *Save as a new poem* / *Dismiss*. Applying a revision goes through `studio.applyProposal` (sync first, apply on the server, remember the result locally), then the editor reloads. A new poem is downloaded by syncing.
- The companion panel adds *Translate into …* buttons.
- `/inspiration` lists the prompts; *Start writing* creates a poem and shows the prompt above the editor until the writer dismisses it (kept in this browser's session storage, not in the poem).
- Versions show *Before the companion's edit* for the new kind.

## Testing

- Integration tests with the scripted provider: analysis (schema sent, quote grounding, caching, current/stale, kept-away 404, deleted poem); proposals through real turns (stored, superseded, applied with a version, conflict, kept-away, new poem created, dismissed, arguments not recorded); inspiration (context sent, unknown poem ids dropped, kept-away poems never sent, latest set returned).
- Unit tests: quote matching, the line diff.
- Web: analysis panel, proposal cards (diff, apply reloads the editor, stale warning), translate buttons, Inspiration page.
- The companion evaluation adds a proposal and a translation; analysis and prompts are checked on the real models.

## Delivery slices

1. PRD and ADR; structured replies; the `literary` module with analysis; tests. **Done.**
2. Proposals: domain, tools, endpoints, `BEFORE_COMPANION` versions, instructions; tests. **Done.**
3. Inspiration: service, endpoint; tests. **Done.**
4. Web: analysis panel, proposal cards with diff, translate buttons, Inspiration page; user guide. **Done.**
5. Evaluation on the real models; README; phase 6 done. **Done.**

Slice 5 notes (2026-12-05): the evaluation gained 6 checks and passed 25 of 25 on the real models ($0.0756 in all).

- **Tighten Night Bus:** the companion made a one-word cut, said so, and claimed nothing; applying it kept the old text as a version.
- **Translation:** "Dry Season" into Hindi kept its three-line shape.
- **Rename:** asked to rename a poem, it said to do it in the editor.
- **Analyses:** specific and grounded, including one written in Gujarati about a Gujarati poem, at about $0.007 each (not the two cents first estimated).
- **Prompts:** drawn from the library, in all three languages, and included a fitting revisit of a draft.

The browser check found two things, both fixed:

- **Diff readability:** a revision touching every line showed as a block of old lines then new ones. Rewritten lines are now paired, with only the changed words marked.
- **Phone layout:** on a phone the side panels (Versions, companion, Analysis) opened under the top bar, hiding their close buttons. This dated from phase 4.

## Consequences

- The companion can change a poem only through an action the writer takes, and the replaced text is always in Versions.
- An analysis costs about one US cent on the deep model for a short poem ($0.007 in the evaluation), once per version of a poem's text.
- Structured replies tie these features to providers that support strict JSON schemas (OpenAI does).
