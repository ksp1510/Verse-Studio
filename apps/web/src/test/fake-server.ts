import { ApiError } from "@/lib/api/client";
import type { LocalCollection, LocalPoem } from "@/lib/offline/db";
import type { Changes, CollectionBody, SyncApi } from "@/lib/offline/sync-api";
import type { PoemDraft } from "@/lib/poems/api";

export const offline = () => new ApiError(0, "NETWORK", "offline");

/** An in-memory server with the real rules: revisions, conflicts, clientId idempotency, a change feed. */
export class FakeServer implements SyncApi {
  poems = new Map<string, LocalPoem>();
  collections = new Map<string, LocalCollection>();
  deleted: { kind: "POEM" | "COLLECTION"; id: string; deletedAt: string; seq: number }[] = [];
  online = true;
  calls: string[] = [];
  private seq = 0;
  private ids = 0;
  private changedAt = new Map<string, number>();

  private touch(id: string) {
    this.changedAt.set(id, ++this.seq);
  }

  private check(call: string) {
    if (!this.online) throw offline();
    this.calls.push(call);
  }

  private poem(id: string) {
    const poem = this.poems.get(id);
    if (!poem) throw new ApiError(404, "NOT_FOUND", "Poem not found");
    return poem;
  }

  /** Someone else edits the poem (another device). */
  editElsewhere(id: string, body: string) {
    const poem = this.poem(id);
    this.poems.set(id, { ...poem, body, revision: poem.revision + 1 });
    this.touch(id);
  }

  deleteForever(kind: "POEM" | "COLLECTION", id: string) {
    (kind === "POEM" ? this.poems : this.collections).delete(id);
    this.deleted.push({ kind, id, deletedAt: new Date().toISOString(), seq: ++this.seq });
  }

  async changes(since: string | null): Promise<Changes> {
    this.check("changes");
    const after = since ? Number(since) : 0;
    const changed = (id: string) => (this.changedAt.get(id) ?? 0) > after;
    return {
      poems: [...this.poems.values()].filter((p) => changed(p.id)),
      collections: [...this.collections.values()].filter((c) => changed(c.id)),
      deletions: this.deleted.filter((d) => d.seq > after).map(({ kind, id, deletedAt }) => ({ kind, id, deletedAt })),
      cursor: String(this.seq),
      hasMore: false,
    };
  }

  async createPoem(body: PoemDraft & { clientId: string; writtenAt: string }) {
    this.check(`createPoem ${body.title}`);
    const existing = [...this.poems.values()].find((p) => p.clientId === body.clientId);
    if (existing) return existing;
    const at = new Date().toISOString();
    const poem: LocalPoem = {
      ...body, id: `p${++this.ids}`, wordCount: 0, lineCount: 0, revision: 0,
      createdAt: at, updatedAt: at, deletedAt: null,
    };
    this.poems.set(poem.id, poem);
    this.touch(poem.id);
    return poem;
  }

  async updatePoem(id: string, draft: PoemDraft, expectedRevision: number) {
    this.check(`updatePoem ${id} ${draft.body}`);
    const poem = this.poem(id);
    if (poem.revision !== expectedRevision) throw new ApiError(409, "REVISION_CONFLICT", "stale");
    // Like the server: a missing aiExcluded leaves it as it was.
    const saved = { ...poem, ...draft, aiExcluded: draft.aiExcluded ?? poem.aiExcluded, revision: poem.revision + 1 };
    this.poems.set(id, saved);
    this.touch(id);
    return saved;
  }

  async trashPoem(id: string) {
    this.check(`trashPoem ${id}`);
    const poem = this.poem(id);
    this.poems.set(id, { ...poem, deletedAt: new Date().toISOString(), revision: poem.revision + 1 });
    this.touch(id);
  }

  async restorePoem(id: string) {
    this.check(`restorePoem ${id}`);
    const poem = this.poem(id);
    const saved = { ...poem, deletedAt: null, revision: poem.revision + 1 };
    this.poems.set(id, saved);
    this.touch(id);
    return saved;
  }

  async getPoem(id: string) {
    this.check(`getPoem ${id}`);
    return this.poem(id);
  }

  async createCollection(body: { title: string; description: string; clientId: string }) {
    this.check(`createCollection ${body.title}`);
    const at = new Date().toISOString();
    const collection: LocalCollection = {
      ...body, id: `c${++this.ids}`, sections: [{ id: "server-section", title: "", poemIds: [] }],
      revision: 0, createdAt: at, updatedAt: at,
    };
    this.collections.set(collection.id, collection);
    this.touch(collection.id);
    return collection;
  }

  async updateCollection(id: string, body: CollectionBody, expectedRevision: number) {
    this.check(`updateCollection ${id} ${body.sections.map((s) => s.poemIds.join(",")).join("|")}`);
    const collection = this.collections.get(id)!;
    if (collection.revision !== expectedRevision) throw new ApiError(409, "REVISION_CONFLICT", "stale");
    const unknown = body.sections.flatMap((s) => s.poemIds).filter((p) => !this.poems.has(p));
    if (unknown.length) throw new ApiError(400, "VALIDATION_FAILED", `unknown poems ${unknown}`);
    const saved = { ...collection, ...body, revision: collection.revision + 1 };
    this.collections.set(id, saved);
    this.touch(id);
    return saved;
  }

  async addPoemToCollection(id: string, poemId: string) {
    this.check(`addPoem ${id} ${poemId}`);
    const c = this.collections.get(id)!;
    const sections = c.sections.map((s, i) => (i === c.sections.length - 1 ? { ...s, poemIds: [...s.poemIds, poemId] } : s));
    const saved = { ...c, sections, revision: c.revision + 1 };
    this.collections.set(id, saved);
    this.touch(id);
    return saved;
  }

  async removePoemFromCollection(id: string, poemId: string) {
    this.check(`removePoem ${id} ${poemId}`);
    const c = this.collections.get(id)!;
    const saved = { ...c, sections: c.sections.map((s) => ({ ...s, poemIds: s.poemIds.filter((p) => p !== poemId) })), revision: c.revision + 1 };
    this.collections.set(id, saved);
    this.touch(id);
    return saved;
  }

  async getCollection(id: string) {
    this.check(`getCollection ${id}`);
    return this.collections.get(id)!;
  }
}

