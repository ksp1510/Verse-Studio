import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { Autosaver, type SaveStatus } from "./autosaver";

function deferred() {
  let resolve!: () => void;
  let reject!: (error: unknown) => void;
  const promise = new Promise<void>((res, rej) => {
    resolve = res;
    reject = rej;
  });
  return { promise, resolve, reject };
}

const conflict = new Error("conflict");

function setup(save: (value: string) => Promise<void>) {
  const statuses: SaveStatus[] = [];
  const saver = new Autosaver<string>({
    save,
    onStatus: (s) => statuses.push(s),
    delay: 1000,
    retryDelay: 5000,
    isConflict: (e) => e === conflict,
  });
  return { saver, statuses };
}

beforeEach(() => vi.useFakeTimers());
afterEach(() => vi.useRealTimers());

describe("Autosaver", () => {
  it("saves once, after the writer pauses", async () => {
    const save = vi.fn().mockResolvedValue(undefined);
    const { saver, statuses } = setup(save);

    saver.update("a");
    await vi.advanceTimersByTimeAsync(500);
    saver.update("ab");
    await vi.advanceTimersByTimeAsync(999);
    expect(save).not.toHaveBeenCalled();

    await vi.advanceTimersByTimeAsync(1);
    expect(save).toHaveBeenCalledExactlyOnceWith("ab");
    expect(statuses).toEqual(["pending", "saving", "saved"]);
    expect(saver.hasUnsavedChanges).toBe(false);
  });

  it("never overlaps saves and saves what was typed during one", async () => {
    const first = deferred();
    const save = vi.fn().mockReturnValueOnce(first.promise).mockResolvedValue(undefined);
    const { saver } = setup(save);

    saver.update("one");
    await vi.advanceTimersByTimeAsync(1000);
    saver.update("one two");
    await vi.advanceTimersByTimeAsync(5000);
    expect(save).toHaveBeenCalledTimes(1);
    expect(saver.currentStatus).toBe("saving");

    first.resolve();
    await vi.advanceTimersByTimeAsync(0);
    expect(saver.currentStatus).toBe("pending");
    await vi.advanceTimersByTimeAsync(1000);
    expect(save).toHaveBeenLastCalledWith("one two");
    expect(save).toHaveBeenCalledTimes(2);
    expect(saver.currentStatus).toBe("saved");
  });

  it("retries after a failure", async () => {
    const save = vi.fn().mockRejectedValueOnce(new Error("offline")).mockResolvedValue(undefined);
    const { saver } = setup(save);

    saver.update("x");
    await vi.advanceTimersByTimeAsync(1000);
    expect(saver.currentStatus).toBe("error");
    expect(saver.hasUnsavedChanges).toBe(true);

    await vi.advanceTimersByTimeAsync(5000);
    expect(save).toHaveBeenCalledTimes(2);
    expect(saver.currentStatus).toBe("saved");
  });

  it("stops on a conflict until reset", async () => {
    const save = vi.fn().mockRejectedValueOnce(conflict).mockResolvedValue(undefined);
    const { saver } = setup(save);

    saver.update("mine");
    await vi.advanceTimersByTimeAsync(1000);
    expect(saver.currentStatus).toBe("conflict");

    saver.update("more");
    await vi.advanceTimersByTimeAsync(10_000);
    expect(save).toHaveBeenCalledTimes(1);

    saver.reset();
    expect(saver.currentStatus).toBe("saved");
    expect(saver.hasUnsavedChanges).toBe(false);
    saver.update("fresh");
    await vi.advanceTimersByTimeAsync(1000);
    expect(save).toHaveBeenLastCalledWith("fresh");
  });

  it("flush saves immediately and waits for in-flight saves", async () => {
    const first = deferred();
    const save = vi.fn().mockReturnValueOnce(first.promise).mockResolvedValue(undefined);
    const { saver } = setup(save);

    saver.update("a");
    await vi.advanceTimersByTimeAsync(1000);
    saver.update("ab");

    let flushed = false;
    const flushing = saver.flush().then(() => {
      flushed = true;
    });
    await vi.advanceTimersByTimeAsync(0);
    expect(flushed).toBe(false);

    first.resolve();
    await flushing;
    expect(save).toHaveBeenLastCalledWith("ab");
    expect(saver.hasUnsavedChanges).toBe(false);
  });

  it("does nothing after dispose", async () => {
    const save = vi.fn().mockResolvedValue(undefined);
    const { saver } = setup(save);
    saver.update("a");
    saver.dispose();
    await vi.advanceTimersByTimeAsync(5000);
    expect(save).not.toHaveBeenCalled();
  });
});
