import { apiFetch } from "@/lib/api/client";
import type { PoemStatus } from "@/lib/poems/api";

/** Mirrors com.versestudio.imports.application.DiaroImportService. */
export type ImportAction = "IMPORT" | "ALREADY_IMPORTED" | "SKIP";

export interface ImportItem {
  sourceId: string;
  title: string;
  excerpt: string;
  writtenAt: string;
  language: string | null;
  status: PoemStatus;
  tags: string[];
  action: ImportAction;
  reason: string | null;
  poemId: string | null;
}

export interface ImportReport {
  dryRun: boolean;
  imported: number;
  alreadyImported: number;
  skipped: number;
  items: ImportItem[];
}

/** With dryRun the server only reports what it would do. */
export function importDiaro(file: File, dryRun: boolean) {
  const form = new FormData();
  form.append("file", file);
  return apiFetch<ImportReport>(`/imports/diaro?dryRun=${dryRun}`, { method: "POST", body: form });
}
