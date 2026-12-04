import "fake-indexeddb/auto";
import { describe, expect, it, vi } from "vitest";
import { ApiError } from "@/lib/api/client";
import { openOfflineDb } from "@/lib/offline/db";
import { SyncEngine } from "@/lib/offline/sync-engine";
import { FakeServer } from "@/test/fake-server";
import { currentUserOrOfflineCopy } from "./app-shell";

// A plain function rather than vi.fn(): the server's answer for the next call.
const auth = vi.hoisted(() => ({ current: (): Promise<unknown> => Promise.reject(new Error("not set")) }));
const answer = (user: object) => (auth.current = async () => user);
const fail = (error: ApiError) =>
  (auth.current = async () => {
    throw error;
  });
vi.mock("@/lib/auth/api", async (importOriginal) => ({
  ...(await importOriginal<typeof import("@/lib/auth/api")>()),
  fetchCurrentUser: () => auth.current(),
}));

let databases = 0;
async function engineWithCopy(copy: boolean) {
  const engine = new SyncEngine({ db: await openOfflineDb(`shell-${++databases}`), api: new FakeServer() });
  if (copy) {
    await engine.useAccount("u1", "Kishan");
    await engine.sync();
  }
  return engine;
}

describe("currentUserOrOfflineCopy", () => {
  it("is the signed-in writer when the server answers", async () => {
    answer({ id: "u1", email: "a@b.c", displayName: "Kishan" });
    expect(await currentUserOrOfflineCopy(await engineWithCopy(true))).toMatchObject({ id: "u1" });
  });

  it("opens this browser's copy when the server can't be reached", async () => {
    fail(new ApiError(0, "NETWORK_ERROR", "offline"));
    expect(await currentUserOrOfflineCopy(await engineWithCopy(true))).toEqual({
      id: "u1",
      displayName: "Kishan",
      offline: true,
    });
    fail(new ApiError(502, "BAD_GATEWAY", "API down"));
    expect(await currentUserOrOfflineCopy(await engineWithCopy(true))).toMatchObject({ offline: true });
  });

  it("still fails without a copy, or when the session is over", async () => {
    fail(new ApiError(0, "NETWORK_ERROR", "offline"));
    await expect(currentUserOrOfflineCopy(await engineWithCopy(false))).rejects.toMatchObject({ status: 0 });
    fail(new ApiError(401, "UNAUTHORIZED", "signed out"));
    await expect(currentUserOrOfflineCopy(await engineWithCopy(true))).rejects.toMatchObject({ status: 401 });
  });
});
