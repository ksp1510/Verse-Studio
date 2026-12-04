import "fake-indexeddb/auto";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render } from "@testing-library/react";
import type { ReactNode } from "react";
import { openOfflineDb } from "@/lib/offline/db";
import { OfflineSyncContext } from "@/lib/offline/provider";
import { SyncScheduler } from "@/lib/offline/scheduler";
import { SyncEngine } from "@/lib/offline/sync-engine";
import { FakeServer } from "./fake-server";

let databases = 0;

/**
 * A real sync engine on in-memory IndexedDB, talking to a fake server, for
 * component tests: screens behave as in the app, offline included.
 */
export async function setupStudio() {
  const server = new FakeServer();
  const db = await openOfflineDb(`component-test-${++databases}`);
  const engine = new SyncEngine({ db, api: server });
  await engine.useAccount("me");
  const sync = { engine, scheduler: new SyncScheduler({ engine, isOnline: () => server.online }), persistent: true };
  const client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });

  function renderWithStudio(ui: ReactNode) {
    return render(
      <QueryClientProvider client={client}>
        <OfflineSyncContext value={sync}>{ui}</OfflineSyncContext>
      </QueryClientProvider>,
    );
  }

  return { server, engine, sync, render: renderWithStudio };
}
