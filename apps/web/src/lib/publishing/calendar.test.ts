import { describe, expect, it } from "vitest";
import { addMonths, dayKey, eveningOf, gridRange, monthGrid } from "./calendar";

describe("the month grid", () => {
  it("covers the month in whole weeks starting on Monday", () => {
    // December 2026 starts on a Tuesday and ends on a Thursday.
    const weeks = monthGrid({ year: 2026, month: 11 });
    expect(weeks).toHaveLength(5);
    expect(weeks.every((w) => w.length === 7)).toBe(true);
    expect(dayKey(weeks[0][0])).toBe("2026-11-30");
    expect(dayKey(weeks[0][1])).toBe("2026-12-01");
    expect(dayKey(weeks[4][6])).toBe("2027-01-03");
  });

  it("handles a month starting on Monday and February", () => {
    // February 2027 starts on a Monday and has exactly four weeks.
    const weeks = monthGrid({ year: 2027, month: 1 });
    expect(weeks).toHaveLength(4);
    expect(dayKey(weeks[0][0])).toBe("2027-02-01");
    expect(dayKey(weeks[3][6])).toBe("2027-02-28");
  });

  it("gives the range to ask the API for, and moves between months across years", () => {
    const range = gridRange({ year: 2026, month: 11 });
    expect(new Date(range.from).getDate()).toBe(30);
    expect(dayKey(new Date(range.to))).toBe("2027-01-04");
    expect(addMonths({ year: 2026, month: 11 }, 1)).toEqual({ year: 2027, month: 0 });
    expect(addMonths({ year: 2027, month: 0 }, -1)).toEqual({ year: 2026, month: 11 });
    expect(new Date(eveningOf(new Date(2026, 11, 12))).getHours()).toBe(18);
  });
});
