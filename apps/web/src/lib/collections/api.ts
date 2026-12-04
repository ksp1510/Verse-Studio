import { API_BASE, apiFetch } from "@/lib/api/client";
import type { Page } from "@/lib/api/types";
import type { ExportFormat, PoemSummary } from "@/lib/poems/api";

export interface Section {
  id: string;
  title: string;
  /** In reading order. Poems in the trash are included, with `deletedAt` set. */
  poems: PoemSummary[];
}

export interface Collection {
  id: string;
  title: string;
  description: string;
  sections: Section[];
  poemCount: number;
  revision: number;
  createdAt: string;
  updatedAt: string;
}

export interface CollectionSummary {
  id: string;
  title: string;
  description: string;
  sectionCount: number;
  poemCount: number;
  revision: number;
  updatedAt: string;
}

export interface CollectionRef {
  id: string;
  title: string;
}

/** What the editor changes; PUT sends all of it. */
export interface CollectionDraft {
  title: string;
  description: string;
  sections: Section[];
}

export const collectionKeys = {
  all: ["collections"] as const,
  list: () => [...collectionKeys.all, "list"] as const,
  detail: (id: string) => [...collectionKeys.all, "detail", id] as const,
  containing: (poemId: string) => [...collectionKeys.all, "containing", poemId] as const,
};

const path = (id: string) => `/collections/${encodeURIComponent(id)}`;

export function listCollections() {
  return apiFetch<Page<CollectionSummary>>("/collections?size=100");
}

export function getCollection(id: string) {
  return apiFetch<Collection>(path(id));
}

export function createCollection(title = "", description = "") {
  return apiFetch<Collection>("/collections", { method: "POST", body: { title, description } });
}

export function updateCollection(id: string, draft: CollectionDraft, expectedRevision: number) {
  return apiFetch<Collection>(path(id), {
    method: "PUT",
    body: {
      title: draft.title,
      description: draft.description,
      sections: draft.sections.map((section) => ({
        id: section.id,
        title: section.title,
        poemIds: section.poems.map((poem) => poem.id),
      })),
      expectedRevision,
    },
  });
}

export function deleteCollection(id: string) {
  return apiFetch<void>(path(id), { method: "DELETE" });
}

export function addPoemToCollection(id: string, poemId: string) {
  return apiFetch<Collection>(`${path(id)}/poems/${encodeURIComponent(poemId)}`, { method: "PUT" });
}

export function removePoemFromCollection(id: string, poemId: string) {
  return apiFetch<Collection>(`${path(id)}/poems/${encodeURIComponent(poemId)}`, { method: "DELETE" });
}

export function collectionsContaining(poemId: string) {
  return apiFetch<CollectionRef[]>(`/poems/${encodeURIComponent(poemId)}/collections`);
}

export interface Manuscript {
  id: string;
  title: string;
  description: string;
  sections: { id: string; title: string; poems: { id: string; title: string; body: string; language: string | null }[] }[];
}

/** Full text for the preview; trashed poems and empty sections are already left out. */
export function getManuscript(id: string) {
  return apiFetch<Manuscript>(`${path(id)}/manuscript`);
}

export function collectionExportUrl(id: string, format: ExportFormat) {
  return `${API_BASE}${path(id)}/export?format=${format}`;
}

export function draftOfCollection(collection: Collection): CollectionDraft {
  return { title: collection.title, description: collection.description, sections: collection.sections };
}

export function displayCollectionTitle(title: string) {
  return title.trim() || "Untitled collection";
}
