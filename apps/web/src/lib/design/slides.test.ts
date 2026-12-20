import { describe, expect, it } from "vitest";
import { templateStyle } from "./model";
import { layoutDesign } from "./layout";
import { MAX_SLIDES, MIN_SLIDE_SIZE, sentences, slideSignature, splitSlides } from "./slides";

// Each character is half the font size wide, like a real proportional font on average.
const measure = (text: string, font: string) => text.length * Number(/([\d.]+)px/.exec(font)![1]) * 0.5;
const input = (lines: string[], prose = false) => ({
  width: 1080,
  height: 1080,
  style: templateStyle("PAPER"),
  title: "Title",
  lines,
  signature: "— K",
  fontStack: "serif",
  measure,
  prose,
});

describe("carousel slides", () => {
  it("keeps a short poem on one slide", () => {
    const result = splitSlides(input(["one", "two", "", "three"]));
    expect(result.slides).toEqual([["one", "two", "", "three"]]);
    expect(result.truncated).toBe(false);
  });

  it("splits a long poem between stanzas, never inside one that fits", () => {
    const stanza = (n: number) => Array.from({ length: 6 }, (_, i) => `stanza ${n} line ${i}`);
    const lines = [...stanza(1), "", ...stanza(2), "", ...stanza(3), "", ...stanza(4)];
    const { slides } = splitSlides(input(lines));
    expect(slides.length).toBeGreaterThan(1);
    for (const slide of slides) {
      const stanzas = new Set(slide.filter(Boolean).map((l) => l.split(" ")[1]));
      for (const n of stanzas) expect(slide.filter((l) => l.startsWith(`stanza ${n} `))).toHaveLength(6);
    }
    expect(slides.flat().filter(Boolean)).toEqual(lines.filter(Boolean));
  });

  it("splits a long paragraph by sentences, keeping every word", () => {
    const paragraph = Array.from({ length: 60 }, (_, i) => `Sentence number ${i} goes here.`).join(" ");
    const { slides } = splitSlides(input([paragraph], true));
    expect(slides.length).toBeGreaterThan(1);
    expect(slides.map((s) => s.join(" ")).join(" ")).toBe(paragraph);
  });

  it("packs short paragraphs together, as written", () => {
    expect(splitSlides(input(["First short paragraph.", "Second one.", "", "Third."], true)).slides).toEqual([
      ["First short paragraph.", "Second one.", "", "Third."],
    ]);
  });

  it("puts each slide's share of a long paragraph at a readable size", () => {
    const paragraph = Array.from({ length: 60 }, (_, i) => `Sentence number ${i} goes here.`).join(" ");
    const { slides } = splitSlides(input([paragraph], true));
    expect(slides.length).toBeLessThan(10);
  });

  it("never makes a slide that overflows, unless one line alone is too long", () => {
    const paragraphs = Array.from({ length: 12 }, (_, p) =>
      Array.from({ length: 4 + (p % 5) }, (_, i) => `Paragraph ${p} has sentence ${i}, which runs on a little.`).join(" "),
    );
    const lines = paragraphs.flatMap((p) => [p, ""]);
    const { slides } = splitSlides(input(lines, true));
    for (const [i, slide] of slides.entries()) {
      const layout = layoutDesign({ ...input(slide, true), title: i === 0 ? "Title" : null, signature: slideSignature("— K", i, slides.length) });
      expect(layout.overflow).toBe(false);
      expect(layout.fontSize).toBeGreaterThanOrEqual(1080 * 0.045 * MIN_SLIDE_SIZE - 0.01);
    }
    expect(slides.length).toBeGreaterThan(1);
    expect(slides.length).toBeLessThan(12);
  });

  it("stops at Instagram's limit", () => {
    const lines = Array.from({ length: 400 }, (_, i) => `${"word ".repeat(15)}${i}`);
    const result = splitSlides(input(lines));
    expect(result.slides).toHaveLength(MAX_SLIDES);
    expect(result.truncated).toBe(true);
  });

  it("marks pages and finds sentences in every script", () => {
    expect(slideSignature("— K", 1, 5)).toBe("— K · 2/5");
    expect(slideSignature(null, 0, 3)).toBe("1/3");
    expect(slideSignature("— K", 0, 1)).toBe("— K");
    expect(sentences("વરસાદ આવ્યો। ઘર ભીનું થયું. “Yes!” he said.")).toEqual(["વરસાદ આવ્યો।", "ઘર ભીનું થયું.", "“Yes!”", "he said."]);
  });
});
