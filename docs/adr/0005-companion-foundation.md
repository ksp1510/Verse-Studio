# ADR 0005: Companion foundation (phase 4)

- Status: Accepted (owner approved 2026-12-05)
- Date: 2026-12-05

## Context

Phase 4 (TDD §12, tasks AI-01 to AI-11) adds the creative companion: a conversation that can answer questions using the writer's actual poems and collections. Exit criterion: *the companion can answer questions using actual poem and collection information.*

The governing requirements:

- **TDD §1.4, §6:** a provider abstraction with an OpenAI adapter; a central orchestrator; the AI never touches MongoDB, only application services through controlled tools; model routing with configurable model names; usage tracking and budget limits; streaming.
- **TDD §4.8–4.9, §8.5:** `conversations` and `conversation_messages` (messages not embedded in the conversation); `/api/v1/companion/...` endpoints; responses carry `references`.
- **TDD §9.2, PRD §15.2:** Companion Home (greeting, input, suggested prompts, current project, recent poems, recent conversations), not an analytics dashboard.
- **PRD §4.1, §4.4, §25:** thoughtful, honest, not sycophantic; never assume a poem is autobiographical; knows the current poem or collection when opened from it; the writer owns their work; AI never changes it silently; the companion never claims an action it didn't take.
- **TDD §13.4, PRD §5.4, §21.3:** a poem excluded from AI must never appear in a companion response.

Owner decision (2026-12-05): **OpenAI** is the provider, as planned.

Already in place: owner-scoped poem and collection services, text search (`PoemSearch`), events, the audit log, the API envelope, and the offline local copy in the browser.

What is deliberately *not* in phase 4: structured and semantic memory, embeddings (phase 5); literary analysis, edits, translation, prompts (phase 6); suggestions and proactive behaviour (phase 9); any tool that changes the writer's work. Where the PRD's own roadmap puts "basic structured memory" next to the companion, this follows the TDD order: memory is phase 5.

## Decision

**1. Provider abstraction (AI-01, AI-02).** A new `ai` module owns:

```java
public interface AiProvider {
    AiTurn respond(AiRequest request, AiStreamListener listener); // text deltas streamed; tool calls returned
}
```

`AiRequest` holds the model, instructions, input items (messages, tool calls, tool results), tool definitions and a token limit. `AiTurn` returns the final text, any tool calls, and token usage (input, cached input, output). The only implementation is `OpenAiProvider`, on the official Java SDK (`com.openai:openai-java`, current 4.x), using the **Responses API** with function tools and streaming. Embeddings and images get their own interfaces in later phases.

- Requests send `store: false`: OpenAI doesn't keep responses for later retrieval; our database is the only conversation history. (OpenAI's API data policy applies; per its terms, API data isn't used for training by default.)
- The API key is `VERSE_OPENAI_API_KEY`, in the server environment only (`apps/api/.env` locally, a secrets manager in production). Never in the repository or the browser.
- Timeouts and the SDK's retries are configured; a provider failure becomes `AI_UNAVAILABLE` (503) and never affects writing (PRD §21.1).
- With no key configured, the companion is switched off and says so; the rest of the app is unaffected.

**2. Model routing (AI-09), configured, not hard-coded.** Two tiers in `application.yml`, overridable by environment:

| Tier | Used for (phase 4) | Setting |
| --- | --- | --- |
| `everyday` | Conversation turns, conversation titles | `verse.ai.models.everyday` |
| `deep` | When the writer asks for a whole-collection review, or ticks *Think harder* | `verse.ai.models.deep` |

The default model names are chosen when slice 1 lands, from OpenAI's official model list and pricing (third-party price lists disagree), and recorded in the README. The router picks the tier; nothing else names a model.

**3. Conversations (AI-03, AI-04).** Two collections, per TDD §4.8–4.9:

- `conversations`: `userId`, `title` (made from the first exchange by the everyday model), `context` (`{type: NONE|POEM|COLLECTION, referenceId}`), `updatedAt`, `messageCount`. Index `userId + updatedAt`.
- `conversation_messages`: `conversationId`, `userId`, `role` (`USER`/`ASSISTANT`), `content`, `references` (poems and collections the assistant looked at), `toolCalls` (name, arguments, result summary; not the full poem text), `model`, `createdAt`. Index `conversationId + createdAt`.

Endpoints (under `/api/v1/companion`):

| Method | Path | |
| --- | --- | --- |
| POST | `/conversations` | Start one (optional `context`) |
| GET | `/conversations` | List, newest first, paged |
| GET | `/conversations/{id}` | One, with its messages |
| PATCH | `/conversations/{id}` | Rename, change context |
| DELETE | `/conversations/{id}` | Delete it and its messages (PRD §5.4: clear history) |
| POST | `/conversations/{id}/messages` | Send a message; the reply streams back (decision 6) |
| GET | `/usage` | This month's usage and budget |

Message requests carry a `clientMessageId` so a retried send can't produce two replies.

**4. The orchestrator and context assembly (AI-06).** `CompanionOrchestrator` handles one turn:

1. Check the companion is on, the budget isn't spent, and the conversation is the writer's.
2. **Assemble context** (`ContextAssembler`), in a fixed order so OpenAI's automatic prompt caching can reuse the prefix:
   - *Instructions:* the companion's identity and rules (PRD §4.1, §25), written once in `companion-instructions.md` and versioned with the code. Among the rules: answer from the writer's work by looking it up with tools, never from guesses; say when something isn't found; never assume a poem is about the writer's life; be honest rather than flattering; don't rewrite poems unless asked, and say any rewrite is a suggestion; reply in the writer's language (English, Gujarati, Hindi); never claim to have changed anything (phase 4 can't).
   - *Writer facts:* name, writing languages, library size, collection names (small, stable).
   - *Current context:* when the conversation is about a poem or collection, its full text or structure, unless excluded.
   - *History:* earlier messages, newest kept, trimmed to a token budget (older turns dropped first; a long conversation doesn't grow the cost of every turn without limit).
3. **Run the model** with the tools below; when it calls tools, run them and send the results back; at most 6 tool rounds per turn.
4. **Save** the user message, the reply, references and usage.

**5. Read-only tools (AI-07, AI-08).** In a `ToolRegistry`. Each one validates its arguments, is scoped to the owner, applies the AI exclusion (decision 7), and returns compact JSON:

| Tool | Returns |
| --- | --- |
| `search_poems(query?, status?, tag?, language?, collectionId?, sort?, limit≤20)` | Summaries: id, title, status, tags, dates, first lines. Uses the existing text search (semantic search arrives in phase 5). |
| `get_poem(id)` | Title, full text, status, language, tags, dates, the collections it's in |
| `list_collections()` | Id, title, description, poem count |
| `get_collection(id)` | Sections, poem ids and titles in order, description |
| `recent_poems(limit≤20)` | Most recently edited poems, summarised |
| `library_overview()` | Counts by status, language and tag; date range |

They call the poems and collections modules through new query interfaces (`PoetryQueryService`, `CollectionQueryService`, per TDD §3.3), never repositories. There are no write tools in phase 4: the approval workflow (TDD §6.6) arrives with the first tool that changes something. Replies list the poems and collections the tools returned as `references`, which the UI shows as links ("Looked at: *Monsoon*, *Second Collection*").

**6. Streaming (AI-10).** `POST .../messages` answers with **Server-Sent Events**: `delta` (text), `tool` (e.g. "Searching your poems for *rain*…"), `done` (message id, references, usage) and `error`. The browser reads the stream with `fetch` (EventSource can't POST). It goes through the existing Next.js `/api` rewrite; slice 2 verifies that the rewrite doesn't buffer the stream and, if it does, adds a small streaming route handler for this one path. If the stream breaks, the reply is still saved and the conversation reloads it.

**7. The writer controls what the companion sees.** Because phase 4 is the first time poems leave the server:

- **Per poem: "Keep away from the companion"** (`aiExcluded`, TDD §4.3 `privacy.aiRetrievalAllowed`). Excluded poems are invisible to every tool, are never sent as context, and don't appear in references; a collection lists them only as *(private poem)*. It's a poem field like tags: editable offline, synced. Pulled forward from phase 5 (MEM-09) because it has to exist before the first poem is sent.
- **Companion on/off** in Settings (the user `preferences.aiAssistance` in TDD §4.2). Off: nothing is sent anywhere.
- The guide says plainly what is sent to OpenAI and when.

**8. Usage and budget (AI-11).** Every model call writes an `ai_interactions` record: conversation, tier, model, input/cached/output tokens, estimated cost, duration, outcome. **No prompt or reply text** (that is in the conversation, which the writer can delete), like the audit log. Prices per model are configuration (`verse.ai.prices`). A **monthly budget** (`verse.ai.monthly-budget-usd`, default 10) is checked before each turn; once spent, the companion stops with `AI_BUDGET_REACHED` until next month or the setting is raised. Settings show this month's spend and turns.

**9. Web (AI-05).**

- **Companion Home at `/`** (replaces the placeholder): greeting; the message box; four suggested starters ("What have I been writing about lately?", "Review my latest collection", "Find my poems about rain", "Which drafts have I left unfinished?"); *Recent work* (recently edited poems, the most recently edited collection, from the local copy, so it shows offline too); *Recent conversations*.
- **Conversation view** at `/companion/<id>`: messages, streaming reply with a "looking things up" line during tool calls, reference links, *Think harder* toggle, a context chip ("About: *Monsoon*", changeable), rename and delete.
- **Ask the companion** from the poem editor and the collection editor: opens a side panel with a conversation about that poem or collection (PRD §4.4). The panel is collapsible (TDD §9.3).
- Sidebar: *Companion* group gets *Home* and *Conversations* (TDD §9.1).
- **Online only:** offline, the message box is disabled with *Needs a connection*; recent work still shows. Conversations aren't part of the offline copy.
- Assistant text is rendered as plain paragraphs and lists (a small, safe Markdown subset, no HTML).
- **Settings → Preferences** (`/settings`) is where the companion's on/off switch and usage go (slice 4). Added at the owner's request (2026-12-05) ahead of that: **Appearance themes**: *Match my device* (default), Paper, Linen, Sage, Sepia, Ink, Midnight. Kept per device in `localStorage` and applied by a tiny head script before the first paint; every theme meets WCAG AA for text.

**10. Errors.** New codes: `AI_DISABLED` (403: companion off or no key), `AI_UNAVAILABLE` (503: provider down or timed out; "your work is safe, try again"), `AI_BUDGET_REACHED` (429). A failed turn keeps the writer's message so it can be retried.

## Testing

- **Unit and integration tests** use a scripted `FakeAiProvider` (text, tool calls, failures), so the suite never calls OpenAI or needs a key: tool loop, round limit, history trimming, references, budget, exclusion (an excluded poem can't reach the provider by any path, which is checked on the exact request sent), SSE events, idempotent sends.
- **The OpenAI adapter** is tested against a local mock HTTP server with recorded Responses API payloads (streaming text, function calls, errors).
- **A live check** (`-Dverse.ai.live=true` with a key, skipped otherwise) runs one real turn with a tool call.
- **A small evaluation set** (TDD §13.3), run by hand with the key against a seeded test library: questions whose answers are known (titles, counts, "which poems mention rain"), checked for grounding, no invented poems, exclusion respected, and cost per turn. Results go in the slice 5 notes.

## Delivery slices

1. API: `ai` module, provider interface, OpenAI adapter, model tiers, usage records and budget, `FakeAiProvider`. **Done.** Defaults: `gpt-6.1-terra` (low effort) everyday, `gpt-6.2-sol` (medium) deep, prices from OpenAI's pricing page. Verified live: a tool call, the result sent back, a streamed answer, on both models; the adapter tests replay real recorded streams.
2. API: conversations and messages, query interfaces, tools, context assembler, orchestrator, SSE endpoint, `aiExcluded` on poems (and in sync), companion on/off. **Done.** Notes:
   - Streaming through the Next.js rewrite was buffered by its gzip compression, not the rewrite. The API marks the event stream `Cache-Control: no-transform`, which the compressor respects, so no route handler was needed. Verified with a real OpenAI turn through a production build: events arrive as written.
   - The companion switch is stored by the companion module (`companion_settings`), not on the user account, to keep module boundaries.
   - A deep-tier review is chosen when the writer asks to review/critique/assess a collection, manuscript or book, or one is the conversation's context.
   - Tool calls with bad arguments, unknown tools or invalid JSON are answered to the model as `{"error": …}` so it can recover; the writer never sees them.
3. Web: Companion Home, conversation view with streaming, conversation list, sidebar. **Done.** Notes:
   - The stream is read with `fetch` and a small Server-Sent Events parser (events may split across chunks). If the connection drops mid-reply, the server still finishes and saves it; the page reloads the conversation after a few seconds and shows it.
   - A failed turn shows *Try again*, which resends with the same `clientMessageId`, so the server never answers twice.
   - A message typed on Home creates the conversation, then the conversation page sends it (handed over in memory across the client-side navigation).
   - Replies render a safe Markdown subset (paragraphs with their line breaks, lists, quotes, bold, italics, code) as React elements, never HTML.
   - Home's *Recent work* syncs on open, like opening a poem, so poems written on another device show straight away.
   - The service worker keeps `/`, `/companion` and one shared conversation page, so they open offline (recent work shows, the message box says *Needs a connection*).
   - Verified with a real OpenAI turn through a production build: lookup lines, a reply streamed in pieces, a generated title, and the private test poem never surfaced, even when asked about "secrets or diaries".
4. Web: *Ask the companion* panel in the poem and collection editors; *Keep away from the companion* switch; Settings (on/off, usage). **Done.** Notes:
   - The panel reopens the latest conversation about the item: the list endpoint takes `about=<id>` (indexed on `userId, context.referenceId, updatedAt`).
   - Before every message the panel flushes the editor and syncs it (`studio.onServer`), so the companion reads the text on screen. An item made offline gets its server id this way on the first question.
   - `aiExcluded` is part of the web's poem draft: saved locally, queued, sent with create and update. A local copy saved before the field existed has none, and the server leaves the value unchanged for it, as for older clients. A draft without it keeps the stored value.
   - The panel and *Versions* (or *Add poems* in a collection) share one side slot; ticking *Keep away* closes the panel.
   - The library marks kept-away poems *Private*.
   - Verified with a real OpenAI turn: an edit typed a second before asking was quoted back exactly; *Keep away* reached the server; Settings showed the month's spend; switching off greyed out Home.
5. Live check and evaluation with a real key, guide update, README. **Done.** Notes:
   - The evaluation is a script, [`tools/companion-eval`](../../tools/companion-eval/README.md), so it can be rerun after any change to instructions, tools or models. It seeds a known library (11 poems in English, Gujarati and Hindi, plus one kept away and also placed in a collection; two collections) into an empty account, refusing any account that already has data, and asks 12 questions through the real API.
   - Final run (2026-12-05): **12/12**. Quotes exact, no invented poems, the private poem's contents in no reply, the rename refused, the follow-up answered from history. The review used the deep model; every other turn the everyday one. Average **$0.0026 per turn**, first text after 2–7 s; the collection review cost $0.0155 (9 s).
   - Found and fixed by the evaluation: asked for the private poem by title, the companion said it "couldn't find" it and suggested another title, which could send the writer looking for a poem that exists. The instructions now say that a poem asked for by title may be one they've kept away (the writer knows which those are, so this reveals nothing), but not for theme searches, where it first over-applied.
   - Also found: the first checker missed correct answers because the model writes curly apostrophes; it compares them as straight ones.
   - A flaky integration test from slice 2 (failed about half the time in full runs) was fixed: it read the stream as soon as `event:done` appeared, sometimes before that event's data had arrived. It now waits for the event's closing blank line, as the browser and the evaluation do; 8 runs in a row passed.

## Consequences

- Poems and collection details the writer asks about are sent to OpenAI. Exclusion and the off switch are the writer's controls, and the guide says so.
- Cost is bounded by the budget and visible in Settings; the tier split keeps everyday turns on the cheaper model.
- Text search limits questions like "poems about trust" to word matches until phase 5 adds semantic search; the instructions tell the companion to search with several words and say when nothing matches.
- The tool registry, approval levels and query interfaces are the base that phases 5–9 extend (memory tools, analysis, drafts that need approval).
