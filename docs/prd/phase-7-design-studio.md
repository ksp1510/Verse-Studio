# Phase 7 PRD: Design Studio

- Status: Accepted (the owner asked for phase 7 to be started, 2026-12-05)
- Technical design: [ADR 0008](../adr/0008-design-studio.md)

## Why

Poems get shared as images: a few lines set beautifully, sized for a feed or a story. Today the writer copies text into another app, retypes it, and fights with fonts that can't set Gujarati or Hindi. Phase 7 turns a poem into a designed image inside Verse Studio, in the writer's own colours and signature, ready to post (publishing itself is phase 8).

## Principles

1. **The poem leads.** Designs are typographic: the words, set well. No stock photos or clutter.
2. **Every script looks right.** English, Gujarati and Hindi are set with fonts that have them, the same on every device.
3. **What you see is what you download.** The preview and the exported image are drawn by the same code.
4. **The writer's look.** A brand kit (signature and colours) applies to every design.

## Requirements

| ID | Requirement |
| --- | --- |
| DES-01 | **Designs.** A design belongs to one poem and has a name. The Design Studio page lists designs, newest first, with their poem and format; *New design* starts one from a poem chosen from the library. From the poem editor, *Design an image* starts one for that poem. Designs can be renamed, duplicated and deleted. |
| DES-02 | **Formats:** Square (1080 × 1080), Portrait (1080 × 1350), Story (1080 × 1920) and Landscape (1600 × 900). |
| DES-03 | **Templates** set every style at once and can be adjusted after: Paper, Minimal, Night, Bold, Frame, Dusk. |
| DES-04 | **Style controls:** font (Serif, Sans, Display, Hand), text size, line spacing, alignment (left or centre), background (one colour or a two-colour gradient), text colour, accent colour, frame (none, line, double), show the title, show the signature. A warning appears when text and background contrast is too low to read (below 4.5 : 1). |
| DES-05 | **Which lines.** The whole poem, or chosen lines: the writer ticks lines; a gap between chosen lines becomes a stanza break. The design follows edits to the poem when it uses the whole poem. |
| DES-06 | **Fitting.** Text is sized to fit: lines too wide are made smaller, down to a minimum, then wrapped with an indent. If the text still doesn't fit, the editor says so and suggests fewer lines or a taller format. |
| DES-07 | **Download** the design as a PNG at full size. |
| DES-08 | **Brand kit** on the Design Studio page: a signature (e.g. "— Kishan" or a handle) and up to six colours offered in every colour picker; a default font and template for new designs. |
| DES-09 | **Suggest a design.** The companion chooses the lines that stand best alone (2 to 8 consecutive lines), a template, font and colours suited to the poem's mood, and says why in a sentence. The writer sees it applied and can change anything. Not offered for poems kept away from the companion. |
| DES-10 | Designs are saved as the writer works and need a connection; the poem's text comes from this browser's copy, so a design shows the latest text. |

## Out of scope

- Photos or uploaded images as backgrounds; illustrations; animation and video.
- Carousels (several images from one poem) and batch export.
- Posting to social networks (phase 8).

## Exit criterion

The writer can turn any poem, in any of their three languages, into a designed image in their own colours and signature, and download it at full size.
