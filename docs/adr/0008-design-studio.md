# ADR 0008: Design Studio (phase 7)

- Status: Accepted (the owner asked for phase 7 to be started, 2026-12-05)
- Date: 2026-12-05
- Requirements: [Phase 7 PRD](../prd/phase-7-design-studio.md) (DES-01 to DES-10)

## Context

The writer works in English, Gujarati and Hindi. Gujarati and Devanagari need complex text shaping (conjuncts, vowel signs). The app's fonts so far are system fonts, which differ by device and may lack Indic glyphs. The companion can already return structured replies (ADR 0007 §1).

## Decision

**1. Render in the browser, on a canvas.** A pure layout function computes lines, positions and font size from the design, the text and a `measure(text, font)` callback; a renderer draws the layout on a `CanvasRenderingContext2D`. Browsers shape Indic scripts correctly in canvas text. The editor's preview draws to an on-screen canvas (scaled down); *Download* draws the same layout to an off-screen canvas at full size and saves a PNG. Server-side rendering (Java2D) was rejected: its Indic shaping is unreliable, and it would need the fonts and a second renderer.

**2. Bundled fonts.** Four families, each with Gujarati and Devanagari coverage, loaded with `next/font/google`: the files are downloaded at build time and served by the app itself, so designing sends nothing to Google. They're imported only by the Design Studio, so other pages don't load them.

| Family | Latin | Gujarati | Devanagari |
| --- | --- | --- | --- |
| Serif | Noto Serif | Noto Serif Gujarati | Noto Serif Devanagari |
| Sans | Noto Sans | Noto Sans Gujarati | Noto Sans Devanagari |
| Display | Playfair Display | Noto Serif Gujarati | Noto Serif Devanagari |
| Hand | Kalam | Noto Sans Gujarati | Kalam |

A canvas font is a stack of these families, so each character falls through to one that has it. Before drawing, the renderer waits for `document.fonts.load` with the text, so the first frame is already right.

**3. A `design` module (API).** Collections:

```
designs { _id, userId, poemId, name, format: SQUARE | PORTRAIT | STORY | LANDSCAPE, template,
          style: { font, textScale 0.6–1.6, lineHeight 1.1–2.2, align: LEFT | CENTER,
                   background: [#rrggbb] (1 or 2, top to bottom), textColor, accentColor,
                   frame: NONE | LINE | DOUBLE, showTitle, showSignature },
          lines: [int] | null (0-based line numbers of the poem; null for the whole poem),
          revision (@Version), createdAt, updatedAt }
design_brand { _id: userId, signature (≤ 60), palette: [#rrggbb] (≤ 6), font, template, updatedAt }
```

- Lines are stored as line numbers, not text, so a design shows the poem's current words. If the poem gets shorter, numbers past its end are ignored.
- Endpoints under `/api/v1/design`: `GET /designs?poemId=`, `POST /designs {poemId, name?, format?, template?, style?}` (the web sends the template's style; without one, the Paper style in the brand kit's font), `GET/PUT/DELETE /designs/{id}` (`PUT` with `expectedRevision`, else `REVISION_CONFLICT`), `POST /designs/{id}/duplicate`, `GET/PUT /brand`.
- The poem must be the writer's (any status but deleted; kept-away poems can be designed). Deleting a poem permanently deletes its designs.
- Templates live in the web app (they're presets); the API stores the resulting style and the template's name.

**4. Suggest a design (DES-09).** `POST /api/v1/design/suggestions {poemId}`: the everyday model, strict schema `{lineStart, lineEnd, template, font, background: [c1, c2 | null], textColor, accentColor, reason}`, given the poem's numbered lines.

- The poem must be visible to the companion (`PoetryQueryService`), else 404; the companion must be on.
- The server clamps the range to the poem (2 to 8 lines, skipping blank lines at the edges), checks every colour, and if the text colour's contrast with either background colour is below 4.5 : 1, replaces it with near-black or near-white, whichever reads better.
- Nothing is stored; the web applies the suggestion to the design, which then saves as usual. Counts against the budget (purpose `DESIGN_SUGGESTION`).

**5. Web.**

- `/design`: brand kit, designs list, *New design* (poem picker from this browser's library).
- `/design/[id]`: preview, controls, line picker, contrast warning, *Suggest a design*, *Download PNG*. Autosaves (debounced) with `expectedRevision`; a conflict reloads the latest.
- The poem editor's footer gets *Design an image*.
- The poem's text comes from the offline studio, so a design of a poem edited offline shows the edit.

## Testing

- API integration tests: create from the brand kit, validation (colours, ranges, enums), revision conflict, ownership, duplicate, poem deletion; suggestion through the scripted provider (range clamped, colours fixed for contrast, kept-away 404, companion off).
- Web unit tests: layout (fitting, shrinking, wrapping with indent, overflow, alignment, stanza breaks, chosen lines), contrast, line selection; component tests for the editor controls and the brand kit with the canvas stubbed.
- In a real browser: designs in all three scripts and every template, downloaded and looked at.
- The suggestion on the real model.

## Delivery slices

1. PRD and ADR; the `design` module: designs, brand kit, endpoints; tests. **Done.**
2. Web: model, templates, layout, renderer, fonts; unit tests. **Done.**
3. Web: Design Studio pages, editor, download, brand kit, poem editor link; user guide. **Done.**
4. Suggest a design: endpoint, button; tests. **Done.**
5. Browser check of real exports, real-model suggestion; README; phase 7 done. **Done.**
   - Headless Chromium: English, Gujarati and Hindi poems in all six templates and four fonts, plus a Story design with chosen lines. Conjuncts, vowel signs and the nukta shaped correctly; no console errors; the editor fits a 390 px phone.
   - *Download PNG* saved a 1080 × 1350 PNG. Its name lost Gujarati vowel signs (marks were stripped); fixed and tested.
   - The real model: 3 suggestions, each about $0.001 in 2–5 s, reasons in the poem's language, text contrast 12 : 1 or more. All three chose Night; worth watching. The evaluation has 3 design checks (28 / 28).

## Consequences

- Images look the same on every device, in all three scripts, at the cost of about 1–2 MB of font files loaded only by the Design Studio.
- Designs need a connection to save; the text itself comes from the local copy.
- Background photos are out for now; the layout and renderer leave room for an image layer later.
