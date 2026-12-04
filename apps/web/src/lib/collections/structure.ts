import type { PoemSummary } from "@/lib/poems/api";
import type { Section } from "./api";

/**
 * Edits to a collection's structure. Each returns new arrays and leaves the
 * input untouched, so React state and the autosaver see a fresh value.
 */

export function newSection(title = ""): Section {
  return { id: crypto.randomUUID(), title, poems: [] };
}

/**
 * Moves a poem one place up (-1) or down (+1). At the edge of a section it
 * crosses into the neighbouring section (end of the one above, start of the one below).
 */
export function movePoem(sections: Section[], sectionIndex: number, poemIndex: number, delta: -1 | 1): Section[] {
  const next = sections.map((section) => ({ ...section, poems: [...section.poems] }));
  const poems = next[sectionIndex].poems;
  const target = poemIndex + delta;
  if (target >= 0 && target < poems.length) {
    [poems[poemIndex], poems[target]] = [poems[target], poems[poemIndex]];
    return next;
  }
  const neighbour = sectionIndex + delta;
  if (neighbour < 0 || neighbour >= next.length) return sections;
  const [poem] = poems.splice(poemIndex, 1);
  if (delta < 0) next[neighbour].poems.push(poem);
  else next[neighbour].poems.unshift(poem);
  return next;
}

/** Moves a poem to the end of another section. */
export function movePoemToSection(sections: Section[], poemId: string, sectionId: string): Section[] {
  const poem = sections.flatMap((section) => section.poems).find((p) => p.id === poemId);
  if (!poem) return sections;
  return sections.map((section) => {
    const poems = section.poems.filter((p) => p.id !== poemId);
    return { ...section, poems: section.id === sectionId ? [...poems, poem] : poems };
  });
}

export function removePoem(sections: Section[], poemId: string): Section[] {
  return sections.map((section) => ({ ...section, poems: section.poems.filter((p) => p.id !== poemId) }));
}

/** Appends poems that aren't in the collection yet to a section (the last one by default). */
export function addPoems(sections: Section[], poems: PoemSummary[], sectionId?: string): Section[] {
  const present = new Set(sections.flatMap((section) => section.poems.map((p) => p.id)));
  const fresh = poems.filter((poem) => !present.has(poem.id));
  if (fresh.length === 0) return sections;
  const base = sections.length > 0 ? sections : [newSection()];
  const index = sectionId ? base.findIndex((s) => s.id === sectionId) : base.length - 1;
  const target = index >= 0 ? index : base.length - 1;
  return base.map((section, i) => (i === target ? { ...section, poems: [...section.poems, ...fresh] } : section));
}

export function renameSection(sections: Section[], sectionId: string, title: string): Section[] {
  return sections.map((section) => (section.id === sectionId ? { ...section, title } : section));
}

export function moveSection(sections: Section[], index: number, delta: -1 | 1): Section[] {
  const target = index + delta;
  if (target < 0 || target >= sections.length) return sections;
  const next = [...sections];
  [next[index], next[target]] = [next[target], next[index]];
  return next;
}

/**
 * Removes a section but keeps its poems: they join the end of the section
 * above (or the start of the one below). The last section can't be removed.
 */
export function removeSection(sections: Section[], index: number): Section[] {
  if (sections.length <= 1) return sections;
  const removed = sections[index];
  const next = sections.filter((_, i) => i !== index);
  if (index > 0) {
    next[index - 1] = { ...next[index - 1], poems: [...next[index - 1].poems, ...removed.poems] };
  } else {
    next[0] = { ...next[0], poems: [...removed.poems, ...next[0].poems] };
  }
  return next;
}
