import { ApiError, apiFetch } from "@/lib/api/client";
import type { Engagement, Post, PostKind } from "./model";

/** Mirrors /api/v1/publishing (docs/api-conventions.md, ADR 0009). */

export const publishingKeys = {
  all: ["publishing"] as const,
  lists: () => [...publishingKeys.all, "list"] as const,
  list: (range?: { from: string; to: string }) => [...publishingKeys.lists(), range ?? "all"] as const,
  detail: (id: string) => [...publishingKeys.all, "detail", id] as const,
};

export interface PostChanges {
  designId: string | null;
  kind: PostKind;
  caption: string;
  hashtags: string[];
  altText: string;
  /** Slides 2 onward of a carousel. */
  slideAltTexts: string[];
  scheduledAt: string | null;
}

export interface CaptionSuggestion {
  caption: string;
  hashtags: string[];
}

const BASE = "/publishing";
const post = (id: string) => `${BASE}/posts/${encodeURIComponent(id)}`;

export function listPosts(range?: { from: string; to: string }) {
  const query = range ? `?from=${encodeURIComponent(range.from)}&to=${encodeURIComponent(range.to)}` : "";
  return apiFetch<Post[]>(`${BASE}/posts${query}`);
}

export function getPost(id: string) {
  return apiFetch<Post>(post(id));
}

export function createPost(body: { poemId: string; designId?: string | null; kind?: PostKind; scheduledAt?: string | null }) {
  return apiFetch<Post>(`${BASE}/posts`, { method: "POST", body });
}

export function updatePost(id: string, changes: PostChanges, expectedRevision: number) {
  return apiFetch<Post>(post(id), { method: "PUT", body: { ...changes, expectedRevision } });
}

export function approvePost(id: string) {
  return apiFetch<Post>(`${post(id)}/approve`, { method: "POST" });
}

export function markPosted(id: string, postUrl: string | null) {
  return apiFetch<Post>(`${post(id)}/posted`, { method: "POST", body: { postUrl } });
}

export function reopenPost(id: string) {
  return apiFetch<Post>(`${post(id)}/reopen`, { method: "POST" });
}

export function recordEngagement(id: string, numbers: Omit<Engagement, "updatedAt">) {
  return apiFetch<Post>(`${post(id)}/engagement`, { method: "PUT", body: numbers });
}

export function deletePost(id: string) {
  return apiFetch<void>(post(id), { method: "DELETE" });
}

export function suggestCaption(body: { poemId: string; designId: string | null; kind: PostKind }) {
  return apiFetch<CaptionSuggestion>(`${BASE}/captions`, { method: "POST", body });
}

export function publishingFailureMessage(error: unknown): string {
  if (!(error instanceof ApiError)) return "Something went wrong. Try again.";
  if (error.code === "NEEDS_CONNECTION" || error.isNetworkError) {
    return "This needs a connection. Try again when you're online.";
  }
  switch (error.code) {
    case "AI_DISABLED":
      return "The companion is switched off. Turn it on in Settings → Preferences.";
    case "AI_BUDGET_REACHED":
      return "This month's companion budget has been reached.";
    case "AI_UNAVAILABLE":
      return "The companion couldn't be reached just now. Try again in a moment.";
    case "POST_CLOSED":
      return "This post is marked as posted. Reopen it to change it.";
    case "REVISION_CONFLICT":
      return "This post was changed elsewhere. The latest version is shown.";
  }
  if (error.status === 404) return "That post or poem no longer exists.";
  return error.message || "Something went wrong. Try again.";
}
