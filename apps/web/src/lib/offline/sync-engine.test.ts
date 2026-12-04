import "fake-indexeddb/auto";
import { describe, expect, it } from "vitest";
import { ApiError } from "@/lib/api/client";
import type { PoemDraft } from "@/lib/poems/api";
import { type LocalCollection, type LocalPoem, openOfflineDb } from "./db";
import type { Changes, CollectionBody, SyncApi } from "./sync-api";
import { type SyncEvent, SyncEngine } from "./sync-engine";

const offline = () => new ApiError(0, "NETWORK", "offline");

/** An in-memory server with the real rules: revisions, conflicts, clientId idempotency, a change feed. */
class FakeServer implements SyncApi {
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
    const saved = { ...poem, ...draft, revision: poem.revision + 1 };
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

let dbCount = 0;
async function setup() {
  const server = new FakeServer();
  const db = await openOfflineDb(`test-${++dbCount}`);
  const engine = new SyncEngine({ db, api: server });
  await engine.useAccount("me");
  const events: SyncEvent[] = [];
  engine.onEvent((event) => events.push(event));
  return { server, db, engine, events };
}

const draft = (body: string, title = "T"): PoemDraft => ({ title, body, language: "en", status: "DRAFT", tags: [] });

describe("SyncEngine", () => {
  it("creates poems offline and sends one create with the latest text", async () => {
    const { server, engine, events } = await setup();
    server.online = false;

    const poem = await engine.createPoem({ title: "Train" });
    await engine.updatePoem(poem.id, draft("first", "Train"));
    await engine.updatePoem(poem.id, draft("first line\nsecond", "Train"));
    await engine.sync();
    expect(engine.currentStatus).toMatchObject({ state: "offline", pending: 1 });
    expect((await engine.getPoem(poem.id))?.wordCount).toBe(3);

    server.online = true;
    await engine.sync();
    expect(server.calls.filter((c) => c.startsWith("createPoem"))).toEqual(["createPoem Train"]);
    expect(server.calls.some((c) => c.startsWith("updatePoem"))).toBe(false);
    const saved = [...server.poems.values()][0];
    expect(saved.body).toBe("first line\nsecond");
    expect(events).toContainEqual({ type: "id-assigned", kind: "poem", localId: poem.id, id: saved.id });
    expect(await engine.resolveId(poem.id)).toBe(saved.id);
    expect((await engine.getPoem(poem.id))?.id).toBe(saved.id); // old links still work
    expect(await engine.allPoems()).toHaveLength(1);
    expect(engine.currentStatus).toMatchObject({ state: "synced", pending: 0 });
  });

  it("downloads the library, then only what changed, including deletions", async () => {
    const { server, engine } = await setup();
    const a = await server.createPoem({ ...draft("a"), clientId: "x", writtenAt: "" });
    const b = await server.createPoem({ ...draft("b"), clientId: "y", writtenAt: "" });
    await engine.sync();
    expect((await engine.allPoems()).map((p) => p.id).sort()).toEqual([a.id, b.id]);

    server.editElsewhere(a.id, "a, edited elsewhere");
    server.deleteForever("POEM", b.id);
    server.calls = [];
    await engine.sync();
    expect((await engine.getPoem(a.id))?.body).toBe("a, edited elsewhere");
    expect(await engine.getPoem(b.id)).toBeUndefined();
  });

  it("never lets the feed overwrite text that hasn't been sent", async () => {
    const { server, engine } = await setup();
    const a = await server.createPoem({ ...draft("a"), clientId: "x", writtenAt: "" });
    await engine.sync();

    server.online = false;
    await engine.updatePoem(a.id, draft("mine, offline"));
    server.online = true;
    server.editElsewhere(a.id, "theirs");
    // Pull before push can't happen in sync(), but the rule must hold on its own too.
    await engine.sync();
    // The offline edit was based on an old revision: a conflict, the server's copy wins locally.
    expect((await engine.getPoem(a.id))?.body).toBe("theirs");
    expect((await engine.getPoem(a.id))?.conflictAt).toBeTruthy();
    expect(server.calls).toContain(`updatePoem ${a.id} mine, offline`);
  });

  it("keeps typing that happens while a sync is downloading", async () => {
    const { server, engine } = await setup();
    const a = await server.createPoem({ ...draft("a"), clientId: "x", writtenAt: "" });
    await engine.sync();

    server.editElsewhere(a.id, "theirs");
    const changes = server.changes.bind(server);
    server.changes = async (since) => {
      const result = await changes(since);
      await engine.updatePoem(a.id, draft("typed during the download"));
      return result;
    };
    await engine.sync();
    const local = await engine.getPoem(a.id);
    expect(local?.body).not.toBe("theirs");
  });

  it("keeps edits made after a trash in the right order", async () => {
    const { server, engine } = await setup();
    const a = await server.createPoem({ ...draft("a"), clientId: "x", writtenAt: "" });
    await engine.sync();
    server.online = false;

    await engine.trashPoem(a.id);
    await engine.restorePoem(a.id);
    await engine.updatePoem(a.id, draft("after restore"));
    server.online = true;
    await engine.sync();

    expect(server.poems.get(a.id)).toMatchObject({ body: "after restore", deletedAt: null });
    expect(engine.currentStatus.pending).toBe(0);
    expect((await engine.getPoem(a.id))?.conflictAt).toBeFalsy();
  });

  it("builds collections offline, with poems made offline too", async () => {
    const { server, engine } = await setup();
    server.online = false;
    const poem = await engine.createPoem({ title: "New" });
    const collection = await engine.createCollection("Trip");
    await engine.updateCollection(collection.id, {
      title: "Trip",
      description: "",
      sections: [{ id: "s1", title: "Morning", poemIds: [poem.id] }],
    });
    await engine.sync();
    server.online = true;
    await engine.sync();

    const serverPoem = [...server.poems.values()][0];
    const saved = [...server.collections.values()][0];
    expect(saved.sections).toEqual([{ id: "s1", title: "Morning", poemIds: [serverPoem.id] }]);
    const local = await engine.getCollection(collection.id);
    expect(local?.id).toBe(saved.id);
    expect(local?.sections[0].poemIds).toEqual([serverPoem.id]);
    expect(engine.currentStatus.pending).toBe(0);
  });

  it("adds a poem to a collection without a revision, and resets a stale structure", async () => {
    const { server, engine, events } = await setup();
    const a = await server.createPoem({ ...draft("a"), clientId: "x", writtenAt: "" });
    const c = await server.createCollection({ title: "C", description: "", clientId: "z" });
    await engine.sync();

    await engine.addPoemToCollection(c.id, a.id);
    await engine.sync();
    expect(server.calls).toContain(`addPoem ${c.id} ${a.id}`);
    expect(server.collections.get(c.id)?.sections[0].poemIds).toEqual([a.id]);

    // Someone reorders elsewhere while this browser saves an old structure.
    server.online = false;
    await engine.updateCollection(c.id, { title: "Renamed here", description: "", sections: [{ id: "s", title: "", poemIds: [] }] });
    server.online = true;
    await server.addPoemToCollection(c.id, a.id);
    await engine.sync();
    expect(events).toContainEqual({ type: "collection-reset", id: c.id });
    expect((await engine.getCollection(c.id))?.title).toBe("C");
  });

  it("drops a change the server refuses and carries on", async () => {
    const { server, engine, events } = await setup();
    const a = await server.createPoem({ ...draft("a"), clientId: "x", writtenAt: "" });
    const b = await server.createPoem({ ...draft("b"), clientId: "y", writtenAt: "" });
    await engine.sync();
    server.online = false;
    await engine.updatePoem(a.id, draft("a2"));
    await engine.updatePoem(b.id, draft("b2"));
    server.poems.delete(a.id); // deleted elsewhere; the tombstone hasn't arrived yet
    server.online = true;
    await engine.sync();

    expect(events.some((e) => e.type === "change-rejected")).toBe(true);
    expect(server.poems.get(b.id)?.body).toBe("b2");
    expect(engine.currentStatus).toMatchObject({ state: "synced", pending: 0 });
  });

  it("pauses on a signed-out session and keeps the queue", async () => {
    const { server, engine } = await setup();
    server.online = false;
    await engine.createPoem({ title: "Kept" });
    server.online = true;
    server.createPoem = async () => {
      throw new ApiError(401, "UNAUTHENTICATED", "Sign in");
    };
    await engine.sync();
    expect(engine.currentStatus).toMatchObject({ state: "signed-out", pending: 1 });
  });

  it("starts afresh for another account and forgets everything on sign-out", async () => {
    const { engine } = await setup();
    await engine.createPoem({ title: "Mine" });
    await engine.useAccount("someone-else");
    expect(await engine.allPoems()).toHaveLength(0);
    expect(engine.currentStatus.pending).toBe(0);

    await engine.createPoem({ title: "Theirs" });
    await engine.forget();
    expect(await engine.allPoems()).toHaveLength(0);
  });

  it("downloads everything again when the cursor is too old, keeping unsent work", async () => {
    const { server, engine } = await setup();
    const a = await server.createPoem({ ...draft("a"), clientId: "x", writtenAt: "" });
    const gone = await server.createPoem({ ...draft("gone"), clientId: "g", writtenAt: "" });
    await engine.sync();
    server.poems.delete(gone.id); // deleted so long ago that its deletion record has expired
    server.online = false;
    const local = await engine.createPoem({ title: "Unsent" });
    server.online = true;

    const changes = server.changes.bind(server);
    let first = true;
    server.changes = async (since) => {
      if (since && first) {
        first = false;
        throw new ApiError(410, "SYNC_RESET", "too old");
      }
      return changes(since);
    };
    server.createPoem = async () => {
      throw new ApiError(503, "UNAVAILABLE", "busy");
    };
    await engine.sync(); // push fails (503): no pull
    expect(engine.currentStatus.state).toBe("error");

    server.createPoem = FakeServer.prototype.createPoem.bind(server);
    await engine.sync();
    expect((await engine.allPoems()).map((p) => p.title).sort()).toEqual(["T", "Unsent"]);
    expect(await engine.getPoem(a.id)).toBeDefined();
    expect(await engine.getPoem(gone.id)).toBeUndefined();
    expect(await engine.resolveId(local.id)).not.toBe(local.id);
  });
});
