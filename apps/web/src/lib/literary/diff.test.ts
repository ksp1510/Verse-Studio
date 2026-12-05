import { describe, expect, it } from "vitest";
import { diffLines, diffWords, hasChanges } from "./diff";

describe("diffLines", () => {
  it("pairs rewritten lines and marks the words that changed", () => {
    const before = "The rain writes letters\non the tin roof all night,\nand no one answers but the gutter.";
    const after = "Rain writes letters\non the tin roof all night;\nonly the gutter answers.";
    const diff = diffLines(before, after);
    expect(diff.map((l) => l.type)).toEqual(["changed", "changed", "removed", "added"]);
    expect(diff[0]).toMatchObject({
      before: "The rain writes letters",
      after: "Rain writes letters",
      parts: [
        { type: "removed", text: "The rain " },
        { type: "added", text: "Rain " },
        { type: "same", text: "writes letters" },
      ],
    });
    // A line that's mostly different reads better as removed then added.
    expect(diff[2]).toEqual({ type: "removed", text: "and no one answers but the gutter." });
    expect(diff[3]).toEqual({ type: "added", text: "only the gutter answers." });
  });

  it("keeps unchanged lines and stanza breaks, and adds or removes whole lines", () => {
    expect(diffLines("one\ntwo", "one\n\ntwo")).toEqual([
      { type: "same", text: "one" },
      { type: "added", text: "" },
      { type: "same", text: "two" },
    ]);
    expect(diffLines("a\nb\nc", "a\nc").map((l) => l.type)).toEqual(["same", "removed", "same"]);
    expect(hasChanges(diffLines("one\n\ntwo", "one\n\ntwo"))).toBe(false);
  });
});

describe("diffWords", () => {
  it("joins back to each line", () => {
    const parts = diffWords("on the tin roof all night,", "on the tin roof all night;");
    expect(parts.filter((p) => p.type !== "added").map((p) => p.text).join("")).toBe("on the tin roof all night,");
    expect(parts.filter((p) => p.type !== "removed").map((p) => p.text).join("")).toBe("on the tin roof all night;");
  });
});
