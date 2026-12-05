/** Month grids for the Content Calendar (PRD PUB-08), in the browser's time zone; weeks start on Monday. */

export interface Month {
  year: number;
  /** 0-based, like Date. */
  month: number;
}

export function monthOf(date: Date): Month {
  return { year: date.getFullYear(), month: date.getMonth() };
}

export function addMonths({ year, month }: Month, n: number): Month {
  const d = new Date(year, month + n, 1);
  return monthOf(d);
}

/** The weeks shown for a month: whole weeks, Monday to Sunday, covering every day of it. */
export function monthGrid({ year, month }: Month): Date[][] {
  const offset = (new Date(year, month, 1).getDay() + 6) % 7; // days shown from the previous month
  const days = new Date(year, month + 1, 0).getDate();
  const cells = Math.ceil((offset + days) / 7) * 7;
  const weeks: Date[][] = [];
  for (let i = 0; i < cells; i++) {
    if (i % 7 === 0) weeks.push([]);
    weeks.at(-1)!.push(new Date(year, month, 1 - offset + i));
  }
  return weeks;
}

/** The instants the grid covers, for the API's [from, to). */
export function gridRange(m: Month): { from: string; to: string } {
  const weeks = monthGrid(m);
  const first = weeks[0][0];
  const last = weeks.at(-1)!.at(-1)!;
  return {
    from: first.toISOString(),
    to: new Date(last.getFullYear(), last.getMonth(), last.getDate() + 1).toISOString(),
  };
}

/** A local calendar day as yyyy-mm-dd. */
export function dayKey(date: Date): string {
  const pad = (n: number) => String(n).padStart(2, "0");
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

/** The default time for a post planned on a day: 6 pm there. */
export function eveningOf(date: Date): string {
  return new Date(date.getFullYear(), date.getMonth(), date.getDate(), 18, 0).toISOString();
}

export const WEEKDAYS = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"];

export function monthLabel({ year, month }: Month): string {
  return new Date(year, month, 1).toLocaleDateString(undefined, { month: "long", year: "numeric" });
}

export function dayLabel(date: Date): string {
  return date.toLocaleDateString(undefined, { weekday: "long", day: "numeric", month: "long" });
}
