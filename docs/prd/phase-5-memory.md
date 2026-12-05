# Phase 5 PRD: Memory

- Status: Accepted (the owner asked for it to be prepared and built, 2026-12-05)
- Technical design: [ADR 0006](../adr/0006-memory.md)

## Why

After phase 4 the companion answers from the writer's real poems, but every conversation starts from nothing. It doesn't know that the writer wants blunt feedback, is putting together a monsoon chapbook, or writes in Gujarati and English. It can only find poems by their exact words, so "my poems about trust" misses a poem about a door left unlocked.

Phase 5 gives the companion a memory the writer controls, and lets it find poems by what they mean.

## Principles

1. **The writer decides what is remembered.** The companion can suggest a memory; nothing is kept until the writer accepts it. The writer can see, change and delete every memory, or switch memory off.
2. **Memory is about the writer, not read into the poems.** The companion never stores conclusions about the writer's life drawn from their poems (a poem's speaker is not the writer).
3. **Private stays private.** A poem kept away from the companion is never sent for meaning search, never matched and never suggested as a memory.
4. **Nothing hidden.** The Memory page shows everything the companion knows, and the cost appears in the existing monthly usage.

## Requirements

| ID | Requirement |
| --- | --- |
| MEM-01 | **Memories.** A memory is one short statement (up to 300 characters) of one of four kinds: *About me* (who the writer is, languages, background they choose to share), *Preferences* (how they like feedback, forms they like or avoid), *Projects* (what they're working on, goals) and *Style* (recurring images, forms or themes the writer recognises in their work). Up to 200 remembered at once. |
| MEM-02 | **The Memory page** (Settings → Memory) lists remembered memories by kind. The writer can add, edit and delete them. |
| MEM-03 | **Suggestions.** In a conversation, when the writer says something lasting about themselves, their preferences or their projects, the companion may suggest remembering it. The suggestion appears under its reply with *Remember* and *Dismiss*, and also on the Memory page. Only what the writer accepts is used. A dismissed suggestion is not suggested again. At most one suggestion per reply. |
| MEM-04 | **Using memories.** Every remembered memory is part of what the companion knows in each conversation, wherever it was started. It uses them naturally (it doesn't recite them) and they never override what the writer says now. |
| MEM-05 | **Memory switch.** *Use memories* on the Memory page. Off: memories are kept but not sent to the companion, and it makes no suggestions. |
| MEM-06 | **Finding by meaning.** The companion can find poems by what they're about ("poems about trust", "anything like this one about leaving home"), across languages, as well as by exact words. *Which of my poems is this closest to?* works from a poem. |
| MEM-07 | **Understanding status.** The Memory page shows how many poems the companion can search by meaning, and how many are waiting (new or edited poems are picked up within about a minute). |
| MEM-08 | **Forget everything.** One action (with a confirmation) deletes every memory and suggestion, and everything stored for meaning search. Meaning search is rebuilt from the poems themselves while the companion is on; switching the companion off stops it. |
| MEM-09 | **Keep away from the companion** (delivered in phase 4): kept-away and trashed poems are never sent for meaning search, and anything stored for them is deleted. |
| MEM-10 | **Export.** The writer can download their memories as a file. |
| MEM-11 | **Cost.** Meaning search uses OpenAI's embedding model. Its cost counts against the monthly budget and shows in the usage on the Preferences page. Understanding a whole library of a few hundred poems costs well under one cent. |

## Out of scope (later phases)

- Searching the Poetry Library by meaning (the library keeps word search; phase 6 or later).
- Remembering whole past conversations or summaries of them.
- Memories the companion stores without the writer's approval.
- Literary analysis, suggestions and proactive behaviour (phases 6 and 9).

## Exit criterion

The companion remembers what the writer approved across conversations and finds poems by meaning; the writer can see, change and delete everything it remembers.
