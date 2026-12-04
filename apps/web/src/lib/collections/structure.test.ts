import { describe, expect, it } from "vitest";
import type { PoemSummary } from "@/lib/poems/api";
import type { Section } from "./api";
import { addPoems, movePoem, movePoemToSection, moveSection, removePoem, removeSection } from "./structure";

const poem = (id: string) => ({ id, title: id }) as PoemSummary;
const section = (id: string, ...poems: string[]): Section => ({ id, title: id, poems: poems.map(poem) });
const shape = (sections: Section[]) => sections.map((s) => `${s.id}:${s.poems.map((p) => p.id).join(",")}`);

describe("collection structure", () => {
  const sections = [section("A", "a1", "a2"), section("B", "b1")];

  it("moves poems within and across sections", () => {
    expect(shape(movePoem(sections, 0, 0, 1))).toEqual(["A:a2,a1", "B:b1"]);
    expect(shape(movePoem(sections, 0, 1, 1))).toEqual(["A:a1", "B:a2,b1"]);
    expect(shape(movePoem(sections, 1, 0, -1))).toEqual(["A:a1,a2,b1", "B:"]);
    expect(movePoem(sections, 0, 0, -1)).toBe(sections);
    expect(movePoem(sections, 1, 0, 1)).toBe(sections);
    expect(shape(sections)).toEqual(["A:a1,a2", "B:b1"]); // input untouched
  });

  it("moves a poem to another section's end", () => {
    expect(shape(movePoemToSection(sections, "a1", "B"))).toEqual(["A:a2", "B:b1,a1"]);
  });

  it("adds only poems that aren't there yet", () => {
    expect(shape(addPoems(sections, [poem("a1"), poem("c1")]))).toEqual(["A:a1,a2", "B:b1,c1"]);
    expect(shape(addPoems(sections, [poem("c1")], "A"))).toEqual(["A:a1,a2,c1", "B:b1"]);
    expect(addPoems(sections, [poem("a2")])).toBe(sections);
    expect(addPoems([], [poem("c1")])).toHaveLength(1);
  });

  it("removes poems and sections without losing poems", () => {
    expect(shape(removePoem(sections, "a2"))).toEqual(["A:a1", "B:b1"]);
    expect(shape(removeSection(sections, 1))).toEqual(["A:a1,a2,b1"]);
    expect(shape(removeSection(sections, 0))).toEqual(["B:a1,a2,b1"]);
    expect(removeSection([section("A")], 0)).toHaveLength(1);
    expect(shape(moveSection(sections, 0, 1))).toEqual(["B:b1", "A:a1,a2"]);
  });
});
