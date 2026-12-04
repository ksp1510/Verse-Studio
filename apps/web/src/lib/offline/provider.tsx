"use client";

import { onlineManager, useQueryClient } from "@tanstack/react-query";
import { createContext, useContext, useEffect, useState, useSyncExternalStore, type ReactNode } from "react";
import { collectionKeys } from "@/lib/collections/api";
import { poemKeys } from "@/lib/poems/api";
import { DB_NAME, isLocalId, openOfflineDb } from "./db";
import { SyncScheduler } from "./scheduler";
import { httpSyncApi } from "./sync-api";
import { SyncEngine, type SyncStatus } from "./sync-engine";

export interface OfflineSync {
  engine: SyncEngine;
  scheduler: SyncScheduler;
  /** False when the browser won't store data and the copy lives only in memory. */
  persistent: boolean;
}

const SyncContext = createContext<OfflineSync | null>(null);

/**
 * Opens the local copy once per page load. Where the browser won't store data
 * (some private modes), an in-memory copy stands in: everything works, but
 * nothing survives closing the tab.
 */
async function openStorage() {
  try {
    return { db: await openOfflineDb(), persistent: true };
  } catch {
    const { indexedDB: memory } = await import("fake-indexeddb");
    return { db: await openOfflineDb(DB_NAME, memory), persistent: false };
  }
}

export function SyncProvider({ children }: { children: ReactNode }) {
  const [sync, setSync] = useState<OfflineSync | null>(null);

  useEffect(() => {
    let cancelled = false;
    void openStorage().then(({ db, persistent }) => {
      if (cancelled) return db.close();
      const engine = new SyncEngine({ db, api: httpSyncApi });
      setSync({ engine, scheduler: new SyncScheduler({ engine }), persistent });
    });
    return () => {
      cancelled = true;
    };
  }, []);

  return <OfflineSyncContext value={sync}>{children}</OfflineSyncContext>;
}

/** Provides an opened engine (the app's SyncProvider, or a test) and keeps screens fresh. */
export function OfflineSyncContext({ value, children }: { value: OfflineSync | null; children: ReactNode }) {
  const queryClient = useQueryClient();
  // Screens read the local copy through queries: re-read whenever it changes.
  useEffect(
    () =>
      value?.engine.onEvent((event) => {
        if (event.type !== "data-changed") return;
        void queryClient.invalidateQueries({ queryKey: poemKeys.all });
        void queryClient.invalidateQueries({ queryKey: collectionKeys.all });
      }),
    [value, queryClient],
  );
  return <SyncContext.Provider value={value}>{children}</SyncContext.Provider>;
}

export function useOfflineSync(): OfflineSync | null {
  return useContext(SyncContext);
}

/**
 * Starts syncing once the account is known (confirmed by the server, or the
 * one this browser's copy belongs to when offline); stops when the shell unmounts.
 */
export function useSyncForAccount(userId: string | undefined, displayName?: string) {
  const sync = useOfflineSync();
  useEffect(() => {
    if (!sync || !userId) return;
    let stopped = false;
    void sync.engine.useAccount(userId, displayName).then(() => {
      if (!stopped) sync.scheduler.start();
    });
    return () => {
      stopped = true;
      sync.scheduler.stop();
    };
  }, [sync, userId, displayName]);
}

/**
 * False while offline: the browser says so, or the last sync couldn't reach
 * the server. Online-only actions are disabled then.
 */
export function useOnline(): boolean {
  const browserOnline = useSyncExternalStore(
    (listener) => onlineManager.subscribe(listener),
    () => onlineManager.isOnline(),
    () => true,
  );
  const status = useSyncStatus();
  return browserOnline && status?.state !== "offline";
}

/** Tooltip for an action that needs the server, while offline. */
export const NEEDS_CONNECTION = "Needs a connection";

/**
 * The id an editor should keep using for `routeId`. Items made offline start
 * with a local id; when the server gives them a real one the address bar is
 * updated, but this keeps returning the id the editor opened with, so the
 * editor isn't remounted mid-sentence (the engine resolves either id).
 */
export function useStableId(kind: "poem" | "collection", routeId: string, path: (id: string) => string): string {
  const sync = useOfflineSync();
  const [aliases, setAliases] = useState<Record<string, string>>({});
  const id = aliases[routeId] ?? routeId;
  useEffect(() => {
    if (!sync) return;
    const opened = id;
    const moveTo = (serverId: string) => {
      setAliases((known) => ({ ...known, [serverId]: opened }));
      window.history.replaceState(window.history.state, "", path(serverId));
    };
    let live = true;
    const unsubscribe = sync.engine.onEvent((event) => {
      if (event.type === "id-assigned" && event.kind === kind && event.localId === opened) moveTo(event.id);
    });
    // It may have reached the server before this editor opened (a new item syncs within a second).
    if (isLocalId(opened)) {
      void sync.engine.resolveId(opened).then((resolved) => {
        if (live && resolved !== opened) moveTo(resolved);
      });
    }
    return () => {
      live = false;
      unsubscribe();
    };
  }, [sync, kind, path, id]);
  return id;
}

/** Opening a poem or collection: fetch what changed elsewhere now, not at the next timed sync. */
export function useSyncOnOpen(id: string): void {
  const sync = useOfflineSync();
  useEffect(() => {
    sync?.scheduler.syncNow();
  }, [sync, id]);
}

export function useSyncStatus(): SyncStatus | null {
  const sync = useOfflineSync();
  const [status, setStatus] = useState<SyncStatus | null>(null);
  useEffect(() => (sync ? sync.engine.onStatus(setStatus) : undefined), [sync]);
  return sync ? status : null;
}
