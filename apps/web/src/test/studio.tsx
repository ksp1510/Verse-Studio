import "fake-indexeddb/auto";
import { QueryClientProvider, onlineManager } from "@tanstack/react-query";
import { render } from "@testing-library/react";
import { afterEach } from "vitest";
import { makeQueryClient } from "@/app/providers";
import type { ReactNode } from "react";
import { openOfflineDb } from "@/lib/offline/db";
import { OfflineSyncContext } from "@/lib/offline/provider";
import { SyncScheduler } from "@/lib/offline/scheduler";
import { SyncEngine } from "@/lib/offline/sync-engine";
import { FakeServer } from "./fake-server";

let databases = 0;

afterEach(() => onlineManager.setOnline(true));

/**
 * A real sync engine on in-memory IndexedDB, talking to a fake server, for
 * component tests: screens behave as in the app, offline included.
 */
export async function setupStudio() {
  const server = new FakeServer();
  /** The connection drops (or returns): the server and the browser both notice, as in real life. */
  const setOnline = (online: boolean) => {
    server.online = online;
    onlineManager.setOnline(online);
  };
  const db = await openOfflineDb(`component-test-${++databases}`);
  const engine = new SyncEngine({ db, api: server });
  await engine.useAccount("me");
  const sync = { engine, scheduler: new SyncScheduler({ engine, isOnline: () => server.online }), persistent: true };
  // The app's own defaults (they decide how screens behave offline), minus retries.
  const client = makeQueryClient();
  const defaults = client.getDefaultOptions();
  client.setDefaultOptions({ ...defaults, queries: { ...defaults.queries, retry: false } });

  function renderWithStudio(ui: ReactNode) {
    return render(
      <QueryClientProvider client={client}>
        <OfflineSyncContext value={sync}>{ui}</OfflineSyncContext>
      </QueryClientProvider>,
    );
  }

  return { server, engine, sync, setOnline, render: renderWithStudio };
}
