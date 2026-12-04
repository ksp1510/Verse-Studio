import { describe, expect, it } from "vitest";
import { parseLibraryParams } from "@/components/poems/library-view";
import { normalizeTag } from "@/components/poems/tag-input";
import { toQueryString } from "./api";
import { displayTitle, relativeTime } from "./format";
import { countLines, countWords } from "./text";

describe("poem text", () => {
  it("counts words and non-blank lines across scripts", () => {
    expect(countWords("")).toBe(0);
    expect(countWords("  rain on\ttin \n roofs ")).toBe(4);
    expect(countWords("દરિયો શાંત છે")).toBe(3);
    expect(countLines("one\n\ntwo\r\n  \nthree\n")).toBe(3);
  });
});

describe("toQueryString", () => {
  it("drops empty and default values", () => {
    expect(toQueryString({})).toBe("");
    expect(toQueryString({ q: "", trashed: false, tag: undefined })).toBe("");
    expect(toQueryString({ q: "rain & sun", page: 2, trashed: true })).toBe("?q=rain+%26+sun&page=2&trashed=true");
  });
});

describe("parseLibraryParams", () => {
  it("reads known filters and ignores invalid ones", () => {
    expect(parseLibraryParams(new URLSearchParams("q=sea&status=FINISHED&tag=home&sort=written&page=2"))).toEqual({
      q: "sea",
      status: "FINISHED",
      tag: "home",
      sort: "written",
      trashed: false,
      page: 2,
    });
    expect(parseLibraryParams(new URLSearchParams("status=LOST&sort=random&page=-1&trashed=true"))).toEqual({
      q: undefined,
      status: undefined,
      tag: undefined,
      sort: undefined,
      trashed: true,
      page: undefined,
    });
  });
});

describe("formatting", () => {
  it("names untitled poems", () => {
    expect(displayTitle("  ")).toBe("Untitled");
    expect(displayTitle("Kite")).toBe("Kite");
  });

  it("describes times relative to now", () => {
    const now = new Date("2026-12-04T12:00:00Z");
    expect(relativeTime("2026-12-04T11:59:40Z", now)).toBe("just now");
    expect(relativeTime("2026-12-04T11:55:00Z", now)).toBe("5 minutes ago");
    expect(relativeTime("2026-12-03T12:00:00Z", now)).toBe("yesterday");
  });

  it("normalizes tags like the server", () => {
    expect(normalizeTag("  Two   Words ")).toBe("two words");
  });
});
