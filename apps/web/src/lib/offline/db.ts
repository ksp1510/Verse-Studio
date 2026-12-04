import { type DBSchema, type IDBPDatabase, wrap } from "idb";
import type { Poem, PoemDraft } from "@/lib/poems/api";

/**
 * The browser's copy of the writer's work (ADR 0004). The server is the
 * source of truth; everything here can be rebuilt from the change feed.
 */

/** A collection's structure as stored locally; poems are looked up in the poems store. */
export interface LocalCollection {
  id: string;
  clientId: string | null;
  title: string;
  description: string;
  sections: { id: string; title: string; poemIds: string[] }[];
  revision: number;
  createdAt: string;
  updatedAt: string;
}

export interface LocalPoem extends Poem {
  clientId: string | null;
  /** Set when an offline edit lost to a newer one; the edit is kept as a version on the server. */
  conflictAt?: string | null;
}

/**
 * A change waiting for the server. Updates are markers: the text sent is
 * whatever the local copy holds when the change is sent, so typing ten
 * times offline sends one save.
 */
export type OutboxChange =
  | { kind: "poem.create"; itemId: string }
  | { kind: "poem.update"; itemId: string }
  /** Text that lost to a newer edit: sent against an old revision so the server keeps it as a version. */
  | { kind: "poem.keep"; itemId: string; draft: PoemDraft; revision: number }
  | { kind: "poem.trash"; itemId: string }
  | { kind: "poem.restore"; itemId: string }
  | { kind: "collection.create"; itemId: string }
  | { kind: "collection.update"; itemId: string }
  | { kind: "collection.addPoem"; itemId: string; poemId: string; sectionId: string | null }
  | { kind: "collection.removePoem"; itemId: string; poemId: string };

export type OutboxEntry = OutboxChange & {
  seq?: number;
  createdAt: string;
  attempts: number;
};

interface Schema extends DBSchema {
  poems: { key: string; value: LocalPoem };
  collections: { key: string; value: LocalCollection };
  outbox: { key: number; value: OutboxEntry; indexes: { byItem: string } };
  /** Small values: the sync cursor, whose data this is, local → server id mappings. */
  meta: { key: string; value: unknown };
}

export type OfflineDb = IDBPDatabase<Schema>;

export const DB_NAME = "verse-studio";
const VERSION = 1;

/** `factory` lets the app fall back to an in-memory IndexedDB where the browser won't store data. */
export function openOfflineDb(name = DB_NAME, factory: IDBFactory = indexedDB): Promise<OfflineDb> {
  const request = factory.open(name, VERSION);
  request.addEventListener("upgradeneeded", () => {
    const db = request.result;
    db.createObjectStore("poems", { keyPath: "id" });
    db.createObjectStore("collections", { keyPath: "id" });
    db.createObjectStore("outbox", { keyPath: "seq", autoIncrement: true }).createIndex("byItem", "itemId");
    db.createObjectStore("meta");
  });
  return wrap(request) as unknown as Promise<OfflineDb>;
}

/** Items made offline have a local id until the server gives them one. */
export const LOCAL_PREFIX = "local:";

export function isLocalId(id: string) {
  return id.startsWith(LOCAL_PREFIX);
}

export function localIdFor(clientId: string) {
  return `${LOCAL_PREFIX}${clientId}`;
}

/** Forgets everything (signing out, or another account signing in on this browser). */
export async function clearOfflineDb(db: OfflineDb) {
  const tx = db.transaction(["poems", "collections", "outbox", "meta"], "readwrite");
  await Promise.all([
    tx.objectStore("poems").clear(),
    tx.objectStore("collections").clear(),
    tx.objectStore("outbox").clear(),
    tx.objectStore("meta").clear(),
    tx.done,
  ]);
}
