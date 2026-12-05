import { describe, expect, it } from "vitest";
import { diffLines, hasChanges } from "./diff";

describe("diffLines", () => {
  it("marks changed, removed and added lines and keeps the rest", () => {
    const before = "The rain writes letters\non the tin roof all night,\nand no one answers.";
    const after = "The rain writes letters\non the tin roof all night;\nno one answers.\nOnly the gutter.";
    expect(diffLines(before, after)).toEqual([
      { type: "same", text: "The rain writes letters" },
      { type: "removed", text: "on the tin roof all night," },
      { type: "removed", text: "and no one answers." },
      { type: "added", text: "on the tin roof all night;" },
      { type: "added", text: "no one answers." },
      { type: "added", text: "Only the gutter." },
    ]);
  });

  it("keeps stanza breaks and reports no change for the same text", () => {
    const text = "one\n\ntwo";
    expect(diffLines(text, text).every((l) => l.type === "same")).toBe(true);
    expect(hasChanges(diffLines(text, text))).toBe(false);
    expect(diffLines("one\ntwo", "one\n\ntwo")).toEqual([
      { type: "same", text: "one" },
      { type: "added", text: "" },
      { type: "same", text: "two" },
    ]);
  });
});
