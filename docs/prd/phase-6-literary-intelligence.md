# Phase 6 PRD: Literary intelligence and Inspiration

- Status: Accepted (the owner asked for phase 6 to be started, 2026-12-05)
- Technical design: [ADR 0007](../adr/0007-literary-intelligence.md)

## Why

After phase 5 the companion knows the writer's library and what they've asked it to remember, but it can only *talk* about poems. To get a revision, the writer copies lines out of a reply by hand. Feedback comes in whatever shape the conversation takes, and the *Inspiration* page is empty.

Phase 6 lets the companion work on poems with the writer, always as a proposal the writer accepts, and gives them prompts drawn from their own work.

## Principles

1. **The writer's words are theirs.** The companion never changes a poem by itself. It proposes; the writer sees exactly what would change and decides. Whatever is replaced is kept in Versions.
2. **Grounded.** Analysis quotes the poem exactly; anything it can't quote is left out.
3. **Private stays private.** A poem kept away from the companion can't be analysed, revised or used for prompts.
4. **Worth the cost.** An analysis is kept until the poem changes, so looking at it again is free.

## Requirements

| ID | Requirement |
| --- | --- |
| LIT-01 | **Analysis.** From the poem editor, *Analysis* gives a structured reading of the poem: what it does (two or three sentences); an originality score out of 10 with the reason; imagery, sound and form, each tied to quoted lines; tone; the strongest line and why; up to three light-touch things to work on; three title ideas. |
| LIT-02 | Every quote in an analysis is an exact quote from the poem; points whose quote isn't in the poem are dropped. |
| LIT-03 | An analysis is kept with the poem. Opening it again shows it at no cost; once the poem's text changes, it says so and offers *Analyse again*. |
| LIT-04 | **Proposed revisions.** When the writer asks the companion to edit, revise, shorten or fix a poem, it proposes the whole revised poem. The proposal appears in the conversation with the changes marked line by line, a note on what changed, and *Apply* and *Dismiss*. |
| LIT-05 | *Apply* replaces the poem's title and text with the proposal and keeps the text it replaced as a version (*Before the companion's edit*). If the writer has edited the poem since the proposal was made, Apply says so first. Applied from the editor's panel, the editor shows the new text at once. |
| LIT-06 | **New poems from the companion.** Translations (English, Gujarati, Hindi) and variations are proposed as *new* poems, never as replacements. *Save as a new poem* creates it in the library (marked as a draft, in the right language) and links to it. |
| LIT-07 | The companion never says it changed or created anything; it says it has proposed something for the writer to apply. |
| LIT-08 | **Translate** buttons in the poem's companion panel: *Translate into English*, *Gujarati*, *Hindi* (the poem's own language is left out). |
| LIT-09 | **Inspiration page.** Six writing prompts drawn from the writer's own work (their themes, languages, recent poems and memories): a mix of themes to explore, forms to try, an old draft to revisit (linked) and one wildcard. *New prompts* makes a fresh set; the last set is kept. *Start writing* opens a new poem with the prompt shown above it. |
| LIT-10 | Analysis, proposals and prompts need the companion switched on and a connection; they count against the monthly budget like conversations. |

## Out of scope

- Applying only part of a proposal (the writer can apply it and edit, or copy lines).
- Analysing a whole collection in structured form (the conversation already reviews collections).
- Prompts on a schedule, notifications, or proactive suggestions (phase 9).

## Exit criterion

The writer can get a grounded analysis of a poem, apply a revision or translation the companion proposed (with the old text kept), and start a new poem from a prompt drawn from their own work.
