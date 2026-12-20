import { describe, expect, it } from "vitest";
import type { LocalCollection, LocalPoem } from "./db";
import { collectionsContaining, collectionView, excerpt, queryPoems, tagsOf } from "./library";

const poem = (id: string, extra: Partial<LocalPoem> = {}): LocalPoem => ({
  id, clientId: null, title: id, body: "", language: "en", status: "DRAFT", tags: [], wordCount: 0, lineCount: 0,
  revision: 0, createdAt: "2026-01-01T00:00:00Z", updatedAt: "2026-01-01T00:00:00Z",
  writtenAt: "2026-01-01T00:00:00Z", deletedAt: null, ...extra,
});

describe("local library", () => {
  it("makes excerpts like the server", () => {
    expect(excerpt("\n  one  \n\ntwo\nthree\nfour")).toBe("one\ntwo\nthree");
    expect(excerpt("ક".repeat(250))).toBe(`${"ક".repeat(200)}…`);
  });

  it("searches, filters, sorts and pages", () => {
    const poems = [
      poem("Rain", { body: "Monsoon roofs", tags: ["weather"], updatedAt: "2026-03-01T00:00:00Z", writtenAt: "2024-01-01T00:00:00Z" }),
      poem("ખ઼ુદ", { body: "ગુજરાતી", language: "gu", status: "FINISHED", updatedAt: "2026-02-01T00:00:00Z", writtenAt: "2025-01-01T00:00:00Z" }),
      poem("Binned", { deletedAt: "2026-01-02T00:00:00Z", tags: ["old"] }),
    ];
    expect(queryPoems(poems, {}).items.map((p) => p.id)).toEqual(["Rain", "ખ઼ુદ"]);
    expect(queryPoems(poems, { sort: "written" }).items.map((p) => p.id)).toEqual(["ખ઼ુદ", "Rain"]);
    expect(queryPoems(poems, { q: "MONSOON" }).items.map((p) => p.id)).toEqual(["Rain"]);
    expect(queryPoems(poems, { q: "ગુજ" }).items.map((p) => p.id)).toEqual(["ખ઼ુદ"]);
    expect(queryPoems(poems, { status: "FINISHED" }).totalItems).toBe(1);
    expect(queryPoems(poems, { tag: "weather" }).items[0].id).toBe("Rain");
    expect(queryPoems(poems, { trashed: true }).items.map((p) => p.id)).toEqual(["Binned"]);
    const page = queryPoems(poems, { size: 1, page: 1 });
    expect(page).toMatchObject({ totalItems: 2, totalPages: 2, page: 1 });
    expect(page.items[0].id).toBe("ખ઼ુદ");
    expect(page.items[0]).not.toHaveProperty("body");
    expect(tagsOf(poems)).toEqual(["weather"]);
  });

  it("filters by kind, a piece without one being a poem", () => {
    const pieces = [poem("Old"), poem("Tale", { kind: "STORY" }), poem("Verse", { kind: "POEM" })];
    expect(queryPoems(pieces, { kind: "POEM" }).items.map((p) => p.id).sort()).toEqual(["Old", "Verse"]);
    expect(queryPoems(pieces, { kind: "STORY" }).items.map((p) => p.id)).toEqual(["Tale"]);
  });

  it("builds collection views from the local poems", () => {
    const collection: LocalCollection = {
      id: "c", clientId: null, title: "Book", description: "", revision: 1,
      createdAt: "2026-01-01T00:00:00Z", updatedAt: "2026-01-01T00:00:00Z",
      sections: [{ id: "s", title: "One", poemIds: ["a", "missing", "b"] }],
    };
    const view = collectionView(collection, new Map([["a", poem("a")], ["b", poem("b")]]));
    expect(view.sections[0].poems.map((p) => p.id)).toEqual(["a", "b"]);
    expect(view.poemCount).toBe(2);
    expect(collectionsContaining([collection], "b")).toEqual([{ id: "c", title: "Book" }]);
    expect(collectionsContaining([collection], "z")).toEqual([]);
  });
});
