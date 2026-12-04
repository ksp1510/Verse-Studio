"use client";

import { createContext, useContext, useEffect, useState, type ReactNode } from "react";
import { openOfflineDb } from "./db";
import { SyncScheduler } from "./scheduler";
import { httpSyncApi } from "./sync-api";
import { SyncEngine, type SyncStatus } from "./sync-engine";

interface OfflineSync {
  engine: SyncEngine;
  scheduler: SyncScheduler;
}

const SyncContext = createContext<OfflineSync | null>(null);

/**
 * Opens the local copy once per page load. If the browser can't store data
 * (some private modes), the context stays null and the app works online only.
 */
export function SyncProvider({ children }: { children: ReactNode }) {
  const [sync, setSync] = useState<OfflineSync | null>(null);

  useEffect(() => {
    let cancelled = false;
    openOfflineDb()
      .then((db) => {
        if (cancelled) return db.close();
        const engine = new SyncEngine({ db, api: httpSyncApi });
        setSync({ engine, scheduler: new SyncScheduler({ engine }) });
      })
      .catch(() => undefined);
    return () => {
      cancelled = true;
    };
  }, []);

  return <SyncContext.Provider value={sync}>{children}</SyncContext.Provider>;
}

export function useOfflineSync(): OfflineSync | null {
  return useContext(SyncContext);
}

/** Starts syncing once the signed-in account is known; stops when the shell unmounts. */
export function useSyncForAccount(userId: string | undefined) {
  const sync = useOfflineSync();
  useEffect(() => {
    if (!sync || !userId) return;
    let stopped = false;
    void sync.engine.useAccount(userId).then(() => {
      if (!stopped) sync.scheduler.start();
    });
    return () => {
      stopped = true;
      sync.scheduler.stop();
    };
  }, [sync, userId]);
}

export function useSyncStatus(): SyncStatus | null {
  const sync = useOfflineSync();
  const [status, setStatus] = useState<SyncStatus | null>(null);
  useEffect(() => (sync ? sync.engine.onStatus(setStatus) : undefined), [sync]);
  return sync ? status : null;
}
