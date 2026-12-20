import { API_BASE, ApiError, apiFetch } from "@/lib/api/client";
import { type BackgroundStyle, type Brand, type Design, type DesignStyle, type FontFamily, type Format, PictureUnavailableError } from "./model";

/** Mirrors /api/v1/design (docs/api-conventions.md, ADR 0008). */

export const designKeys = {
  all: ["design"] as const,
  list: (poemId?: string) => [...designKeys.all, "list", poemId ?? "all"] as const,
  detail: (id: string) => [...designKeys.all, "detail", id] as const,
  brand: () => [...designKeys.all, "brand"] as const,
};

export interface DesignChanges {
  name: string;
  format: Format;
  template: string;
  style: DesignStyle;
  lines: number[] | null;
  /** Missing (older copies): left as it is. */
  carousel?: boolean;
}

/** The companion's suggestion (DES-09), applied by the editor. */
export interface DesignSuggestion {
  lines: number[];
  template: string;
  font: FontFamily;
  background: string[];
  textColor: string;
  accentColor: string;
  reason: string;
}

const BASE = "/design";

export function listDesigns(poemId?: string) {
  return apiFetch<Design[]>(`${BASE}/designs${poemId ? `?poemId=${encodeURIComponent(poemId)}` : ""}`);
}

export function getDesign(id: string) {
  return apiFetch<Design>(`${BASE}/designs/${encodeURIComponent(id)}`);
}

export function createDesign(body: { poemId: string; name?: string; format?: Format; template?: string; style?: DesignStyle }) {
  return apiFetch<Design>(`${BASE}/designs`, { method: "POST", body });
}

export function updateDesign(id: string, changes: DesignChanges, expectedRevision: number) {
  return apiFetch<Design>(`${BASE}/designs/${encodeURIComponent(id)}`, {
    method: "PUT",
    body: { ...changes, expectedRevision },
  });
}

export function duplicateDesign(id: string) {
  return apiFetch<Design>(`${BASE}/designs/${encodeURIComponent(id)}/duplicate`, { method: "POST" });
}

export function deleteDesign(id: string) {
  return apiFetch<void>(`${BASE}/designs/${encodeURIComponent(id)}`, { method: "DELETE" });
}

export function getBrand() {
  return apiFetch<Brand>(`${BASE}/brand`);
}

export function saveBrand(brand: Brand) {
  return apiFetch<Brand>(`${BASE}/brand`, { method: "PUT", body: brand });
}

export function suggestDesign(poemId: string) {
  return apiFetch<DesignSuggestion>(`${BASE}/suggestions`, { method: "POST", body: { poemId } });
}

/** Paints a new background with Gemini (10–30 seconds), replacing any earlier one. */
export function generateBackground(id: string, idea?: string, style?: BackgroundStyle | null) {
  return apiFetch<Design>(`${BASE}/designs/${encodeURIComponent(id)}/background`, {
    method: "POST",
    body: { idea: idea?.trim() || null, style: style ?? null },
  });
}

export function setScrim(id: string, scrimOpacity: number) {
  return apiFetch<Design>(`${BASE}/designs/${encodeURIComponent(id)}/background`, { method: "PUT", body: { scrimOpacity } });
}

export function removeBackground(id: string) {
  return apiFetch<Design>(`${BASE}/designs/${encodeURIComponent(id)}/background`, { method: "DELETE" });
}

/** The picture itself; its id changes whenever it's replaced, so the browser may keep it. */
export function backgroundUrl(imageId: string) {
  return `${API_BASE}${BASE}/backgrounds/${encodeURIComponent(imageId)}`;
}

export function designFailureMessage(error: unknown): string {
  if (error instanceof PictureUnavailableError) return error.message;
  if (!(error instanceof ApiError)) return "Something went wrong. Try again.";
  if (error.code === "NEEDS_CONNECTION" || error.isNetworkError) {
    return "This needs a connection. Try again when you're online.";
  }
  switch (error.code) {
    case "AI_DISABLED":
      return "The companion is switched off. Turn it on in Settings → Preferences.";
    case "AI_IMAGES_REFUSED":
      return error.message;
    case "AI_BUDGET_REACHED":
      return "This month's companion budget has been reached.";
    case "AI_UNAVAILABLE":
      return "The companion couldn't be reached just now. Try again in a moment.";
    case "REVISION_CONFLICT":
      return "This design was changed elsewhere. The latest version is shown.";
  }
  if (error.status === 404) return "That design or poem no longer exists.";
  return error.message || "Something went wrong. Try again.";
}
