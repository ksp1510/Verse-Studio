import { describe, expect, it } from "vitest";
import { layoutDesign, type LayoutInput } from "./layout";
import { contrast, designLines, MIN_CONTRAST, TEMPLATES, templateStyle, textContrast } from "./model";

/** A fake measure: every character is 0.5 em wide (the size is read from the CSS font). */
const measure = (text: string, font: string) => text.length * 0.5 * Number(/([\d.]+)px/.exec(font)![1]);

function input(lines: string[], extra: Partial<LayoutInput> = {}): LayoutInput {
  return {
    width: 1080,
    height: 1350,
    style: templateStyle("PAPER"),
    title: null,
    lines,
    signature: null,
    fontStack: "Test",
    measure,
    ...extra,
  };
}

const short = ["The rain writes letters", "on the tin roof all night,", "", "and no one answers."];

describe("layoutDesign", () => {
  it("sets a short poem at the base size, centred, with a stanza gap and the title and signature", () => {
    const layout = layoutDesign(input(short, { title: "Monsoon", signature: "— Kishan" }));
    expect(layout.fontSize).toBeCloseTo(1080 * 0.045);
    expect(layout.overflow).toBe(false);
    expect(layout.wrapped).toBe(false);
    const lines = layout.items.filter((i) => i.kind === "line");
    expect(lines.map((l) => l.text)).toEqual(["The rain writes letters", "on the tin roof all night,", "and no one answers."]);
    expect(lines.every((l) => l.x === 540 && l.align === "center")).toBe(true);
    // Equal steps between lines, a smaller one for the stanza gap.
    const step = lines[1].y - lines[0].y;
    const gap = lines[2].y - lines[1].y;
    expect(gap).toBeCloseTo(step * 1.6);
    const title = layout.items.find((i) => i.kind === "title")!;
    expect(title.y).toBeLessThan(lines[0].y);
    expect(title.color).toBe(TEMPLATES.PAPER.style.accentColor);
    expect(layout.items.find((i) => i.kind === "signature")!.y).toBeGreaterThan(lines[2].y);
    // Centred vertically: about as much room above as below.
    const above = title.y;
    const below = 1350 - lines[2].y;
    expect(Math.abs(above - below)).toBeLessThan(260);
  });

  it("makes a too-wide line smaller before wrapping it", () => {
    const wide = "x".repeat(40); // 40 × 0.5 × 48.6 = 972 px > 864 px of room
    const layout = layoutDesign(input([wide]));
    expect(layout.wrapped).toBe(false);
    expect(layout.fontSize).toBeLessThan(1080 * 0.045);
    expect(measure(wide, layout.items[0].font)).toBeLessThanOrEqual(864);
  });

  it("wraps what's still too wide, indenting the continuation when left-aligned", () => {
    const long = Array.from({ length: 16 }, (_, i) => `word${i}`).join(" ");
    const layout = layoutDesign(input([long], { style: templateStyle("MINIMAL") }));
    expect(layout.wrapped).toBe(true);
    const rows = layout.items.filter((i) => i.kind === "line");
    expect(rows.length).toBeGreaterThan(1);
    expect(rows.map((r) => r.text).join(" ")).toBe(long);
    expect(rows[1].x).toBeGreaterThan(rows[0].x);
    expect(rows.every((r) => r.align === "left")).toBe(true);
  });

  it("shrinks a tall poem to fit, and says when even the smallest size doesn't", () => {
    const twenty = Array.from({ length: 20 }, (_, i) => `line ${i}`);
    const fits = layoutDesign(input(twenty));
    expect(fits.overflow).toBe(false);
    expect(fits.fontSize).toBeLessThan(1080 * 0.045);

    const hundred = Array.from({ length: 100 }, (_, i) => `line ${i}`);
    const overflows = layoutDesign(input(hundred, { width: 1080, height: 1080 }));
    expect(overflows.overflow).toBe(true);
    expect(overflows.fontSize).toBeCloseTo(1080 * 0.045 * 0.45, 0);
  });

  it("draws a double frame inside the margin", () => {
    const layout = layoutDesign(input(short, { style: templateStyle("FRAME") }));
    expect(layout.frames).toHaveLength(2);
    expect(layout.frames[1].x).toBeGreaterThan(layout.frames[0].x);
    expect(layout.frames[0].x).toBeLessThan(108);
  });
});

describe("designLines", () => {
  const body = "one\ntwo\n\nthree\nfour\n\n\nfive";
  it("uses the whole poem, with single stanza breaks", () => {
    expect(designLines(body, null)).toEqual(["one", "two", "", "three", "four", "", "five"]);
  });
  it("uses chosen lines in order, a gap becoming one stanza break", () => {
    expect(designLines(body, [4, 0, 1, 99])).toEqual(["one", "two", "", "four"]);
    expect(designLines(body, [3, 4])).toEqual(["three", "four"]);
    expect(designLines(body, [2, 3])).toEqual(["three"]);
    expect(designLines(body, [])).toEqual([]);
  });
});

describe("contrast", () => {
  it("matches the WCAG formula", () => {
    expect(contrast("#000000", "#ffffff")).toBeCloseTo(21);
    expect(contrast("#777777", "#ffffff")).toBeCloseTo(4.48, 1);
  });
  it("every template is readable at both ends of its background", () => {
    for (const [id, { style }] of Object.entries(TEMPLATES)) {
      expect(textContrast(style), id).toBeGreaterThanOrEqual(MIN_CONTRAST);
      expect(Math.min(...style.background.map((bg) => contrast(style.accentColor, bg))), `${id} accent`).toBeGreaterThanOrEqual(3);
    }
  });
});
