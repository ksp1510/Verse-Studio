import type { SyncEngine } from "./sync-engine";

/**
 * When to sync (ADR 0004): at start, when the browser comes back online,
 * shortly after each local change, and every 30 seconds. After a failure it
 * waits longer each time (2 s doubling to 1 min). Framework-free so it can
 * be tested with fake timers.
 */
export interface SchedulerOptions {
  engine: SyncEngine;
  target?: Pick<Window, "addEventListener" | "removeEventListener">;
  isOnline?: () => boolean;
  interval?: number;
  debounce?: number;
}

const MIN_BACKOFF = 2_000;
const MAX_BACKOFF = 60_000;

export class SyncScheduler {
  private readonly engine: SyncEngine;
  private readonly target: Pick<Window, "addEventListener" | "removeEventListener">;
  private readonly isOnline: () => boolean;
  private readonly interval: number;
  private readonly debounce: number;
  private timer: ReturnType<typeof setTimeout> | undefined;
  private ticker: ReturnType<typeof setInterval> | undefined;
  private backoff = 0;
  private stopped = true;
  private unsubscribe: (() => void) | undefined;

  constructor(options: SchedulerOptions) {
    this.engine = options.engine;
    this.target = options.target ?? window;
    this.isOnline = options.isOnline ?? (() => navigator.onLine);
    this.interval = options.interval ?? 30_000;
    this.debounce = options.debounce ?? 500;
  }

  start(): void {
    if (!this.stopped) return;
    this.stopped = false;
    this.target.addEventListener("online", this.onOnline);
    this.target.addEventListener("offline", this.onOffline);
    this.target.addEventListener("focus", this.onFocus);
    this.unsubscribe = this.engine.onEvent((event) => {
      if (event.type === "data-changed" && event.source === "local") this.schedule(this.debounce);
    });
    this.ticker = setInterval(() => {
      if (this.backoff === 0) this.schedule(0);
    }, this.interval);
    this.schedule(0);
  }

  stop(): void {
    this.stopped = true;
    this.target.removeEventListener("online", this.onOnline);
    this.target.removeEventListener("offline", this.onOffline);
    this.target.removeEventListener("focus", this.onFocus);
    this.unsubscribe?.();
    clearTimeout(this.timer);
    clearInterval(this.ticker);
  }

  /** Sync as soon as possible (e.g. the writer pressed "Sync now"). */
  syncNow(): void {
    this.backoff = 0;
    this.schedule(0);
  }

  private readonly onOnline = () => this.syncNow();

  /** Back to this window (perhaps after writing on another device): catch up now, unless backing off. */
  private readonly onFocus = () => {
    if (this.backoff === 0) this.schedule(0);
  };

  private readonly onOffline = () => {
    clearTimeout(this.timer);
    void this.engine.markOffline();
  };

  private schedule(delay: number) {
    if (this.stopped) return;
    clearTimeout(this.timer);
    this.timer = setTimeout(() => void this.run(), delay);
  }

  private async run() {
    if (this.stopped) return;
    if (!this.isOnline()) {
      await this.engine.markOffline();
      return; // the "online" event starts the next run
    }
    await this.engine.sync();
    const { state } = this.engine.currentStatus;
    if (state === "error" || state === "offline") {
      this.backoff = Math.min(MAX_BACKOFF, this.backoff ? this.backoff * 2 : MIN_BACKOFF);
      this.schedule(this.backoff);
    } else {
      this.backoff = 0;
    }
  }
}
