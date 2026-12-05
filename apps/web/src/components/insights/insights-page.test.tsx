import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { Insights } from "@/lib/insights/api";
import { setupStudio } from "@/test/studio";
import { InsightsPage } from "./insights-page";

vi.mock("next/navigation", () => ({ usePathname: () => "/insights", useRouter: () => ({ push: vi.fn(), replace: vi.fn() }) }));

const insights = vi.hoisted(() => ({ getInsights: vi.fn(), reflect: vi.fn() }));
vi.mock("@/lib/insights/api", async (original) => ({ ...(await original<object>()), ...insights }));

const companion = vi.hoisted(() => ({ getCompanionSettings: vi.fn() }));
vi.mock("@/lib/companion/api", async (original) => ({ ...(await original<object>()), ...companion }));

const days = Array.from({ length: 365 }, (_, i) => {
  const date = new Date(Date.UTC(2025, 11, 6 + i)).toISOString().slice(0, 10);
  return { date, count: i > 360 ? 2 : 0 };
});

const fixture: Insights = {
  totals: { poems: 12, draft: 5, revising: 2, finished: 5, words: 1234, languages: 2, collections: 1, posted: 2, daysWrittenThisYear: 40 },
  activity: { days, currentStreak: 4, longestStreak: 9, activeDays: 40 },
  months: Array.from({ length: 12 }, (_, i) => ({ month: `2026-${String(i + 1).padStart(2, "0")}`, poems: i, words: i * 10 })),
  rhythm: { counts: Array.from({ length: 7 }, (_, d) => [0, 0, 0, d === 6 ? 5 : 1]), total: 11 },
  languages: [
    { language: "gu", poems: 8, words: 900 },
    { language: "en", poems: 4, words: 334 },
  ],
  tags: [
    { tag: "rain", poems: 6, recent: 4, previous: 1, rising: true },
    { tag: "home", poems: 3, recent: 0, previous: 2, rising: false },
  ],
  collections: [{ id: "c1", title: "Weather Book", poems: 4, draft: 1, revising: 0, finished: 3, words: 400 }],
  publishing: {
    posted: 2, feed: 1, story: 1, withEngagement: 1, likes: 90, comments: 4, saves: 6, reach: 0,
    top: [{ id: "post1", poemId: "p1", title: "Monsoon", kind: "FEED", postedAt: "2026-11-01T10:00:00Z", likes: 90, comments: 4, saves: 6, reach: null, score: 116 }],
    byLanguage: [], byKind: [],
  },
  timeline: [{ date: "2026-01-02T10:00:00Z", kind: "FIRST_POEM", text: "First poem: “Monsoon”", href: "/write/p1" }],
  noticed: [{ kind: "RISING_TAG", text: "You've been writing about rain lately: 4 poems in the last three months.", href: "/library?tag=rain" }],
};

beforeEach(() => {
  companion.getCompanionSettings.mockResolvedValue({ enabled: true, available: true });
});
afterEach(() => vi.clearAllMocks());

describe("Creative Insights", () => {
  it("shows every section, with text alternatives for the charts", async () => {
    insights.getInsights.mockResolvedValue(fixture);
    const { render } = await setupStudio();
    render(<InsightsPage />);

    expect(await screen.findByText(/writing about rain lately/)).toBeInTheDocument();
    expect(insights.getInsights).toHaveBeenCalledWith(Intl.DateTimeFormat().resolvedOptions().timeZone);
    expect(screen.getByRole("link", { name: "See them →" })).toHaveAttribute("href", "/library?tag=rain");
    expect(screen.getByText("1,234")).toBeInTheDocument();
    expect(screen.getByRole("img", { name: /40 days with writing/ })).toBeInTheDocument();
    expect(screen.getByText(/Current streak:/).textContent).toContain("4 days");
    expect(screen.getByRole("table", { name: "Poems written per month" })).toBeInTheDocument();
    const rhythm = screen.getByRole("table", { name: /by day of the week/ });
    expect(within(within(rhythm).getByRole("row", { name: /Sun/ })).getByText("5")).toBeInTheDocument();
    expect(screen.getByText("ગુજરાતી (Gujarati)")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /^rain.*6.*rising/ })).toBeInTheDocument();
    expect(screen.getByRole("progressbar", { name: "Weather Book: poems finished" })).toHaveAttribute("aria-valuenow", "3");
    expect(within(screen.getByRole("table", { name: /reached people most/ })).getByRole("link", { name: "Monsoon" }))
      .toHaveAttribute("href", "/publishing/post1");
    expect(screen.getByRole("link", { name: "First poem: “Monsoon”" })).toHaveAttribute("href", "/write/p1");
  });

  it("asks the companion for a reflection", async () => {
    insights.getInsights.mockResolvedValue(fixture);
    insights.reflect.mockResolvedValue({ reflection: "You kept coming back to rain." });
    const { render } = await setupStudio();
    render(<InsightsPage />);
    const ask = await screen.findByRole("button", { name: "Ask the companion about this month" });
    await waitFor(() => expect(ask).toBeEnabled());
    await userEvent.click(ask);
    expect(await screen.findByText("You kept coming back to rain.")).toBeInTheDocument();
    expect(insights.reflect).toHaveBeenCalledTimes(1);
    expect(screen.getByRole("button", { name: "Ask again" })).toBeInTheDocument();
  });

  it("can't ask with the companion off, and shows an empty library kindly", async () => {
    companion.getCompanionSettings.mockResolvedValue({ enabled: false, available: true });
    insights.getInsights.mockResolvedValue(fixture);
    const { render } = await setupStudio();
    const view = render(<InsightsPage />);
    const ask = await screen.findByRole("button", { name: "Ask the companion about this month" });
    await waitFor(() => expect(ask).toBeDisabled());
    view.unmount();

    insights.getInsights.mockResolvedValue({ ...fixture, totals: { ...fixture.totals, poems: 0 } });
    const second = await setupStudio();
    second.render(<InsightsPage />);
    expect(await screen.findByText(/Nothing to show yet/)).toBeInTheDocument();
  });
});
