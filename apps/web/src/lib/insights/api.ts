import { ApiError, apiFetch } from "@/lib/api/client";

/** Mirrors /api/v1/insights (ADR 0010). */

export interface Insights {
  totals: { poems: number; draft: number; revising: number; finished: number; words: number; languages: number; collections: number; posted: number; daysWrittenThisYear: number };
  activity: { days: { date: string; count: number }[]; currentStreak: number; longestStreak: number; activeDays: number };
  months: { month: string; poems: number; words: number }[];
  rhythm: { counts: number[][]; total: number };
  languages: { language: string; poems: number; words: number }[];
  tags: { tag: string; poems: number; recent: number; previous: number; rising: boolean }[];
  collections: { id: string; title: string; poems: number; draft: number; revising: number; finished: number; words: number }[];
  publishing: {
    posted: number;
    feed: number;
    story: number;
    withEngagement: number;
    likes: number;
    comments: number;
    saves: number;
    reach: number;
    top: { id: string; poemId: string; title: string; kind: "FEED" | "STORY"; postedAt: string; likes: number | null; comments: number | null; saves: number | null; reach: number | null; score: number }[];
    byLanguage: { key: string; posts: number; likes: number; score: number }[];
    byKind: { key: string; posts: number; likes: number; score: number }[];
  };
  timeline: { date: string; kind: string; text: string; href: string | null }[];
  noticed: { kind: string; text: string; href: string | null }[];
}

export const insightsKeys = {
  all: ["insights"] as const,
  get: (zone: string) => [...insightsKeys.all, zone] as const,
};

/** The browser's time zone, so days and evenings are the writer's own. */
export function browserZone(): string {
  return Intl.DateTimeFormat().resolvedOptions().timeZone || "UTC";
}

export function getInsights(zone: string) {
  return apiFetch<Insights>(`/insights?zone=${encodeURIComponent(zone)}`);
}

export function reflect(zone: string) {
  return apiFetch<{ reflection: string }>("/insights/reflection", { method: "POST", body: { zone } });
}

export function insightsFailureMessage(error: unknown): string {
  if (!(error instanceof ApiError)) return "Something went wrong. Try again.";
  if (error.code === "NEEDS_CONNECTION" || error.isNetworkError) return "This needs a connection. Try again when you're online.";
  switch (error.code) {
    case "AI_DISABLED":
      return "The companion is switched off. Turn it on in Settings → Preferences.";
    case "AI_BUDGET_REACHED":
      return "This month's companion budget has been reached.";
    case "AI_UNAVAILABLE":
      return "The companion couldn't be reached just now. Try again in a moment.";
  }
  return error.message || "Something went wrong. Try again.";
}
