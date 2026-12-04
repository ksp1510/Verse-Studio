import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { SyncEngine, SyncEvent, SyncState } from "./sync-engine";
import { SyncScheduler } from "./scheduler";

function fakeEngine(results: SyncState[]) {
  let listener: ((event: SyncEvent) => void) | undefined;
  let state: SyncState = "synced";
  const engine = {
    sync: vi.fn(async () => {
      state = results.shift() ?? "synced";
    }),
    markOffline: vi.fn(async () => undefined),
    onEvent: (l: (event: SyncEvent) => void) => {
      listener = l;
      return () => (listener = undefined);
    },
    get currentStatus() {
      return { state, pending: 0, lastSyncedAt: null };
    },
  };
  return { engine: engine as unknown as SyncEngine & typeof engine, emit: (e: SyncEvent) => listener?.(e) };
}

describe("SyncScheduler", () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => vi.useRealTimers());

  it("syncs at start, after local changes and on a timer", async () => {
    const { engine, emit } = fakeEngine([]);
    const target = new EventTarget();
    const scheduler = new SyncScheduler({ engine, target: target as Window, isOnline: () => true });
    scheduler.start();
    await vi.advanceTimersByTimeAsync(0);
    expect(engine.sync).toHaveBeenCalledTimes(1);

    emit({ type: "data-changed", source: "local" });
    emit({ type: "data-changed", source: "local" });
    emit({ type: "data-changed", source: "server" }); // not a reason to sync again
    await vi.advanceTimersByTimeAsync(500);
    expect(engine.sync).toHaveBeenCalledTimes(2);

    await vi.advanceTimersByTimeAsync(30_000);
    expect(engine.sync).toHaveBeenCalledTimes(3);
    scheduler.stop();
    await vi.advanceTimersByTimeAsync(60_000);
    expect(engine.sync).toHaveBeenCalledTimes(3);
  });

  it("catches up when the window regains focus, but not while backing off", async () => {
    const { engine } = fakeEngine([]);
    const target = new EventTarget();
    const scheduler = new SyncScheduler({ engine, target: target as Window, isOnline: () => true });
    scheduler.start();
    await vi.advanceTimersByTimeAsync(0);
    target.dispatchEvent(new Event("focus"));
    await vi.advanceTimersByTimeAsync(0);
    expect(engine.sync).toHaveBeenCalledTimes(2);
    scheduler.stop();

    const failing = fakeEngine(["error"]);
    const backingOff = new SyncScheduler({ engine: failing.engine, target: target as Window, isOnline: () => true });
    backingOff.start();
    await vi.advanceTimersByTimeAsync(0); // fails: next try in 2 s
    target.dispatchEvent(new Event("focus"));
    await vi.advanceTimersByTimeAsync(1_000);
    expect(failing.engine.sync).toHaveBeenCalledTimes(1);
    backingOff.stop();
  });

  it("backs off after failures and syncs at once when the connection returns", async () => {
    const { engine } = fakeEngine(["error", "error", "error"]);
    const target = new EventTarget();
    let online = true;
    const scheduler = new SyncScheduler({ engine, target: target as Window, isOnline: () => online });
    scheduler.start();
    await vi.advanceTimersByTimeAsync(0);
    await vi.advanceTimersByTimeAsync(2_000);
    expect(engine.sync).toHaveBeenCalledTimes(2);
    await vi.advanceTimersByTimeAsync(3_999);
    expect(engine.sync).toHaveBeenCalledTimes(2); // now waiting 4 s
    await vi.advanceTimersByTimeAsync(1);
    expect(engine.sync).toHaveBeenCalledTimes(3);

    online = false;
    target.dispatchEvent(new Event("offline"));
    expect(engine.markOffline).toHaveBeenCalled();
    await vi.advanceTimersByTimeAsync(120_000);
    const whileOffline = engine.sync.mock.calls.length;

    online = true;
    target.dispatchEvent(new Event("online"));
    await vi.advanceTimersByTimeAsync(0);
    expect(engine.sync).toHaveBeenCalledTimes(whileOffline + 1);
    scheduler.stop();
  });
});
