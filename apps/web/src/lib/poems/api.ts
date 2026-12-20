import { API_BASE, apiFetch } from "@/lib/api/client";
import type { Page } from "@/lib/api/types";

/** Mirrors com.versestudio.poems.domain.PoemStatus. */
export type PoemStatus = "DRAFT" | "REVISING" | "FINISHED";

/** Mirrors com.versestudio.poems.domain.PoemKind: what kind of writing a piece is. */
export type PoemKind = "POEM" | "STORY" | "LETTER" | "ESSAY";

export const POEM_KINDS: Record<PoemKind, { label: string; plural: string; noun: string }> = {
  POEM: { label: "Poem", plural: "Poems", noun: "poem" },
  STORY: { label: "Story", plural: "Stories", noun: "story" },
  LETTER: { label: "Letter", plural: "Letters", noun: "letter" },
  ESSAY: { label: "Essay", plural: "Essays", noun: "essay" },
};

export const KIND_IDS = Object.keys(POEM_KINDS) as PoemKind[];

/** A piece saved before kinds existed has none: it is a poem. */
export const kindOf = (piece: { kind?: PoemKind | null }): PoemKind => piece.kind ?? "POEM";

export type VersionKind = "AUTO" | "MANUAL" | "BEFORE_RESTORE" | "CONFLICT" | "BEFORE_COMPANION";

export type PoemSort = "updated" | "written" | "title";

/** The fields the writer edits; PUT sends all of them. */
export interface PoemDraft {
  title: string;
  body: string;
  language: string | null;
  status: PoemStatus;
  tags: string[];
  /**
   * Kept away from the companion: never searched, read or sent to the AI provider.
   * Missing means "leave as it is" (copies saved before this field existed).
   */
  aiExcluded?: boolean;
  /** Missing means "leave as it is" when saving, and a poem when reading. */
  kind?: PoemKind;
}

export interface Poem extends PoemDraft {
  id: string;
  wordCount: number;
  lineCount: number;
  revision: number;
  createdAt: string;
  updatedAt: string;
  deletedAt: string | null;
  /** When the poem was written: its creation time, or the original date of an imported poem. */
  writtenAt: string;
}

export interface PoemSummary extends Omit<Poem, "body"> {
  excerpt: string;
}

export interface VersionSummary {
  id: string;
  revision: number;
  kind: VersionKind;
  label: string | null;
  title: string;
  excerpt: string;
  wordCount: number;
  createdAt: string;
}

export interface Version {
  id: string;
  poemId: string;
  revision: number;
  kind: VersionKind;
  label: string | null;
  title: string;
  body: string;
  createdAt: string;
}

export interface PoemListParams {
  q?: string;
  status?: PoemStatus;
  kind?: PoemKind;
  tag?: string;
  language?: string;
  trashed?: boolean;
  sort?: PoemSort;
  page?: number;
  size?: number;
}

export const poemKeys = {
  all: ["poems"] as const,
  lists: () => [...poemKeys.all, "list"] as const,
  list: (params: PoemListParams) => [...poemKeys.lists(), params] as const,
  tags: () => [...poemKeys.all, "tags"] as const,
  detail: (id: string) => [...poemKeys.all, "detail", id] as const,
  versions: (id: string) => [...poemKeys.all, "detail", id, "versions"] as const,
  version: (id: string, versionId: string) => [...poemKeys.versions(id), versionId] as const,
};

export function toQueryString(params: PoemListParams): string {
  const search = new URLSearchParams();
  for (const [key, value] of Object.entries(params)) {
    if (value === undefined || value === null || value === "" || value === false) continue;
    search.set(key, String(value));
  }
  const text = search.toString();
  return text ? `?${text}` : "";
}

export function listPoems(params: PoemListParams) {
  return apiFetch<Page<PoemSummary>>(`/poems${toQueryString(params)}`);
}

export function listTags() {
  return apiFetch<string[]>("/poems/tags");
}

export function getPoem(id: string) {
  return apiFetch<Poem>(`/poems/${encodeURIComponent(id)}`);
}

export function createPoem(draft: Partial<PoemDraft> = {}) {
  return apiFetch<Poem>("/poems", { method: "POST", body: draft });
}

export function updatePoem(id: string, draft: PoemDraft, expectedRevision: number) {
  return apiFetch<Poem>(`/poems/${encodeURIComponent(id)}`, {
    method: "PUT",
    body: { ...draft, expectedRevision },
  });
}

export function trashPoem(id: string) {
  return apiFetch<void>(`/poems/${encodeURIComponent(id)}`, { method: "DELETE" });
}

export function deletePoemForever(id: string) {
  return apiFetch<void>(`/poems/${encodeURIComponent(id)}?permanent=true`, { method: "DELETE" });
}

export function restorePoem(id: string) {
  return apiFetch<Poem>(`/poems/${encodeURIComponent(id)}/restore`, { method: "POST" });
}

export function listVersions(id: string) {
  return apiFetch<Page<VersionSummary>>(`/poems/${encodeURIComponent(id)}/versions`);
}

export function getVersion(id: string, versionId: string) {
  return apiFetch<Version>(`/poems/${encodeURIComponent(id)}/versions/${encodeURIComponent(versionId)}`);
}

export function saveVersion(id: string, label?: string) {
  return apiFetch<Version>(`/poems/${encodeURIComponent(id)}/versions`, {
    method: "POST",
    body: { label: label || null },
  });
}

export function restoreVersion(id: string, versionId: string, expectedRevision: number) {
  return apiFetch<Poem>(
    `/poems/${encodeURIComponent(id)}/versions/${encodeURIComponent(versionId)}/restore`,
    { method: "POST", body: { expectedRevision } },
  );
}

export type ExportFormat = "txt" | "md";

/** The browser's time zone, so exported dates match the dates shown in the app. */
function timeZoneParam(): string {
  const zone = Intl.DateTimeFormat().resolvedOptions().timeZone;
  return zone ? `&tz=${encodeURIComponent(zone)}` : "";
}

/** Plain links: the browser downloads the file with the session cookie. */
export function exportUrl(id: string, format: ExportFormat) {
  return `${API_BASE}/poems/${encodeURIComponent(id)}/export?format=${format}${timeZoneParam()}`;
}

export function libraryExportUrl(format: ExportFormat) {
  return `${API_BASE}/poems/export?format=${format}${timeZoneParam()}`;
}

export function draftOf(poem: Poem): PoemDraft {
  return {
    title: poem.title,
    body: poem.body,
    language: poem.language,
    status: poem.status,
    tags: poem.tags,
    aiExcluded: poem.aiExcluded ?? false,
    kind: kindOf(poem),
  };
}
