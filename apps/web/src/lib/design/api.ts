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
/** Photos are shrunk in the browser to this long side before upload (the server keeps no larger). */
export const PHOTO_SIDE = 1920;

/** The writer's own photo behind the text: shrunk, turned upright and stripped of its metadata first. */
export async function uploadBackgroundPhoto(id: string, file: File) {
  const form = new FormData();
  form.append("file", await shrinkPhoto(file), "photo.jpg");
  return apiFetch<Design>(`${BASE}/designs/${encodeURIComponent(id)}/background/photo`, { method: "POST", body: form });
}

/**
 * A JPEG of the photo at most {@link PHOTO_SIDE} on its long side. Drawing it on a canvas
 * applies the camera's rotation and leaves out the metadata (camera, where it was taken).
 */
export async function shrinkPhoto(file: File): Promise<Blob> {
  let bitmap: ImageBitmap;
  try {
    bitmap = await createImageBitmap(file, { imageOrientation: "from-image" });
  } catch {
    throw new PictureUnavailableError(
      "This browser couldn't open that photo. Save it as a JPEG or PNG and try again.",
    );
  }
  const factor = Math.min(1, PHOTO_SIDE / Math.max(bitmap.width, bitmap.height));
  const canvas = document.createElement("canvas");
  canvas.width = Math.max(1, Math.round(bitmap.width * factor));
  canvas.height = Math.max(1, Math.round(bitmap.height * factor));
  const ctx = canvas.getContext("2d");
  if (!ctx) throw new PictureUnavailableError("This browser couldn't prepare the photo.");
  ctx.fillStyle = "#ffffff"; // transparent PNGs become JPEGs on white
  ctx.fillRect(0, 0, canvas.width, canvas.height);
  ctx.drawImage(bitmap, 0, 0, canvas.width, canvas.height);
  bitmap.close();
  const blob = await new Promise<Blob | null>((resolve) => canvas.toBlob(resolve, "image/jpeg", 0.88));
  if (!blob) throw new PictureUnavailableError("This browser couldn't prepare the photo.");
  return blob;
}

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
