import { API_BASE, ApiError, apiFetch } from "@/lib/api/client";

/** Mirrors /api/v1/memory (docs/api-conventions.md, ADR 0006). */
export type MemoryKind = "ABOUT_ME" | "PREFERENCE" | "PROJECT" | "STYLE";
export type MemoryStatus = "ACTIVE" | "SUGGESTED";

export const KINDS: Record<MemoryKind, { label: string; hint: string }> = {
  ABOUT_ME: { label: "About me", hint: "Who you are: languages, background you choose to share" },
  PREFERENCE: { label: "Preferences", hint: "How you like feedback; forms you like or avoid" },
  PROJECT: { label: "Projects", hint: "What you're working on, and your goals" },
  STYLE: { label: "Style", hint: "Images, forms or themes you recognise as yours" },
};

export const MAX_MEMORY = 300;

export interface Memory {
  id: string;
  kind: MemoryKind;
  text: string;
  status: MemoryStatus;
  source: "WRITER" | "COMPANION";
  conversationId: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface MemoryStatusInfo {
  memoryEnabled: boolean;
  remembered: number;
  suggested: number;
  limit: number;
  /** Meaning search; null when the server doesn't have it. */
  index: { available: boolean; searchable: number; waiting: number; model: string } | null;
}

export const memoryKeys = {
  all: ["memory"] as const,
  status: () => [...memoryKeys.all, "status"] as const,
  memories: () => [...memoryKeys.all, "memories"] as const,
  list: (status: MemoryStatus) => [...memoryKeys.memories(), status] as const,
  suggestions: (conversationId: string) => [...memoryKeys.memories(), "SUGGESTED", conversationId] as const,
};

const BASE = "/memory";

export function getMemoryStatus() {
  return apiFetch<MemoryStatusInfo>(`${BASE}/status`);
}

export function updateMemorySettings(memoryEnabled: boolean) {
  return apiFetch<MemoryStatusInfo>(`${BASE}/settings`, { method: "PUT", body: { memoryEnabled } });
}

export function listMemories(status: MemoryStatus, conversationId?: string) {
  const about = conversationId ? `&conversationId=${encodeURIComponent(conversationId)}` : "";
  return apiFetch<Memory[]>(`${BASE}/memories?status=${status}${about}`);
}

export function addMemory(kind: MemoryKind, text: string) {
  return apiFetch<Memory>(`${BASE}/memories`, { method: "POST", body: { kind, text } });
}

/** Omitted fields are unchanged; `accept: true` remembers a suggestion. */
export function updateMemory(id: string, patch: { kind?: MemoryKind; text?: string; accept?: boolean }) {
  return apiFetch<Memory>(`${BASE}/memories/${encodeURIComponent(id)}`, { method: "PATCH", body: patch });
}

/** Deletes a memory, or dismisses a suggestion (it won't be suggested again). */
export function deleteMemory(id: string) {
  return apiFetch<void>(`${BASE}/memories/${encodeURIComponent(id)}`, { method: "DELETE" });
}

export function forgetEverything() {
  return apiFetch<void>(`${BASE}/memories?confirm=FORGET_EVERYTHING`, { method: "DELETE" });
}

export const memoryExportUrl = `${API_BASE}${BASE}/memories/export`;

export function memoryFailureMessage(error: unknown): string {
  if (!(error instanceof ApiError)) return "Something went wrong. Try again.";
  if (error.code === "NEEDS_CONNECTION" || error.isNetworkError) {
    return "This needs a connection. Try again when you're online.";
  }
  if (error.status === 404) return "That memory no longer exists.";
  return error.message || "Something went wrong. Try again.";
}
