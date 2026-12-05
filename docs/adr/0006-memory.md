# ADR 0006: Memory and meaning search (phase 5)

- Status: Accepted (the owner asked for phase 5 to be prepared and built, 2026-12-05)
- Date: 2026-12-05
- Requirements: [Phase 5 PRD](../prd/phase-5-memory.md) (MEM-01 to MEM-11)

## Context

Phase 4 ([ADR 0005](0005-companion-foundation.md)) built the companion: an orchestrator, read-only tools through owner-scoped query services, a budgeted `AiGateway`, and the per-poem *Keep away from the companion* switch. It deliberately left out memory and embeddings.

Phase 5 adds two things the writer controls: **memories** (short approved statements the companion knows in every conversation) and **meaning search** (embeddings of poems, so the companion can find them by what they're about).

Constraints carried over: the AI never touches MongoDB directly, only application services; kept-away and trashed poems never reach the provider; every model call goes through `AiGateway` (on/off, budget, usage); provider failures never affect writing; one writer per deployment today, but everything is scoped by `userId`.

The local and production database is MongoDB Community 7/8, without Atlas Vector Search.

## Decision

**1. A `memory` module.** `memory/domain`, `memory/application`, `memory/infrastructure`, `memory/api`, like the other modules. The companion depends on it through `MemoryService` (memories) and `SemanticSearch` (meaning search); the memory module depends on `poems` only through `PoetryQueryService` and the poem events.

**2. Memories (MEM-01 to MEM-05).** Collection `memories`:

```
{ _id, userId, kind: ABOUT_ME | PREFERENCE | PROJECT | STYLE, text (1–300 chars),
  status: ACTIVE | SUGGESTED | DISMISSED, source: WRITER | COMPANION,
  conversationId?, createdAt, updatedAt }
index { userId: 1, status: 1, updatedAt: -1 }
```

- At most 200 ACTIVE per writer (`MEMORY_LIMIT_REACHED`, 409).
- A suggestion is a SUGGESTED memory with the conversation it came from. Accepting makes it ACTIVE (the writer may edit the text first). Dismissing makes it DISMISSED: kept only so the same text (case and spacing ignored) isn't suggested again; never shown or sent.
- Deleting an ACTIVE memory removes it. *Forget everything* deletes all of the writer's memories (every status) and all poem embeddings.
- Each create, accept, edit, delete and forget-all is in the audit log (ids and kinds, never text).
- The switch *Use memories* is the memory module's own `memory_settings` record (no record means on), so the memory module doesn't depend on the companion.

**3. API.** Under `/api/v1/memory`, the usual envelope and CSRF:

| Method and path | |
| --- | --- |
| `GET /memories?status=ACTIVE\|SUGGESTED&conversationId=` | List (newest first). |
| `POST /memories` `{kind, text}` | The writer adds one (ACTIVE, WRITER). |
| `PATCH /memories/{id}` `{kind?, text?, accept?}` | Edit; `accept: true` turns a suggestion into a memory. |
| `DELETE /memories/{id}` | Delete a memory; for a suggestion, dismiss it. |
| `DELETE /memories?confirm=FORGET_EVERYTHING` | Forget everything. |
| `GET /memories/export` | Download `verse-studio-memories.json`. |
| `GET /status` | `{memoryEnabled, remembered, suggested, limit, index: {searchable, waiting, model, available}}` |
| `PUT /settings` `{memoryEnabled}` | The switch. |

**4. The companion uses memories (MEM-04).** When memory is on, `ContextAssembler` adds a section after the library facts and before the current poem or collection:

```
# What the writer has asked you to remember
- [Preferences] Wants blunt feedback on line breaks.
- [Projects] Putting together a monsoon chapbook for spring.
```

ACTIVE only, grouped by kind, newest first, capped at 8,000 characters. It changes rarely, so the prompt cache still reuses the start. New instructions say: use these naturally; don't recite them; what the writer says now wins; never mention memory ids.

**5. Suggestions (MEM-03).** A new tool `suggest_memory(kind, text)`, offered only while memory is on. It stores a SUGGESTED memory for this conversation and returns `{suggested: true}`, or `{suggested: false, reason}` when the same text is already remembered, suggested or dismissed, or 3 are already waiting in this conversation. Instructions: suggest only something lasting that the writer *said* about themselves, their preferences or their projects; never conclusions from their poems; nothing sensitive (health, relationships, beliefs) unless the writer asks for it to be remembered; at most one per reply; mention it in one short sentence.

Tools gain a `ToolContext(userId, conversationId)`; existing tools keep their `(userId, args)` method.

The web shows the conversation's waiting suggestions under the thread (`GET /memories?status=SUGGESTED&conversationId=`), refreshed after each reply, with *Remember*, *Edit* and *Dismiss*.

**6. Embeddings (MEM-06, MEM-11).** In the `ai` module, beside `AiProvider`:

```java
public interface EmbeddingProvider {
    Embeddings embed(String model, int dimensions, List<String> inputs); // vectors + input tokens
}
```

`OpenAiProvider` implements it with the Embeddings API. `AiGateway.embed(call, inputs)` does the same availability and budget checks as replies and records usage (purposes `EMBEDDING_INDEX`, `EMBEDDING_QUERY`). Configuration `verse.ai.embeddings`: model `text-embedding-3-small`, 512 dimensions (OpenAI shortens the vector; plenty for a personal library, and a third of the storage), priced at $0.02 per million input tokens.

**7. Storage and search: in the application, not a vector database.** Collection `poem_embeddings`:

```
{ _id: poemId, userId, model, dimensions, contentHash, vector: [512 numbers], updatedAt }
```

The text embedded is the title, the tags and the poem (cut at 24,000 characters); `contentHash` is SHA-256 of that text with the model and dimensions, so an unchanged poem isn't embedded again and a model change re-embeds everything.

Search is exact cosine similarity over the writer's vectors, held in memory per writer and reloaded after the index changes. A library of 5,000 poems is 10 MB and one search is a few milliseconds. No vector index, no extra service, and it works on MongoDB Community. **Revisit** above ~50,000 poems per writer, or with many writers: Atlas Vector Search (or MongoDB 8.2's community vector search) behind the same `SemanticSearch` interface.

Every result is then read through `PoetryQueryService`, so a poem kept away or trashed since it was embedded can't be returned even before the index catches up.

**8. Keeping the index current (MEM-07, MEM-09).** `SemanticIndexer`:

- Every 60 seconds, for each writer with the companion on and AI available: compare visible poems with stored embeddings; embed new or changed ones (batches of 64, at most 500 per run); delete embeddings of poems now kept away, trashed or deleted.
- Before a meaning search, the same step runs for that writer, capped at 64 poems, so a poem written a moment ago can be found.
- `PoemDeletedEvent` deletes the poem's embedding at once.
- Out of budget or provider down: it stops and tries next time; nothing else is affected.

Status for the Memory page: `searchable` (embedded and visible), `waiting` (visible, not yet embedded or changed).

**9. Meaning tools.**

- `find_poems_by_meaning(about, limit ≤ 10)`: embeds `about`, returns the closest poems above a similarity floor (0.20) with `match: "strong" | "related"`.
- `similar_poems(poem_id, limit ≤ 10)`: uses the poem's stored vector.
- `search_poems` keeps exact words. The instructions say: words for titles, lines and names; meaning for themes and moods; try both when unsure.

**10. Web.** Settings → Memory (`/settings/memory`), online only (it says so offline): the switch, suggestions waiting, memories by kind with add, edit and delete, the understanding status, export, and *Forget everything*. In conversations: suggestion cards under the latest reply. React Query keys under `memoryKeys`.

## Testing

- Integration tests (real MongoDB, scripted AI): memory CRUD, limits, ownership, dismiss and dedup, forget everything, export, settings; the context section on and off; `suggest_memory` through a real turn; the indexer with a fake embedding provider (new, changed, kept away, trashed, deleted, budget reached); meaning tools never returning a kept-away poem even with a stale vector.
- Unit tests: cosine ranking, content hash, the memory section's cap.
- Web: the Memory page, suggestion cards.
- The companion evaluation (`tools/companion-eval`) gains meaning and memory questions, run against the real models.

## Delivery slices

1. This ADR and the PRD; the memory module: domain, service, API, settings, audit; integration tests. **Done.**
2. Memories in the companion: context section, `ToolContext`, `suggest_memory`, instructions; tests. **Done.**
3. Embeddings: provider, gateway, `poem_embeddings`, indexer, `SemanticSearch`, the two meaning tools, status; tests. **Done.**
4. Web: Memory page and suggestion cards; user guide. **Done.**
5. Evaluation with the real models; README and roadmap; phase 5 Done. **Done.**

Slice 5 notes (2026-12-05): the evaluation gained 7 questions and passed 19 of 19 on the real models at about $0.0028 a turn. Meaning search found the Hindi poem from "the smell of the earth after rain" (none of its words), and `similar_poems` picked a fitting neighbour. Told "I'm a retired schoolteacher and want blunt feedback", the companion made one suggestion, said it had suggested it, and stored nothing until it was accepted in the Memory page. It answered from a memory without looking anything up. Embedding the 11-poem library cost under $0.0001.

## Consequences

- The companion carries the writer's approved memories into every conversation; nothing is remembered without approval.
- Meaning search costs fractions of a cent and runs without new infrastructure; it has a known ceiling (§7).
- Poem text (not kept-away poems) is sent to OpenAI's embedding endpoint, under the same API data terms as replies.
- Memories are server-only: the Memory page and suggestions need a connection, like the companion.
