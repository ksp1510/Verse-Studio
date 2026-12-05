import type { PoemStatus, VersionKind } from "./api";

export const statusLabels: Record<PoemStatus, string> = {
  DRAFT: "Draft",
  REVISING: "Revising",
  FINISHED: "Finished",
};

export const versionKindLabels: Record<VersionKind, string> = {
  AUTO: "Autosaved",
  MANUAL: "Saved",
  BEFORE_RESTORE: "Before restore",
  BEFORE_COMPANION: "Before the companion's edit",
  CONFLICT: "From another tab or device",
};

/** Language codes offered in the editor. `lang` drives fonts, spellcheck and screen readers. */
export const languages = [
  { code: "en", label: "English" },
  { code: "gu", label: "ગુજરાતી (Gujarati)" },
  { code: "hi", label: "हिन्दी (Hindi)" },
] as const;

export function displayTitle(title: string): string {
  return title.trim() || "Untitled";
}

const UNITS: [Intl.RelativeTimeFormatUnit, number][] = [
  ["year", 365 * 24 * 3600],
  ["month", 30 * 24 * 3600],
  ["week", 7 * 24 * 3600],
  ["day", 24 * 3600],
  ["hour", 3600],
  ["minute", 60],
];

/** "just now", "5 minutes ago", "yesterday"… */
export function relativeTime(iso: string, now: Date = new Date()): string {
  const seconds = Math.round((new Date(iso).getTime() - now.getTime()) / 1000);
  if (Math.abs(seconds) < 45) return "just now";
  const format = new Intl.RelativeTimeFormat("en", { numeric: "auto" });
  for (const [unit, size] of UNITS) {
    if (Math.abs(seconds) >= size) return format.format(Math.round(seconds / size), unit);
  }
  return format.format(Math.round(seconds / 60), "minute");
}

export function formatDate(iso: string): string {
  return new Intl.DateTimeFormat("en", { dateStyle: "medium" }).format(new Date(iso));
}

export function formatDateTime(iso: string): string {
  return new Intl.DateTimeFormat("en", { dateStyle: "medium", timeStyle: "short" }).format(new Date(iso));
}
