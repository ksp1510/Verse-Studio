import { describe, expect, it } from "vitest";
import { heatmapCells, languageLabel, level, monthStarts } from "./model";

describe("insights helpers", () => {
  it("lays out days by week and weekday, Monday first", () => {
    // 2026-12-03 is a Thursday: row 3 of the first week.
    const { cells, weeks } = heatmapCells([
      { date: "2026-12-03", count: 0 },
      { date: "2026-12-04", count: 1 },
      { date: "2026-12-05", count: 2 },
      { date: "2026-12-06", count: 0 },
      { date: "2026-12-07", count: 9 },
    ]);
    expect(cells.map((c) => [c.column, c.row])).toEqual([[0, 3], [0, 4], [0, 5], [0, 6], [1, 0]]);
    expect(weeks).toBe(2);
    expect(heatmapCells([]).weeks).toBe(0);
  });

  it("labels months where they start", () => {
    const { cells } = heatmapCells([
      { date: "2026-11-29", count: 0 },
      { date: "2026-11-30", count: 0 },
      { date: "2026-12-01", count: 0 },
    ]);
    expect(monthStarts(cells).map((m) => m.column)).toEqual([0, 1]);
  });

  it("shades activity and names languages", () => {
    expect([0, 1, 2, 3, 5, 12].map(level)).toEqual([0, 1, 2, 2, 3, 4]);
    expect(languageLabel("gu")).toBe("ગુજરાતી (Gujarati)");
    expect(languageLabel("und")).toBe("No language set");
    expect(languageLabel("fr")).toBe("fr");
  });
});
