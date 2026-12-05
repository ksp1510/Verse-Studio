# Phase 9 PRD: Creative Insights

- Status: Accepted (the owner asked for phase 9 to be started and chose its scope, 2026-12-05)
- Technical design: [ADR 0010](../adr/0010-creative-insights.md)

## Why

Verse Studio holds years of the writer's work (written dates, versions, languages, tags, collections and now posts), but nothing shows it back to them. A writer wants to see their rhythm, what they keep returning to, how a collection is coming along, which posts reached people, and a gentle word when something has been left behind. Phase 9 turns the data already there into a page of insights.

## Decisions by the owner

- **Engagement is typed in.** Posted posts get likes, comments, saves and reach, copied by the writer from Instagram; Verse Studio still doesn't connect to Instagram.
- **Observations stay on the Insights page.** A short *Noticed* list is worked out from the writer's own data, with no model involved. A reflection from the companion is written only when asked. Nothing appears elsewhere; no notifications.

## Principles

1. **Your own numbers, kindly.** Insights inform; they don't grade. No scores, no "you should".
2. **Computed, not guessed.** Every number and observation comes from the writer's data; the model is used only for the reflection the writer asks for.
3. **Private by default.** Insights are computed on the writer's server; the reflection sends counts and titles only, never kept-away poems.

## Requirements

| ID | Requirement |
| --- | --- |
| INS-01 | **Engagement.** A posted post has optional likes, comments, saves and reach (whole numbers, 0 or more), with the date they were last updated. The post editor shows them for posted posts; the Publishing Manager shows likes beside posted posts. Changing engagement doesn't reopen the post. |
| INS-02 | **At a glance:** poems (by status: draft, revising, finished), words, languages, collections, posts posted, and days written this year. |
| INS-03 | **Activity:** a year of days, each shaded by how much was written or edited that day (poems written, poems last edited, versions saved); the current and longest streak of consecutive days. |
| INS-04 | **Poems by month** for the last 12 months (poems written and their words). |
| INS-05 | **When you write:** poems written by day of the week and part of the day (night, morning, afternoon, evening). |
| INS-06 | **Languages and themes:** poems and words per language; the most used tags, marking those rising (used more in the last 90 days than in the 90 before). |
| INS-07 | **Collections:** each collection's poems by status, words, and how many are finished. |
| INS-08 | **Publishing:** posts posted, by kind; with engagement, the best posts (by likes, comments and saves) and averages per language and kind of post. |
| INS-09 | **Timeline:** milestones: the first poem, every 50th, the first in each language, each collection started, the first post, the longest poem. |
| INS-10 | **Noticed:** up to five observations, the most relevant first, each with a link where it helps: a draft left untouched for months, the writer's usual time to write, a streak or a long gap, a theme that's rising, a collection close to finished, nothing planned to post in the next week or posts due, a post that did unusually well, posts missing their engagement. |
| INS-11 | **Reflection:** *Ask the companion about this month* writes a short, warm reflection (a few sentences) on the last 30 days from the insights, in English, without judging. It isn't stored. Not available with the companion off. |
| INS-12 | Days, months and times of day are counted in the writer's time zone (the browser's). Poems in the trash don't count. Insights need a connection. |

## Out of scope

- Reading engagement from Instagram automatically.
- Notifications, emails, or observations outside the Insights page.
- Comparing the writer with others; goals and targets.
- Exporting insights.

## Exit criterion

The writer can open Creative Insights and see, for all their work in three languages, when and how much they write, what they write about, how their collections and posts are doing, and a few things worth noticing, and can ask the companion to reflect on their month.
