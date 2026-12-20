import { describe, expect, it } from "vitest";
import { designContent, pngName } from "./content";
import { blend, pictureContrast, templateStyle } from "./model";

describe("pngName", () => {
  it("keeps words in every script, vowel signs included", () => {
    expect(pngName("વરસાદના પત્રો")).toBe("વરસાદના-પત્રો.png");
    expect(pngName("बारिश की चिट्ठियाँ")).toBe("बारिश-की-चिट्ठियाँ.png");
    expect(pngName("Monsoon Letters (copy)")).toBe("monsoon-letters-copy.png");
  });

  it("falls back to a plain name", () => {
    expect(pngName("  ?! ")).toBe("design.png");
  });
});

describe("background pictures", () => {
  const image = { imageId: "abc", averageColor: "#808080", scrimColor: "#000000", scrimOpacity: 0.5, idea: null, reason: "" };

  it("passes the picture and its shade to the drawing", () => {
    const content = designContent(
      { format: "SQUARE", style: templateStyle("PAPER"), lines: null, backgroundImage: image },
      { title: "T", body: "a" },
      { signature: "" },
    );
    expect(content.picture).toEqual({ imageId: "abc", scrimColor: "#000000", scrimOpacity: 0.5 });
    expect(designContent({ format: "SQUARE", style: templateStyle("PAPER"), lines: null }, undefined, undefined).picture).toBeNull();
  });

  it("judges text against the picture under its shade", () => {
    expect(blend("#000000", "#ffffff", 0.5)).toBe("#808080");
    expect(pictureContrast("#ffffff", image)).toBeGreaterThan(pictureContrast("#ffffff", { ...image, scrimOpacity: 0 }));
  });
});
