import "fake-indexeddb/auto";
import { describe, expect, it, vi } from "vitest";
import { ApiError } from "@/lib/api/client";
import type { PoemDraft } from "@/lib/poems/api";
import { FakeServer } from "@/test/fake-server";
import { openOfflineDb } from "./db";
import { draftOfPoem as draftOf, LocalConflictError, sameDraft, type SyncEvent, SyncEngine } from "./sync-engine";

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

  it("keeps a poem away from the companion offline, and sends it with the poem", async () => {
    const { server, engine } = await setup();
    const made = await server.createPoem({ ...draft("secret"), clientId: "c1", writtenAt: "2026-12-01T00:00:00Z" });
    await engine.sync();
    server.online = false;

    const local = (await engine.getPoem(made.id))!;
    await engine.updatePoem(made.id, { ...draftOf(local), aiExcluded: true }, draftOf(local));
    // A save that doesn't mention it (an older tab, a copy saved before the field existed) leaves it as it is.
    await engine.updatePoem(made.id, draft("secret, still"), { ...draftOf(local), aiExcluded: true });
    expect((await engine.getPoem(made.id))?.aiExcluded).toBe(true);

    server.online = true;
    await engine.sync();
    expect(server.poems.get(made.id)).toMatchObject({ body: "secret, still", aiExcluded: true });

    const offline = await engine.createPoem({ title: "Diary", aiExcluded: true });
    await engine.sync();
    expect(server.poems.get(await engine.resolveId(offline.id))?.aiExcluded).toBe(true);
  });

  it("counts a change to it as a change, so an edit from elsewhere isn't missed", async () => {
    expect(sameDraft({ ...draft("x"), aiExcluded: true }, draft("x"))).toBe(false);
    expect(sameDraft({ ...draft("x"), aiExcluded: false }, draft("x"))).toBe(true); // missing = not kept away
    expect(sameDraft({ ...draft("x"), kind: "STORY" }, draft("x"))).toBe(false);
    expect(sameDraft({ ...draft("x"), kind: "POEM" }, draft("x"))).toBe(true); // missing = a poem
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

  it("refuses an editor save based on text that changed underneath, keeping it as a version", async () => {
    const { server, engine } = await setup();
    const a = await server.createPoem({ ...draft("a"), clientId: "x", writtenAt: "" });
    await engine.sync();
    const seen = draft("a");

    server.editElsewhere(a.id, "theirs");
    await engine.sync(); // the other device's edit arrives while the editor shows "a"
    await expect(engine.updatePoem(a.id, draft("mine"), seen)).rejects.toBeInstanceOf(LocalConflictError);
    expect((await engine.getPoem(a.id))?.body).toBe("theirs");

    server.calls = [];
    await engine.sync();
    // Sent against an older revision: the server keeps it as a conflict version and changes nothing.
    expect(server.calls).toContain(`updatePoem ${a.id} mine`);
    expect(server.poems.get(a.id)?.body).toBe("theirs");
    expect(engine.currentStatus.pending).toBe(0);
  });

  it("doesn't mistake the server's tidying for a conflict", async () => {
    const { server, engine } = await setup();
    const a = await server.createPoem({ ...draft("a"), clientId: "x", writtenAt: "" });
    await engine.sync();
    const typed = { ...draft("a b"), title: "Rain ", tags: ["Love"] };
    await engine.updatePoem(a.id, typed, draft("a"));
    // The real server trims titles and lower-cases tags.
    const update = server.updatePoem.bind(server);
    server.updatePoem = (id, d, rev) => update(id, { ...d, title: d.title.trim(), tags: d.tags.map((t) => t.toLowerCase()) }, rev);
    await engine.sync();
    await expect(engine.updatePoem(a.id, { ...typed, body: "a b c" }, typed)).resolves.toBeDefined();
  });

  it("downloads before the first list, and remembers poems fetched directly", async () => {
    const { server, engine } = await setup();
    const a = await server.createPoem({ ...draft("a"), clientId: "x", writtenAt: "" });
    await engine.ensureDownloaded();
    expect(await engine.allPoems()).toHaveLength(1);
    server.calls = [];
    await engine.ensureDownloaded();
    expect(server.calls).toEqual([]); // only the first time

    await engine.remember({ ...a, id: "p-new", body: "fetched", clientId: null });
    expect((await engine.getPoem("p-new"))?.body).toBe("fetched");
    await engine.forgetPoem("p-new");
    expect(await engine.getPoem("p-new")).toBeUndefined();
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

  it("translates temporary poem ids an open collection editor still holds", async () => {
    const { server, engine } = await setup();
    const c = await server.createCollection({ title: "C", description: "", clientId: "z" });
    await engine.sync();
    server.online = false;
    const poem = await engine.createPoem({ title: "New" });
    const seen = { title: "C", description: "", sections: [{ id: "server-section", title: "", poemIds: [] as string[] }] };
    const withPoem = { ...seen, sections: [{ ...seen.sections[0], poemIds: [poem.id] }] };
    await engine.updateCollection(c.id, withPoem, seen);
    server.online = true;
    await engine.sync(); // the poem gets its server id

    // The editor saves again with the old temporary id: no conflict, no lost poem.
    await engine.updateCollection(c.id, { ...withPoem, title: "C2" }, withPoem);
    await engine.sync();
    const serverPoemId = [...server.poems.keys()][0];
    expect(server.collections.get(c.id)).toMatchObject({ title: "C2", sections: [{ poemIds: [serverPoemId] }] });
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

  it("fetches a newer copy of an opened item straight away, unless changes here are waiting", async () => {
    const { server, engine, events } = await setup();
    const poem = await server.createPoem({ title: "T", body: "old", language: null, status: "DRAFT", tags: [], clientId: "c1", writtenAt: "2026-12-01T00:00:00Z" });
    await engine.sync();
    server.editElsewhere(poem.id, "new"); // too recent for the feed's settle window, in real life
    events.length = 0;

    await engine.refreshPoem(poem.id);
    expect((await engine.getPoem(poem.id))?.body).toBe("new");
    expect(events).toContainEqual({ type: "data-changed", source: "server" });

    server.editElsewhere(poem.id, "newer");
    await engine.refreshPoem(poem.id);
    expect((await engine.getPoem(poem.id))?.body).toBe("new"); // asked moments ago: not again yet

    vi.useFakeTimers({ toFake: ["Date"] });
    vi.setSystemTime(Date.now() + 11_000);
    const local = await engine.getPoem(poem.id);
    await engine.updatePoem(poem.id, { ...draftOf(local!), body: "mine" }, draftOf(local!));
    await engine.refreshPoem(poem.id);
    expect((await engine.getPoem(poem.id))?.body).toBe("mine"); // unsent text is never replaced
    vi.useRealTimers();
  });

  it("remembers whose copy it holds, for opening offline, until sign-out", async () => {
    const { engine } = await setup();
    expect(await engine.storedAccount()).toBeUndefined(); // nothing downloaded yet: nothing to open
    await engine.useAccount("me", "Kishan");
    await engine.sync();
    expect(await engine.storedAccount()).toEqual({ id: "me", displayName: "Kishan" });

    await engine.useAccount("me"); // opened offline: the name isn't known, keep the stored one
    expect(await engine.storedAccount()).toEqual({ id: "me", displayName: "Kishan" });

    await engine.forget();
    expect(await engine.storedAccount()).toBeUndefined();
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
