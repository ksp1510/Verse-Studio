export type SaveStatus = "saved" | "pending" | "saving" | "error" | "conflict";

export interface AutosaverOptions<T> {
  save: (value: T) => Promise<void>;
  onStatus: (status: SaveStatus) => void;
  /** Wait this long after the last change before saving. */
  delay?: number;
  /** After a failed save, try again after this long. */
  retryDelay?: number;
  /** A conflict stops autosaving until reset(): retrying would fail the same way. */
  isConflict?: (error: unknown) => boolean;
}

/**
 * Debounced, strictly sequential saving: at most one save is in flight, and
 * changes made during a save are saved after it. Framework-free so it can be
 * tested with fake timers; the editor wraps it in a hook.
 */
export class Autosaver<T> {
  private status: SaveStatus = "saved";
  private latest: T | undefined;
  private dirty = false;
  private inFlight: Promise<void> | undefined;
  private timer: ReturnType<typeof setTimeout> | undefined;
  private stopped = false;
  private readonly delay: number;
  private readonly retryDelay: number;

  constructor(private readonly options: AutosaverOptions<T>) {
    this.delay = options.delay ?? 1200;
    this.retryDelay = options.retryDelay ?? 5000;
  }

  get currentStatus(): SaveStatus {
    return this.status;
  }

  /** True while there is text the server does not have yet. */
  get hasUnsavedChanges(): boolean {
    return this.dirty || this.inFlight !== undefined;
  }

  update(value: T): void {
    if (this.stopped) return;
    this.latest = value;
    this.dirty = true;
    if (!this.inFlight) this.setStatus("pending");
    this.schedule(this.delay);
  }

  /** Saves now (e.g. Ctrl+S, before restoring a version) and resolves once everything is saved. */
  async flush(): Promise<void> {
    this.clearTimer();
    while (!this.stopped && (this.inFlight || this.dirty)) {
      if (this.inFlight) {
        await this.inFlight;
      } else {
        await this.run();
      }
      if (this.status === "error") return;
    }
  }

  /** Forget unsaved changes and resume autosaving, e.g. after loading the server's latest text. */
  reset(): void {
    this.clearTimer();
    this.dirty = false;
    this.stopped = false;
    this.latest = undefined;
    this.setStatus("saved");
  }

  dispose(): void {
    this.clearTimer();
    this.stopped = true;
  }

  private schedule(ms: number) {
    this.clearTimer();
    this.timer = setTimeout(() => void this.run(), ms);
  }

  private clearTimer() {
    if (this.timer !== undefined) clearTimeout(this.timer);
    this.timer = undefined;
  }

  private run(): Promise<void> {
    if (this.stopped || !this.dirty) return Promise.resolve();
    if (this.inFlight) return this.inFlight;

    const value = this.latest as T;
    this.dirty = false;
    this.setStatus("saving");

    this.inFlight = this.options
      .save(value)
      .then(
        () => {
          this.inFlight = undefined;
          if (this.dirty) {
            this.setStatus("pending");
            this.schedule(this.delay);
          } else {
            this.setStatus("saved");
          }
        },
        (error: unknown) => {
          this.inFlight = undefined;
          this.dirty = true;
          if (this.options.isConflict?.(error)) {
            this.stopped = true;
            this.clearTimer();
            this.setStatus("conflict");
            return;
          }
          this.setStatus("error");
          this.schedule(this.retryDelay);
        },
      );
    return this.inFlight;
  }

  private setStatus(status: SaveStatus) {
    if (status === this.status) return;
    this.status = status;
    this.options.onStatus(status);
  }
}
