import { API_BASE, ApiError, apiFetch, CSRF_HEADER, csrfToken } from "@/lib/api/client";
import type { ApiEnvelope, Page } from "@/lib/api/types";
import { createSseParser } from "./sse";

/** Mirrors /api/v1/companion (docs/api-conventions.md, ADR 0005). */
export type ContextType = "NONE" | "POEM" | "COLLECTION";

export interface ConversationContext {
  type: ContextType;
  referenceId?: string | null;
}

export interface Conversation {
  id: string;
  title: string | null;
  context: ConversationContext;
  messageCount: number;
  createdAt: string;
  updatedAt: string;
}

export interface Reference {
  type: "POEM" | "COLLECTION";
  id: string;
  title: string;
}

export interface Message {
  id: string;
  role: "USER" | "ASSISTANT";
  content: string;
  references: Reference[];
  toolUses: { name: string; summary: string }[];
  clientMessageId: string | null;
  createdAt: string;
}

export interface ConversationDetail {
  conversation: Conversation;
  messages: Message[];
}

export interface TurnDone {
  conversation: Conversation;
  userMessage: Message;
  reply: Message;
  usage: { inputTokens: number; cachedInputTokens: number; outputTokens: number };
  replayed: boolean;
}

export interface CompanionSettings {
  enabled: boolean;
  available: boolean;
  /** Design backgrounds can be generated (the server has a Gemini key too). Missing on older servers. */
  imagesAvailable?: boolean;
}

export const companionKeys = {
  all: ["companion"] as const,
  conversations: () => [...companionKeys.all, "conversations"] as const,
  list: (size: number, about?: string) => [...companionKeys.conversations(), "list", size, about ?? null] as const,
  detail: (id: string) => [...companionKeys.conversations(), "detail", id] as const,
  settings: () => [...companionKeys.all, "settings"] as const,
  usage: () => [...companionKeys.all, "usage"] as const,
};

const BASE = "/companion";

/** @param about a poem or collection id: only conversations about it */
export function listConversations(size = 20, page = 0, about?: string) {
  const filter = about ? `&about=${encodeURIComponent(about)}` : "";
  return apiFetch<Page<Conversation>>(`${BASE}/conversations?page=${page}&size=${size}${filter}`);
}

export function getConversation(id: string) {
  return apiFetch<ConversationDetail>(`${BASE}/conversations/${encodeURIComponent(id)}`);
}

export function createConversation(context?: ConversationContext) {
  return apiFetch<Conversation>(`${BASE}/conversations`, { method: "POST", body: context ? { context } : {} });
}

export function updateConversation(id: string, patch: { title?: string; context?: ConversationContext }) {
  return apiFetch<Conversation>(`${BASE}/conversations/${encodeURIComponent(id)}`, { method: "PATCH", body: patch });
}

export function deleteConversation(id: string) {
  return apiFetch<void>(`${BASE}/conversations/${encodeURIComponent(id)}`, { method: "DELETE" });
}

export function getCompanionSettings() {
  return apiFetch<CompanionSettings>(`${BASE}/settings`);
}

export function updateCompanionSettings(enabled: boolean) {
  return apiFetch<CompanionSettings>(`${BASE}/settings`, { method: "PUT", body: { enabled } });
}

/** This month's usage (UTC calendar month). */
export interface CompanionUsage {
  available: boolean;
  month: string;
  calls: number;
  spentUsd: number;
  budgetUsd: number;
  budgetReached: boolean;
}

export function getCompanionUsage() {
  return apiFetch<CompanionUsage>(`${BASE}/usage`);
}

export interface SendInput {
  message: string;
  clientMessageId: string;
  thinkHarder?: boolean;
}

export interface StreamHandlers {
  onDelta?: (text: string) => void;
  onTool?: (label: string) => void;
  signal?: AbortSignal;
}

/** The reply stream ended before "done": the server still saves the reply; reload to see it. */
export const STREAM_INTERRUPTED = "STREAM_INTERRUPTED";

/**
 * Sends a message and streams the reply (ADR 0005 §6). Resolves with the saved
 * messages; rejects with an ApiError for errors before or during the reply.
 */
export async function sendMessage(conversationId: string, input: SendInput, handlers: StreamHandlers = {}) {
  const headers = new Headers({ Accept: "text/event-stream", "Content-Type": "application/json" });
  const token = await csrfToken();
  if (token) headers.set(CSRF_HEADER, token);
  let response: Response;
  try {
    response = await fetch(`${API_BASE}${BASE}/conversations/${encodeURIComponent(conversationId)}/messages`, {
      method: "POST",
      headers,
      body: JSON.stringify(input),
      credentials: "same-origin",
      signal: handlers.signal,
    });
  } catch {
    throw new ApiError(0, "NETWORK_ERROR", "Could not reach the server.");
  }

  if (!response.ok || !(response.headers.get("Content-Type") ?? "").includes("text/event-stream")) {
    let envelope: ApiEnvelope<unknown> | undefined;
    try {
      envelope = (await response.json()) as ApiEnvelope<unknown>;
    } catch {
      envelope = undefined;
    }
    throw new ApiError(
      response.status,
      envelope?.error?.code ?? "UNEXPECTED_RESPONSE",
      envelope?.error?.message ?? `Request failed with status ${response.status}.`,
      envelope?.error?.details ?? [],
      envelope?.error?.requestId,
    );
  }

  let done: TurnDone | undefined;
  let failure: ApiError | undefined;
  const parser = createSseParser(({ event, data }) => {
    const payload = JSON.parse(data);
    if (event === "delta") handlers.onDelta?.(payload.text);
    else if (event === "tool") handlers.onTool?.(payload.label);
    else if (event === "done") done = payload as TurnDone;
    else if (event === "error") failure = new ApiError(200, payload.code, payload.message);
  });

  const reader = response.body!.getReader();
  const decoder = new TextDecoder();
  try {
    for (;;) {
      const { done: finished, value } = await reader.read();
      if (finished) break;
      parser.feed(decoder.decode(value, { stream: true }));
    }
    parser.feed(decoder.decode());
    parser.end();
  } catch {
    throw new ApiError(0, STREAM_INTERRUPTED, "The connection dropped while the companion was answering.");
  }
  if (failure) throw failure;
  if (!done) throw new ApiError(0, STREAM_INTERRUPTED, "The connection dropped while the companion was answering.");
  return done;
}

/** What to tell the writer when a companion request fails. */
export function companionFailureMessage(error: unknown): string {
  if (!(error instanceof ApiError)) return "Something went wrong. Try again.";
  if (error.code === STREAM_INTERRUPTED) return "The connection dropped. The reply may still arrive; reloading…";
  if (error.code === "NEEDS_CONNECTION") return error.message;
  if (error.isNetworkError) return "Can't reach the server. Check your connection and try again.";
  if (error.code === "AI_DISABLED" || error.code === "AI_BUDGET_REACHED" || error.code === "AI_UNAVAILABLE") {
    return error.message;
  }
  if (error.status === 404) return "This conversation no longer exists.";
  return error.message || "Something went wrong. Try again.";
}
