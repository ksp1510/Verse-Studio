import { apiFetch } from "@/lib/api/client";
import type { Collection } from "@/lib/collections/api";
import type { Poem, PoemDraft } from "@/lib/poems/api";
import type { LocalCollection, LocalPoem } from "./db";

/** The server calls the sync engine makes; tests swap in a fake server. */
export interface SyncApi {
  changes(since: string | null): Promise<Changes>;
  createPoem(body: PoemDraft & { clientId: string; writtenAt: string }): Promise<LocalPoem>;
  updatePoem(id: string, draft: PoemDraft, expectedRevision: number): Promise<LocalPoem>;
  trashPoem(id: string): Promise<void>;
  restorePoem(id: string): Promise<LocalPoem>;
  getPoem(id: string): Promise<LocalPoem>;
  createCollection(body: { title: string; description: string; clientId: string }): Promise<LocalCollection>;
  updateCollection(id: string, body: CollectionBody, expectedRevision: number): Promise<LocalCollection>;
  addPoemToCollection(id: string, poemId: string, sectionId: string | null): Promise<LocalCollection>;
  removePoemFromCollection(id: string, poemId: string): Promise<LocalCollection>;
  getCollection(id: string): Promise<LocalCollection>;
}

export interface CollectionBody {
  title: string;
  description: string;
  sections: { id: string; title: string; poemIds: string[] }[];
}

export interface Changes {
  poems: LocalPoem[];
  collections: LocalCollection[];
  deletions: { kind: "POEM" | "COLLECTION"; id: string; deletedAt: string }[];
  cursor: string;
  hasMore: boolean;
}

/** The API's collection response (poems as summaries) → the local structure (poem ids). */
export function toLocalCollection(collection: Collection & { clientId?: string | null }): LocalCollection {
  return {
    id: collection.id,
    clientId: collection.clientId ?? null,
    title: collection.title,
    description: collection.description,
    sections: collection.sections.map((section) => ({
      id: section.id,
      title: section.title,
      poemIds: section.poems.map((poem) => poem.id),
    })),
    revision: collection.revision,
    createdAt: collection.createdAt,
    updatedAt: collection.updatedAt,
  };
}

const toLocalPoem = (poem: Poem & { clientId?: string | null }): LocalPoem => ({
  ...poem,
  clientId: poem.clientId ?? null,
});

const poemPath = (id: string) => `/poems/${encodeURIComponent(id)}`;
const collectionPath = (id: string) => `/collections/${encodeURIComponent(id)}`;

export const httpSyncApi: SyncApi = {
  changes: (since) =>
    apiFetch<Changes>(`/sync/changes?limit=200${since ? `&since=${encodeURIComponent(since)}` : ""}`).then(
      (changes) => ({ ...changes, poems: changes.poems.map(toLocalPoem) }),
    ),
  createPoem: (body) => apiFetch<Poem>("/poems", { method: "POST", body }).then(toLocalPoem),
  updatePoem: (id, draft, expectedRevision) =>
    apiFetch<Poem>(poemPath(id), { method: "PUT", body: { ...draft, expectedRevision } }).then(toLocalPoem),
  trashPoem: (id) => apiFetch<void>(poemPath(id), { method: "DELETE" }),
  restorePoem: (id) => apiFetch<Poem>(`${poemPath(id)}/restore`, { method: "POST" }).then(toLocalPoem),
  getPoem: (id) => apiFetch<Poem>(poemPath(id)).then(toLocalPoem),
  createCollection: (body) =>
    apiFetch<Collection>("/collections", { method: "POST", body }).then(toLocalCollection),
  updateCollection: (id, body, expectedRevision) =>
    apiFetch<Collection>(collectionPath(id), { method: "PUT", body: { ...body, expectedRevision } }).then(
      toLocalCollection,
    ),
  addPoemToCollection: (id, poemId, sectionId) =>
    apiFetch<Collection>(
      `${collectionPath(id)}/poems/${encodeURIComponent(poemId)}${sectionId ? `?sectionId=${encodeURIComponent(sectionId)}` : ""}`,
      { method: "PUT" },
    ).then(toLocalCollection),
  removePoemFromCollection: (id, poemId) =>
    apiFetch<Collection>(`${collectionPath(id)}/poems/${encodeURIComponent(poemId)}`, { method: "DELETE" }).then(
      toLocalCollection,
    ),
  getCollection: (id) => apiFetch<Collection>(collectionPath(id)).then(toLocalCollection),
};
