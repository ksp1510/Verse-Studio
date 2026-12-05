import { describe, expect, it } from "vitest";
import { pngName } from "./content";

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
