import { languages } from "@/lib/poems/format";

export const WEEKDAYS = ["Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"];
export const PARTS = ["Night", "Morning", "Afternoon", "Evening"];
export const PART_HOURS = ["midnight–6 am", "6 am–noon", "noon–6 pm", "6 pm–midnight"];

export function languageLabel(code: string): string {
  if (code === "und") return "No language set";
  return languages.find((l) => l.code === code)?.label ?? code;
}

/** Shade 0 to 4 for a day's activity: none, a little, some, more, a lot. */
export function level(count: number): 0 | 1 | 2 | 3 | 4 {
  if (count <= 0) return 0;
  if (count === 1) return 1;
  if (count <= 3) return 2;
  if (count <= 6) return 3;
  return 4;
}

/** Places each day (oldest first, yyyy-mm-dd) in a column (week) and row (weekday, Monday first). */
export function heatmapCells(days: { date: string; count: number }[]) {
  if (days.length === 0) return { cells: [], weeks: 0 };
  const weekday = (date: string) => (new Date(`${date}T12:00:00Z`).getUTCDay() + 6) % 7;
  const offset = weekday(days[0].date);
  const cells = days.map((day, i) => ({ ...day, column: Math.floor((offset + i) / 7), row: (offset + i) % 7 }));
  return { cells, weeks: cells.at(-1)!.column + 1 };
}

/** Month labels for the heatmap: the column where each month starts. */
export function monthStarts(cells: { date: string; column: number }[]): { column: number; label: string }[] {
  const out: { column: number; label: string }[] = [];
  for (const cell of cells) {
    if (cell.date.endsWith("-01") || out.length === 0) {
      const label = new Date(`${cell.date}T12:00:00Z`).toLocaleDateString(undefined, { month: "short", timeZone: "UTC" });
      if (out.at(-1)?.column !== cell.column) out.push({ column: cell.column, label });
    }
  }
  return out;
}

export function monthLabel(month: string, style: "short" | "long" = "short"): string {
  return new Date(`${month}-15T12:00:00Z`).toLocaleDateString(undefined, { month: style, year: style === "long" ? "numeric" : undefined, timeZone: "UTC" });
}
