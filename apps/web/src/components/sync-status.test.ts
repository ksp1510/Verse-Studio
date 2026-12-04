import { describe, expect, it } from "vitest";
import { describeSync } from "./sync-status";

const status = (state: Parameters<typeof describeSync>[0]["state"], pending = 0) => ({ state, pending, lastSyncedAt: null });

describe("describeSync", () => {
  it("says plainly whether work has reached the server", () => {
    expect(describeSync(status("synced"))).toEqual({ text: "All changes synced", tone: "ok" });
    expect(describeSync(status("synced", 2)).text).toBe("2 changes waiting");
    expect(describeSync(status("offline", 1))).toEqual({ text: "Offline · 1 change waiting", tone: "warn" });
    expect(describeSync(status("offline")).text).toBe("Offline");
    expect(describeSync(status("signed-out", 3)).text).toBe("Sign in again to sync · 3 changes waiting");
    expect(describeSync(status("error")).text).toBe("Can't reach the server, retrying");
  });
});
