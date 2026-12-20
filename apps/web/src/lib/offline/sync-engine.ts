import { ApiError } from "@/lib/api/client";
import type { PoemDraft } from "@/lib/poems/api";
import { countLines, countWords } from "@/lib/poems/text";
import {
  clearOfflineDb,
  isLocalId,
  localIdFor,
  type LocalCollection,
  type LocalPoem,
  type OfflineDb,
  type OutboxChange,
  type OutboxEntry,
} from "./db";
import type { CollectionBody, SyncApi } from "./sync-api";

/**
 * Offline writing (ADR 0004). Local writes go to IndexedDB and the outbox in
 * one transaction; `sync()` sends the outbox in order, then pulls the change
 * feed. Framework-free: the app wraps it in a provider, tests drive it with a
 * fake server and fake IndexedDB.
 */

export type SyncState = "offline" | "syncing" | "synced" | "error" | "signed-out";

export interface SyncStatus {
  state: SyncState;
  /** Changes waiting for the server. */
  pending: number;
  lastSyncedAt: string | null;
}

export type SyncEvent =
  /** An item made offline got its server id: routes showing `localId` should move to `id`. */
  | { type: "id-assigned"; kind: "poem" | "collection"; localId: string; id: string }
  /** An offline poem edit lost to a newer one; the edit is kept as a version on the server. */
  | { type: "poem-conflict"; id: string }
  /** A collection change no longer applied and was replaced by the server's copy. */
  | { type: "collection-reset"; id: string }
  /** The server refused a change (deleted elsewhere, invalid); it was dropped. */
  | { type: "change-rejected"; change: OutboxChange; message: string }
  /** Data changed (here, or from the server); screens should re-read. */
  | { type: "data-changed"; source: "local" | "server" };

/**
 * The text an editor was showing changed underneath it (an edit arrived from
 * another device). Like a 409 from the server, the editor's version is kept
 * as a version and the editor should load the latest text.
 */
export interface StoredAccount {
  id: string;
  displayName: string;
}

export class LocalConflictError extends Error {
  readonly isConflict = true;
  constructor(message = "Changed elsewhere") {
    super(message);
    this.name = "LocalConflictError";
  }
}

/** What the server stores for a draft (mirrors PoemContent): compare drafts after this. */
export function normalizeDraft(draft: PoemDraft): PoemDraft {
  const tags: string[] = [];
  for (const tag of draft.tags) {
    const clean = tag.trim().replace(/\s+/g, " ").toLowerCase();
    if (clean && !tags.includes(clean)) tags.push(clean);
  }
  return {
    title: (draft.title ?? "").trim(),
    body: (draft.body ?? "").replace(/\r\n?/g, "\n"),
    language: draft.language?.trim() ? draft.language.trim() : null,
    status: draft.status ?? "DRAFT",
    tags,
    aiExcluded: draft.aiExcluded ?? false,
    kind: draft.kind ?? "POEM",
  };
}

/** Same text once tidied the way the server tidies it (so "Rain " and "Rain" match). */
export function sameDraft(a: PoemDraft, b: PoemDraft): boolean {
  const x = normalizeDraft(a);
  const y = normalizeDraft(b);
  return (
    x.title === y.title && x.body === y.body && x.language === y.language && x.status === y.status &&
    x.tags.join("\u0000") === y.tags.join("\u0000") && x.aiExcluded === y.aiExcluded && x.kind === y.kind
  );
}

export const draftOfPoem = (poem: PoemDraft): PoemDraft => ({
  title: poem.title,
  body: poem.body,
  language: poem.language ?? null,
  status: poem.status,
  tags: poem.tags,
  aiExcluded: poem.aiExcluded ?? false,
  kind: poem.kind ?? "POEM",
});

export interface SyncEngineOptions {
  db: OfflineDb;
  api: SyncApi;
  now?: () => Date;
  newId?: () => string;
}

const CURSOR = "cursor";
const OWNER = "owner";
const PROFILE = "profile";
const ID_MAP = "idMap";

/** Why a push stopped early. */
type Stop = "offline" | "signed-out" | "error";

export class SyncEngine {
  private readonly db: OfflineDb;
  private readonly api: SyncApi;
  private readonly now: () => Date;
  private readonly newId: () => string;
  private readonly statusListeners = new Set<(status: SyncStatus) => void>();
  private readonly eventListeners = new Set<(event: SyncEvent) => void>();
  private status: SyncStatus = { state: "synced", pending: 0, lastSyncedAt: null };
  /** The outbox entry being sent; local writes never fold into it. */
  private inFlight: number | null = null;
  private running: Promise<void> | null = null;
  private again = false;
  private accountKnown!: () => void;
  /** Reads wait for the signed-in account, so another account's leftovers are never shown. */
  private readonly account = new Promise<void>((resolve) => (this.accountKnown = resolve));

  constructor(options: SyncEngineOptions) {
    this.db = options.db;
    this.api = options.api;
    this.now = options.now ?? (() => new Date());
    this.newId = options.newId ?? (() => crypto.randomUUID());
  }

  // ---- status and events ----------------------------------------------------

  get currentStatus(): SyncStatus {
    return this.status;
  }

  onStatus(listener: (status: SyncStatus) => void): () => void {
    this.statusListeners.add(listener);
    listener(this.status);
    return () => this.statusListeners.delete(listener);
  }

  onEvent(listener: (event: SyncEvent) => void): () => void {
    this.eventListeners.add(listener);
    return () => this.eventListeners.delete(listener);
  }

  private emit(event: SyncEvent) {
    for (const listener of this.eventListeners) listener(event);
  }

  private async setStatus(patch: Partial<SyncStatus>) {
    const pending = await this.db.count("outbox");
    this.status = { ...this.status, ...patch, pending };
    for (const listener of this.statusListeners) listener(this.status);
  }

  /** The local copy belongs to one account; another account signing in starts afresh. */
  async useAccount(userId: string, displayName?: string): Promise<void> {
    const owner = await this.db.get("meta", OWNER);
    if (owner !== undefined && owner !== userId) await clearOfflineDb(this.db);
    await this.db.put("meta", userId, OWNER);
    if (displayName !== undefined) await this.db.put("meta", { id: userId, displayName }, PROFILE);
    await this.setStatus({});
    this.accountKnown();
  }

  /**
   * Whose copy this browser holds, so the app can open offline when the
   * server can't confirm the session. Undefined before the first sign-in
   * (or after signing out).
   */
  async storedAccount(): Promise<StoredAccount | undefined> {
    const owner = await this.db.get("meta", OWNER);
    if (owner === undefined || (await this.db.get("meta", CURSOR)) === undefined) return undefined;
    const profile = (await this.db.get("meta", PROFILE)) as StoredAccount | undefined;
    return profile?.id === owner ? profile : { id: owner as string, displayName: "" };
  }

  /** Before the first full download, lists would look empty: download first (no-op once done or offline). */
  async ensureDownloaded(): Promise<void> {
    await this.account;
    if ((await this.db.get("meta", CURSOR)) === undefined) await this.sync();
  }

  /** A poem newer than the last sync (made elsewhere moments ago), fetched and kept. */
  async fetchPoem(id: string): Promise<LocalPoem> {
    const poem = await this.api.getPoem(await this.resolveId(id));
    await this.remember(poem);
    return (await this.db.get("poems", poem.id)) ?? poem;
  }

  /**
   * Opening an item: the change feed holds back the last couple of seconds
   * (ADR 0004), so ask the server for this one directly. A newer copy replaces
   * the local one unless changes here are waiting to be sent; screens hear
   * about it as a server change. Fails quietly offline.
   */
  async refreshPoem(id: string): Promise<void> {
    const resolved = await this.resolveId(id);
    if (isLocalId(resolved) || !this.dueForRefresh(resolved)) return;
    const server = await this.api.getPoem(resolved).catch(() => null);
    if (!server || (await this.hasPendingChanges(resolved))) return;
    const local = await this.db.get("poems", resolved);
    if (local && local.revision >= server.revision) return;
    await this.storeServerPoem(server);
    this.emit({ type: "data-changed", source: "server" });
  }

  async refreshCollection(id: string): Promise<void> {
    const resolved = await this.resolveId(id);
    if (isLocalId(resolved) || !this.dueForRefresh(resolved)) return;
    const server = await this.api.getCollection(resolved).catch(() => null);
    if (!server || (await this.hasPendingChanges(resolved))) return;
    const local = await this.db.get("collections", resolved);
    if (local && local.revision >= server.revision) return;
    await this.storeServerCollection(server);
    this.emit({ type: "data-changed", source: "server" });
  }

  private readonly refreshedAt = new Map<string, number>();

  /** Screens re-read on every change (each autosave too): ask the server at most every 10 s per item. */
  private dueForRefresh(id: string): boolean {
    const now = Date.now();
    if (now - (this.refreshedAt.get(id) ?? 0) < 10_000) return false;
    this.refreshedAt.set(id, now);
    return true;
  }

  /** Keeps a poem fetched straight from the server (opened before it arrived in the feed). */
  async remember(poem: LocalPoem): Promise<void> {
    if (!(await this.hasPendingChanges(poem.id))) await this.storeServerPoem(poem);
  }

  /** After Delete forever succeeds on the server. */
  async forgetPoem(id: string): Promise<void> {
    const resolved = await this.resolveId(id);
    const tx = this.db.transaction(["poems", "outbox"], "readwrite");
    for (const entry of await tx.objectStore("outbox").index("byItem").getAll(resolved)) {
      await tx.objectStore("outbox").delete(entry.seq!);
    }
    await tx.objectStore("poems").delete(resolved);
    await tx.done;
    await this.setStatus({});
    this.emit({ type: "data-changed", source: "local" });
  }

  async forgetCollection(id: string): Promise<void> {
    const resolved = await this.resolveId(id);
    const tx = this.db.transaction(["collections", "outbox"], "readwrite");
    for (const entry of await tx.objectStore("outbox").index("byItem").getAll(resolved)) {
      await tx.objectStore("outbox").delete(entry.seq!);
    }
    await tx.objectStore("collections").delete(resolved);
    await tx.done;
    await this.setStatus({});
    this.emit({ type: "data-changed", source: "local" });
  }

  /** Signing out: nothing of the writer's stays in this browser. */
  async forget(): Promise<void> {
    await clearOfflineDb(this.db);
    this.status = { state: "synced", pending: 0, lastSyncedAt: null };
    for (const listener of this.statusListeners) listener(this.status);
    this.emit({ type: "data-changed", source: "local" });
  }

  // ---- reads -----------------------------------------------------------------

  /** Follows a local id to the server id it was given, if any. */
  async resolveId(id: string): Promise<string> {
    await this.account;
    if (!isLocalId(id)) return id;
    const map = ((await this.db.get("meta", ID_MAP)) ?? {}) as Record<string, string>;
    return map[id] ?? id;
  }

  async getPoem(id: string): Promise<LocalPoem | undefined> {
    return this.db.get("poems", await this.resolveId(id));
  }

  async allPoems(): Promise<LocalPoem[]> {
    await this.account;
    return this.db.getAll("poems");
  }

  async getCollection(id: string): Promise<LocalCollection | undefined> {
    return this.db.get("collections", await this.resolveId(id));
  }

  async allCollections(): Promise<LocalCollection[]> {
    await this.account;
    return this.db.getAll("collections");
  }

  async hasPendingChanges(itemId: string): Promise<boolean> {
    return (await this.db.countFromIndex("outbox", "byItem", itemId)) > 0;
  }

  // ---- local writes ----------------------------------------------------------

  async createPoem(draft: Partial<PoemDraft> = {}): Promise<LocalPoem> {
    const clientId = this.newId();
    const at = this.now().toISOString();
    const poem: LocalPoem = withCounts({
      id: localIdFor(clientId),
      clientId,
      title: draft.title ?? "",
      body: draft.body ?? "",
      language: draft.language ?? null,
      status: draft.status ?? "DRAFT",
      tags: draft.tags ?? [],
      aiExcluded: draft.aiExcluded ?? false,
      kind: draft.kind ?? "POEM",
      wordCount: 0,
      lineCount: 0,
      revision: 0,
      createdAt: at,
      updatedAt: at,
      writtenAt: at,
      deletedAt: null,
    });
    await this.write([["poems", poem]], { kind: "poem.create", itemId: poem.id });
    return poem;
  }

  /**
   * Saves the editor's text. `basedOn` is the text the editor last loaded or
   * saved; if the local copy no longer matches it, an edit arrived from
   * elsewhere: the editor's text is kept as a version (sent once online) and
   * LocalConflictError is thrown so the editor loads the latest.
   */
  async updatePoem(id: string, draft: PoemDraft, basedOn?: PoemDraft): Promise<LocalPoem> {
    const current = await this.requirePoem(id);
    if (basedOn && !sameDraft(draftOfPoem(current), basedOn)) {
      if (!sameDraft(draftOfPoem(current), draft) && !isLocalId(current.id)) {
        // Any revision below the current one makes the server keep it as a "conflict" version.
        await this.write([], { kind: "poem.keep", itemId: current.id, draft, revision: Math.max(0, current.revision - 1) });
      }
      throw new LocalConflictError();
    }
    const poem = withCounts({
      ...current,
      ...draft,
      aiExcluded: draft.aiExcluded ?? current.aiExcluded,
      kind: draft.kind ?? current.kind,
      updatedAt: this.now().toISOString(),
    });
    await this.write([["poems", poem]], { kind: "poem.update", itemId: poem.id });
    return poem;
  }

  async trashPoem(id: string): Promise<void> {
    const current = await this.requirePoem(id);
    const at = this.now().toISOString();
    await this.write([["poems", { ...current, deletedAt: at, updatedAt: at }]], { kind: "poem.trash", itemId: current.id });
  }

  async restorePoem(id: string): Promise<void> {
    const current = await this.requirePoem(id);
    const at = this.now().toISOString();
    await this.write([["poems", { ...current, deletedAt: null, updatedAt: at }]], {
      kind: "poem.restore",
      itemId: current.id,
    });
  }

  async createCollection(title = "", description = ""): Promise<LocalCollection> {
    const clientId = this.newId();
    const at = this.now().toISOString();
    const collection: LocalCollection = {
      id: localIdFor(clientId),
      clientId,
      title,
      description,
      sections: [{ id: this.newId(), title: "", poemIds: [] }],
      revision: 0,
      createdAt: at,
      updatedAt: at,
    };
    await this.write([["collections", collection]], { kind: "collection.create", itemId: collection.id });
    return collection;
  }

  /** Saves the whole structure, as the collection editor does. */
  /** Like updatePoem: `basedOn` is the structure the editor last saw; a mismatch throws LocalConflictError. */
  async updateCollection(id: string, rawBody: CollectionBody, rawBasedOn?: CollectionBody): Promise<LocalCollection> {
    const current = await this.requireCollection(id);
    // An editor may still hold temporary ids of poems that have since reached the server.
    const map = ((await this.db.get("meta", ID_MAP)) ?? {}) as Record<string, string>;
    const withServerIds = (c: CollectionBody): CollectionBody => ({
      ...c,
      sections: c.sections.map((s) => ({ ...s, poemIds: s.poemIds.map((p) => map[p] ?? p) })),
    });
    const body = withServerIds(rawBody);
    const basedOn = rawBasedOn && withServerIds(rawBasedOn);
    if (basedOn && JSON.stringify(collectionBody(current)) !== JSON.stringify(collectionBody(basedOn))) {
      throw new LocalConflictError();
    }
    const collection = { ...current, ...body, updatedAt: this.now().toISOString() };
    await this.write([["collections", collection]], { kind: "collection.update", itemId: collection.id });
    return collection;
  }

  /** Adds one poem without needing the latest revision (the poem editor's "Add to collection"). */
  async addPoemToCollection(id: string, poemId: string, sectionId: string | null = null): Promise<void> {
    const current = await this.requireCollection(id);
    const resolvedPoem = await this.resolveId(poemId);
    if (current.sections.some((section) => section.poemIds.includes(resolvedPoem))) return;
    const sections = current.sections.length > 0 ? current.sections : [{ id: this.newId(), title: "", poemIds: [] }];
    const target = Math.max(0, sectionId ? sections.findIndex((s) => s.id === sectionId) : sections.length - 1);
    const collection = {
      ...current,
      sections: sections.map((s, i) => (i === target ? { ...s, poemIds: [...s.poemIds, resolvedPoem] } : s)),
      updatedAt: this.now().toISOString(),
    };
    // A pending structure save already carries this change; otherwise send just the addition.
    const change: OutboxChange = (await this.hasPendingStructure(collection.id))
      ? { kind: "collection.update", itemId: collection.id }
      : { kind: "collection.addPoem", itemId: collection.id, poemId: resolvedPoem, sectionId: sections[target].id };
    await this.write([["collections", collection]], change);
  }

  async removePoemFromCollection(id: string, poemId: string): Promise<void> {
    const current = await this.requireCollection(id);
    const resolvedPoem = await this.resolveId(poemId);
    const collection = {
      ...current,
      sections: current.sections.map((s) => ({ ...s, poemIds: s.poemIds.filter((p) => p !== resolvedPoem) })),
      updatedAt: this.now().toISOString(),
    };
    const change: OutboxChange = (await this.hasPendingStructure(collection.id))
      ? { kind: "collection.update", itemId: collection.id }
      : { kind: "collection.removePoem", itemId: collection.id, poemId: resolvedPoem };
    await this.write([["collections", collection]], change);
  }

  private async hasPendingStructure(collectionId: string) {
    const entries = await this.db.getAllFromIndex("outbox", "byItem", collectionId);
    return entries.some(
      (e) => e.seq !== this.inFlight && (e.kind === "collection.create" || e.kind === "collection.update"),
    );
  }

  private async requirePoem(id: string) {
    const poem = await this.getPoem(id);
    if (!poem) throw new Error(`No local poem ${id}`);
    return poem;
  }

  private async requireCollection(id: string) {
    const collection = await this.getCollection(id);
    if (!collection) throw new Error(`No local collection ${id}`);
    return collection;
  }

  /**
   * Saves records and queues the change in one transaction. An update is
   * dropped when a create or update for the same item is already waiting
   * (and not being sent): that one will send the latest copy.
   */
  private async write(
    records: (["poems", LocalPoem] | ["collections", LocalCollection])[],
    change: OutboxChange,
  ): Promise<void> {
    const tx = this.db.transaction(["poems", "collections", "outbox"], "readwrite");
    for (const [store, value] of records) {
      if (store === "poems") await tx.objectStore("poems").put(value);
      else await tx.objectStore("collections").put(value);
    }
    const outbox = tx.objectStore("outbox");
    const waiting = (await outbox.index("byItem").getAll(change.itemId)).filter((e) => e.seq !== this.inFlight);
    const covered =
      (change.kind === "poem.update" && waiting.some((e) => e.kind === "poem.create" || e.kind === "poem.update")) ||
      (change.kind === "collection.update" && waiting.some((e) => e.kind === "collection.update"));
    if (!covered) await outbox.add({ ...change, createdAt: this.now().toISOString(), attempts: 0 } as OutboxEntry);
    await tx.done;
    await this.setStatus({});
    this.emit({ type: "data-changed", source: "local" });
  }

  // ---- sync ------------------------------------------------------------------

  /** Sends the outbox, then pulls. Calls while running are folded into one more run. */
  sync(): Promise<void> {
    if (this.running) {
      this.again = true;
      return this.running;
    }
    this.running = (async () => {
      try {
        do {
          this.again = false;
          await this.runOnce();
        } while (this.again);
      } finally {
        this.running = null;
      }
    })();
    return this.running;
  }

  /** The browser said it's offline: show it without waiting for a request to fail. */
  async markOffline(): Promise<void> {
    await this.setStatus({ state: "offline" });
  }

  private async runOnce() {
    await this.setStatus({ state: "syncing" });
    const stopped = await this.push();
    if (stopped) {
      await this.setStatus({ state: stopped });
      return;
    }
    try {
      await this.pull();
      await this.setStatus({ state: "synced", lastSyncedAt: this.now().toISOString() });
    } catch (error) {
      await this.setStatus({ state: stopReason(error) });
    }
  }

  private async push(): Promise<Stop | null> {
    for (;;) {
      const cursor = await this.db.transaction("outbox").store.openCursor();
      const entry = cursor?.value;
      if (!entry || entry.seq === undefined) return null;
      this.inFlight = entry.seq;
      try {
        await this.send(entry);
        await this.db.delete("outbox", entry.seq);
      } catch (error) {
        const stop = await this.handleFailure(entry, error);
        if (stop) return stop;
      } finally {
        this.inFlight = null;
      }
      this.emit({ type: "data-changed", source: "server" });
    }
  }

  /** Decides what a failed change means: stop for now, or drop it and carry on. */
  private async handleFailure(entry: OutboxEntry, error: unknown): Promise<Stop | null> {
    if (!(error instanceof ApiError)) return "error";
    if (error.isNetworkError) return "offline";
    if (error.isUnauthorized) return "signed-out";
    if (error.status >= 500 || error.status === 429) {
      await this.db.put("outbox", { ...entry, attempts: entry.attempts + 1 });
      return "error";
    }
    if (error.isConflict && entry.kind === "poem.update") {
      // The server kept this edit as a "From another tab or device" version.
      const server = await this.api.getPoem(entry.itemId);
      await this.db.put("poems", { ...server, conflictAt: this.now().toISOString() });
      await this.dropPending(entry.itemId, ["poem.update"]);
      this.emit({ type: "poem-conflict", id: entry.itemId });
      return null;
    }
    if (error.isConflict && entry.kind === "collection.update") {
      await this.db.put("collections", await this.api.getCollection(entry.itemId));
      await this.dropPending(entry.itemId, ["collection.update"]);
      this.emit({ type: "collection-reset", id: entry.itemId });
      return null;
    }
    // Deleted elsewhere, or no longer valid: drop it so the queue isn't stuck.
    await this.db.delete("outbox", entry.seq!);
    this.emit({ type: "change-rejected", change: entry, message: error.message });
    return null;
  }

  private async dropPending(itemId: string, kinds: OutboxEntry["kind"][]) {
    const tx = this.db.transaction("outbox", "readwrite");
    for (const entry of await tx.store.index("byItem").getAll(itemId)) {
      if (kinds.includes(entry.kind)) await tx.store.delete(entry.seq!);
    }
    await tx.done;
  }

  private async send(entry: OutboxEntry): Promise<void> {
    switch (entry.kind) {
      case "poem.create": {
        const local = await this.db.get("poems", entry.itemId);
        if (!local?.clientId) return;
        const { title, body, language, status, tags, aiExcluded, kind } = local;
        const server = await this.api.createPoem({
          title, body, language, status, tags, aiExcluded, kind, clientId: local.clientId, writtenAt: local.writtenAt,
        });
        await this.assignId("poem", local.id, server.id);
        await this.storeServerPoem(server);
        return;
      }
      case "poem.update": {
        const local = await this.db.get("poems", entry.itemId);
        if (!local || local.deletedAt) return;
        // aiExcluded and kind are undefined for a copy saved before the field existed: the server leaves them unchanged.
        const { title, body, language, status, tags, aiExcluded, kind } = local;
        await this.storeServerPoem(
          await this.api.updatePoem(local.id, { title, body, language, status, tags, aiExcluded, kind }, local.revision),
        );
        return;
      }
      case "poem.keep":
        try {
          await this.api.updatePoem(entry.itemId, entry.draft, entry.revision);
        } catch (error) {
          // The expected answer: the server kept the text as a version and said "conflict".
          if (!(error instanceof ApiError && error.isConflict)) throw error;
        }
        return;
      case "poem.trash":
        // No body comes back; a restore (needed before any edit) returns the new revision.
        await this.api.trashPoem(entry.itemId);
        return;
      case "poem.restore":
        await this.storeServerPoem(await this.api.restorePoem(entry.itemId));
        return;
      case "collection.create": {
        const local = await this.db.get("collections", entry.itemId);
        if (!local?.clientId) return;
        const server = await this.api.createCollection({
          title: local.title, description: local.description, clientId: local.clientId,
        });
        await this.assignId("collection", local.id, server.id);
        // The server starts with its own empty section: send the local structure next.
        if (local.sections.some((s) => s.poemIds.length > 0 || s.title) || local.sections.length > 1) {
          await this.db.add("outbox", { kind: "collection.update", itemId: server.id, createdAt: this.now().toISOString(), attempts: 0 });
        }
        await this.storeServerCollection(server);
        return;
      }
      case "collection.update": {
        const local = await this.db.get("collections", entry.itemId);
        if (!local) return;
        const body: CollectionBody = {
          title: local.title,
          description: local.description,
          // Poems still waiting for their server id can't be referenced yet; a later save adds them.
          sections: local.sections.map((s) => ({ ...s, poemIds: s.poemIds.filter((id) => !isLocalId(id)) })),
        };
        await this.storeServerCollection(await this.api.updateCollection(local.id, body, local.revision));
        return;
      }
      case "collection.addPoem":
        await this.storeServerCollection(await this.api.addPoemToCollection(entry.itemId, entry.poemId, entry.sectionId));
        return;
      case "collection.removePoem":
        await this.storeServerCollection(await this.api.removePoemFromCollection(entry.itemId, entry.poemId));
        return;
    }
  }

  /** The server's copy wins unless more local changes are waiting; then only its revision is taken. */
  private async storeServerPoem(server: LocalPoem) {
    const local = await this.db.get("poems", server.id);
    if (local && (await this.hasPendingOtherThanInFlight(server.id))) {
      await this.db.put("poems", { ...local, revision: server.revision, createdAt: server.createdAt });
    } else {
      await this.db.put("poems", { ...server, conflictAt: local?.conflictAt ?? null });
    }
  }

  private async storeServerCollection(server: LocalCollection) {
    const local = await this.db.get("collections", server.id);
    if (local && (await this.hasPendingOtherThanInFlight(server.id))) {
      await this.db.put("collections", { ...local, revision: server.revision, createdAt: server.createdAt });
    } else {
      await this.db.put("collections", server);
    }
  }

  private async hasPendingOtherThanInFlight(itemId: string) {
    const entries = await this.db.getAllFromIndex("outbox", "byItem", itemId);
    return entries.some((e) => e.seq !== this.inFlight);
  }

  /** Moves a local item to its server id everywhere: record, outbox, collections, id map. */
  private async assignId(kind: "poem" | "collection", localId: string, id: string) {
    const tx = this.db.transaction(["poems", "collections", "outbox", "meta"], "readwrite");
    if (kind === "poem") {
      const poem = await tx.objectStore("poems").get(localId);
      if (poem) {
        await tx.objectStore("poems").delete(localId);
        await tx.objectStore("poems").put({ ...poem, id });
      }
      let cursor = await tx.objectStore("collections").openCursor();
      while (cursor) {
        const c = cursor.value;
        if (c.sections.some((s) => s.poemIds.includes(localId))) {
          await cursor.update({
            ...c,
            sections: c.sections.map((s) => ({ ...s, poemIds: s.poemIds.map((p) => (p === localId ? id : p)) })),
          });
        }
        cursor = await cursor.continue();
      }
    } else {
      const collection = await tx.objectStore("collections").get(localId);
      if (collection) {
        await tx.objectStore("collections").delete(localId);
        await tx.objectStore("collections").put({ ...collection, id });
      }
    }
    let entries = await tx.objectStore("outbox").openCursor();
    while (entries) {
      const e = entries.value;
      const moved = { ...e, itemId: e.itemId === localId ? id : e.itemId } as OutboxEntry;
      if ("poemId" in moved && moved.poemId === localId) moved.poemId = id;
      if (moved.itemId !== e.itemId || ("poemId" in e && "poemId" in moved && moved.poemId !== e.poemId)) {
        await entries.update(moved);
      }
      entries = await entries.continue();
    }
    const map = ((await tx.objectStore("meta").get(ID_MAP)) ?? {}) as Record<string, string>;
    await tx.objectStore("meta").put({ ...map, [localId]: id }, ID_MAP);
    await tx.done;
    this.emit({ type: "id-assigned", kind, localId, id });
  }

  /** Applies the change feed until caught up. */
  private async pull(): Promise<void> {
    let since = ((await this.db.get("meta", CURSOR)) as string | undefined) ?? null;
    for (let page = 0; page < 10_000; page++) {
      let changes;
      try {
        changes = await this.api.changes(since);
      } catch (error) {
        if (error instanceof ApiError && error.status === 410 && since !== null) {
          await this.resetForFullDownload();
          since = null;
          continue;
        }
        throw error;
      }
      await this.apply(changes.poems, changes.collections, changes.deletions);
      await this.db.put("meta", changes.cursor, CURSOR);
      since = changes.cursor;
      if (changes.poems.length || changes.collections.length || changes.deletions.length) {
        this.emit({ type: "data-changed", source: "server" });
      }
      if (!changes.hasMore) return;
    }
  }

  private async apply(
    poems: LocalPoem[],
    collections: LocalCollection[],
    deletions: { kind: "POEM" | "COLLECTION"; id: string }[],
  ) {
    // One transaction: a local edit can't land between "is it pending?" and the write.
    const tx = this.db.transaction(["poems", "collections", "outbox"], "readwrite");
    const pending = new Set((await tx.objectStore("outbox").getAll()).map((e) => e.itemId));
    const poemStore = tx.objectStore("poems");
    const collectionStore = tx.objectStore("collections");
    for (const poem of poems) {
      // Made offline and not yet confirmed: the outbox will match it up by clientId.
      if (poem.clientId && (await poemStore.get(localIdFor(poem.clientId)))) continue;
      if (pending.has(poem.id)) continue;
      const local = await poemStore.get(poem.id);
      if (!local || poem.revision >= local.revision) {
        await poemStore.put({ ...poem, conflictAt: local?.conflictAt ?? null });
      }
    }
    for (const collection of collections) {
      if (collection.clientId && (await collectionStore.get(localIdFor(collection.clientId)))) continue;
      if (pending.has(collection.id)) continue;
      const local = await collectionStore.get(collection.id);
      if (!local || collection.revision >= local.revision) await collectionStore.put(collection);
    }
    for (const deletion of deletions) {
      const outbox = tx.objectStore("outbox");
      for (const entry of await outbox.index("byItem").getAll(deletion.id)) await outbox.delete(entry.seq!);
      if (deletion.kind === "POEM") {
        await poemStore.delete(deletion.id);
        let cursor = await collectionStore.openCursor();
        while (cursor) {
          const c = cursor.value;
          if (c.sections.some((s) => s.poemIds.includes(deletion.id))) {
            await cursor.update({
              ...c,
              sections: c.sections.map((s) => ({ ...s, poemIds: s.poemIds.filter((p) => p !== deletion.id) })),
            });
          }
          cursor = await cursor.continue();
        }
      } else {
        await collectionStore.delete(deletion.id);
      }
    }
    await tx.done;
  }

  /** The cursor is too old: drop everything that has no waiting changes and download again. */
  private async resetForFullDownload() {
    const pending = new Set((await this.db.getAll("outbox")).map((e) => e.itemId));
    const tx = this.db.transaction(["poems", "collections", "meta"], "readwrite");
    for (const key of await tx.objectStore("poems").getAllKeys()) {
      if (!pending.has(key)) await tx.objectStore("poems").delete(key);
    }
    for (const key of await tx.objectStore("collections").getAllKeys()) {
      if (!pending.has(key)) await tx.objectStore("collections").delete(key);
    }
    await tx.objectStore("meta").delete(CURSOR);
    await tx.done;
  }
}

/** A collection's structure, tidied the way the server stores it. */
export function collectionBody(c: CollectionBody): CollectionBody {
  return {
    title: c.title.trim(),
    description: c.description.trim(),
    sections: c.sections.map((s) => ({ id: s.id, title: s.title.trim(), poemIds: [...s.poemIds] })),
  };
}

function withCounts(poem: LocalPoem): LocalPoem {
  return { ...poem, wordCount: countWords(poem.body), lineCount: countLines(poem.body) };
}

function stopReason(error: unknown): Stop {
  if (error instanceof ApiError && error.isNetworkError) return "offline";
  if (error instanceof ApiError && error.isUnauthorized) return "signed-out";
  return "error";
}
