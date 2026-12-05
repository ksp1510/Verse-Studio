import { ApiError, apiFetch } from "@/lib/api/client";

/** Mirrors /api/v1/literary (docs/api-conventions.md, ADR 0007). */

export interface Point {
  quote: string;
  note: string;
}

export interface Analysis {
  summary: string;
  originality: { score: number; reason: string };
  imagery: Point[];
  sound: Point[];
  form: string;
  tone: string;
  /** Null when the model's choice wasn't really in the poem. */
  strongest: { quote: string; why: string } | null;
  toWorkOn: { quote: string; suggestion: string }[];
  titles: string[];
}

export interface KeptAnalysis {
  analysis: Analysis;
  model: string;
  createdAt: string;
  /** False once the poem's title or text changed since. */
  current: boolean;
}

export type ProposalKind = "REVISION" | "NEW_POEM";

export interface Proposal {
  id: string;
  conversationId: string;
  kind: ProposalKind;
  /** REVISION: the poem it revises; NEW_POEM: the poem it came from, if any. */
  poemId: string | null;
  title: string;
  body: string;
  language: string | null;
  note: string;
  status: "PENDING" | "APPLIED";
  resultPoemId: string | null;
  /** A pending revision whose poem was edited after it was proposed. */
  poemChanged: boolean;
  /** REVISION: the poem now. */
  current: { title: string; body: string; revision: number } | null;
  createdAt: string;
}

export type PromptKind = "THEME" | "FORM" | "REVISIT" | "WILDCARD";

export interface WritingPrompt {
  kind: PromptKind;
  title: string;
  prompt: string;
  /** REVISIT: the poem to return to. */
  poemId: string | null;
}

export interface InspirationSet {
  prompts: WritingPrompt[];
  createdAt: string;
}

export const literaryKeys = {
  all: ["literary"] as const,
  analysis: (poemId: string) => [...literaryKeys.all, "analysis", poemId] as const,
  proposals: (conversationId: string) => [...literaryKeys.all, "proposals", conversationId] as const,
  inspiration: () => [...literaryKeys.all, "inspiration"] as const,
};

/** Tools whose use means the conversation may have new proposals. */
export const PROPOSAL_TOOLS = ["propose_revision", "propose_new_poem"];

const BASE = "/literary";

export function getAnalysis(poemId: string) {
  return apiFetch<KeptAnalysis | null>(`${BASE}/poems/${encodeURIComponent(poemId)}/analysis`);
}

export function analysePoem(poemId: string) {
  return apiFetch<KeptAnalysis>(`${BASE}/poems/${encodeURIComponent(poemId)}/analysis`, { method: "POST" });
}

export function listProposals(conversationId: string) {
  return apiFetch<Proposal[]>(`${BASE}/proposals?conversationId=${encodeURIComponent(conversationId)}`);
}

export function applyProposal(id: string, expectedRevision?: number) {
  return apiFetch<Proposal>(`${BASE}/proposals/${encodeURIComponent(id)}/apply`, {
    method: "POST",
    body: expectedRevision === undefined ? {} : { expectedRevision },
  });
}

export function dismissProposal(id: string) {
  return apiFetch<void>(`${BASE}/proposals/${encodeURIComponent(id)}/dismiss`, { method: "POST" });
}

export function getInspiration() {
  return apiFetch<InspirationSet | null>(`${BASE}/inspiration`);
}

export function newInspiration() {
  return apiFetch<InspirationSet>(`${BASE}/inspiration`, { method: "POST" });
}

/** A message for a failed literary action. */
export function literaryFailureMessage(error: unknown): string {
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
    case "REVISION_CONFLICT":
      return "The poem changed while this was being applied. Try again.";
    case "PROPOSAL_CLOSED":
      return error.message;
  }
  if (error.status === 404) return "That poem is no longer available to the companion.";
  return error.message || "Something went wrong. Try again.";
}
