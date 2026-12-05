"use client";

import { useOfflineSync, useSyncStatus } from "@/lib/offline/provider";
import type { SyncStatus } from "@/lib/offline/sync-engine";
import { formatDateTime, relativeTime } from "@/lib/poems/format";

const plural = (n: number) => `${n} ${n === 1 ? "change" : "changes"}`;

export function describeSync(status: SyncStatus): { text: string; tone: "ok" | "busy" | "warn" } {
  const waiting = status.pending > 0 ? ` · ${plural(status.pending)} waiting` : "";
  switch (status.state) {
    case "offline":
      return { text: `Offline${waiting}`, tone: "warn" };
    case "syncing":
      return { text: "Syncing…", tone: "busy" };
    case "error":
      return { text: `Can't reach the server, retrying${waiting}`, tone: "warn" };
    case "signed-out":
      return { text: `Sign in again to sync${waiting}`, tone: "warn" };
    case "synced":
      return status.pending > 0
        ? { text: `${plural(status.pending)} waiting`, tone: "busy" }
        : { text: "All changes synced", tone: "ok" };
  }
}

const dot = { ok: "bg-emerald-500", busy: "bg-amber-400", warn: "bg-danger" } as const;

/** In the sidebar: whether everything has reached the server. */
export function SyncStatusIndicator() {
  const sync = useOfflineSync();
  const status = useSyncStatus();
  if (!sync || !status) return null;
  const { text, tone } = describeSync(status);

  return (
    <div className="flex items-start gap-2 text-xs text-muted" role="status" aria-live="polite">
      <span aria-hidden className={`mt-1 size-2 shrink-0 rounded-full ${dot[tone]}`} />
      {/* Wraps rather than truncating: "· 2 changes waiting" is the part that matters. */}
      <span
        className="min-w-0 flex-1"
        title={status.lastSyncedAt ? `Last synced ${formatDateTime(status.lastSyncedAt)}` : undefined}
      >
        {text}
        {status.state === "synced" && status.pending === 0 && status.lastSyncedAt && (
          <span className="sr-only">, last synced {relativeTime(status.lastSyncedAt)}</span>
        )}
      </span>
      {status.state !== "syncing" && status.state !== "signed-out" && (
        <button
          type="button"
          className="shrink-0 underline-offset-2 hover:text-foreground hover:underline"
          onClick={() => sync.scheduler.syncNow()}
        >
          Sync now
        </button>
      )}
      {status.state === "signed-out" && (
        <a href={`/login?next=${encodeURIComponent("/")}`} className="shrink-0 underline">
          Sign in
        </a>
      )}
    </div>
  );
}

/** The phone top bar's light: the colour, with the words for screen readers and on hover. */
export function SyncDot() {
  const status = useSyncStatus();
  if (!status) return null;
  const { text, tone } = describeSync(status);
  return (
    <span className="flex items-center" title={text}>
      <span aria-hidden className={`size-2.5 rounded-full ${dot[tone]}`} />
      <span className="sr-only">{text}</span>
    </span>
  );
}
