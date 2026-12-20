import type { Page } from "@/lib/api/types";
import type { Collection, CollectionRef, CollectionSummary } from "@/lib/collections/api";
import { kindOf, type PoemListParams, type PoemSummary } from "@/lib/poems/api";
import type { LocalCollection, LocalPoem } from "./db";

/**
 * The library's searches and views, computed from the local copy. They
 * mirror the API (PoemSearch, PoemText.excerpt, CollectionDtos) so the
 * screens look the same online and offline.
 */

const EXCERPT_LINES = 3;
const EXCERPT_CHARS = 200;

/** First three non-blank lines, at most 200 characters, then "…". */
export function excerpt(body: string): string {
  const joined = body
    .split(/\r\n|\r|\n/)
    .map((line) => line.trim())
    .filter((line) => line.length > 0)
    .slice(0, EXCERPT_LINES)
    .join("\n");
  const chars = Array.from(joined);
  if (chars.length <= EXCERPT_CHARS) return joined;
  return `${chars.slice(0, EXCERPT_CHARS).join("").trimEnd()}…`;
}

export function toSummary(poem: LocalPoem): PoemSummary {
  // eslint-disable-next-line @typescript-eslint/no-unused-vars
  const { body, clientId, conflictAt, ...rest } = poem;
  return { ...rest, excerpt: excerpt(body) };
}

const byNewest = (field: "updatedAt" | "writtenAt") => (a: LocalPoem, b: LocalPoem) =>
  (b[field] ?? "").localeCompare(a[field] ?? "");

export function queryPoems(poems: LocalPoem[], params: PoemListParams): Page<PoemSummary> {
  const text = params.q?.trim().toLocaleLowerCase();
  const matching = poems.filter(
    (poem) =>
      Boolean(poem.deletedAt) === Boolean(params.trashed) &&
      (!params.status || poem.status === params.status) &&
      (!params.kind || kindOf(poem) === params.kind) &&
      (!params.tag || poem.tags.includes(params.tag)) &&
      (!params.language || poem.language === params.language) &&
      (!text || poem.title.toLocaleLowerCase().includes(text) || poem.body.toLocaleLowerCase().includes(text)),
  );
  const sort = params.sort ?? "updated";
  matching.sort(
    sort === "title"
      ? (a, b) => a.title.localeCompare(b.title) || byNewest("updatedAt")(a, b)
      : byNewest(sort === "written" ? "writtenAt" : "updatedAt"),
  );
  const size = params.size ?? 20;
  const page = params.page ?? 0;
  return {
    items: matching.slice(page * size, page * size + size).map(toSummary),
    page,
    size,
    totalItems: matching.length,
    totalPages: Math.ceil(matching.length / size),
  };
}

/** Tags in use outside the trash, sorted. */
export function tagsOf(poems: LocalPoem[]): string[] {
  const tags = new Set(poems.filter((poem) => !poem.deletedAt).flatMap((poem) => poem.tags));
  return [...tags].sort();
}

/** A collection as the editor shows it: sections with their poems (missing ones skipped). */
export function collectionView(collection: LocalCollection, poems: Map<string, LocalPoem>): Collection {
  const sections = collection.sections.map((section) => ({
    id: section.id,
    title: section.title,
    poems: section.poemIds.flatMap((id) => {
      const poem = poems.get(id);
      return poem ? [toSummary(poem)] : [];
    }),
  }));
  return {
    id: collection.id,
    title: collection.title,
    description: collection.description,
    sections,
    poemCount: sections.reduce((n, section) => n + section.poems.length, 0),
    revision: collection.revision,
    createdAt: collection.createdAt,
    updatedAt: collection.updatedAt,
  };
}

export function collectionSummaries(collections: LocalCollection[]): Page<CollectionSummary> {
  const items = [...collections]
    .sort((a, b) => b.updatedAt.localeCompare(a.updatedAt))
    .map((c) => ({
      id: c.id,
      title: c.title,
      description: c.description,
      sectionCount: c.sections.length,
      poemCount: c.sections.reduce((n, s) => n + s.poemIds.length, 0),
      revision: c.revision,
      updatedAt: c.updatedAt,
    }));
  return { items, page: 0, size: items.length, totalItems: items.length, totalPages: 1 };
}

export function collectionsContaining(collections: LocalCollection[], poemId: string): CollectionRef[] {
  return collections
    .filter((c) => c.sections.some((s) => s.poemIds.includes(poemId)))
    .map((c) => ({ id: c.id, title: c.title }))
    .sort((a, b) => a.title.localeCompare(b.title));
}
