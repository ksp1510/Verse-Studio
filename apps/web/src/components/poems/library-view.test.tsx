import { act, fireEvent, screen } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { setupStudio } from "@/test/studio";
import { LibraryView } from "./library-view";

// The address lives in window.location; replace() changes it the way Next.js does, without a re-render.
vi.mock("next/navigation", () => ({
  usePathname: () => "/library",
  useSearchParams: () => new URLSearchParams(window.location.search),
  useRouter: () => ({ push: vi.fn(), replace: (url: string) => window.history.replaceState(null, "", url) }),
}));

beforeEach(() => window.history.replaceState(null, "", "/library"));
afterEach(() => vi.useRealTimers());

describe("Library filters", () => {
  it("keeps a filter chosen while the search is still waiting to apply", async () => {
    const { render } = await setupStudio();
    render(<LibraryView />);
    const search = await screen.findByLabelText("Search poems");

    vi.useFakeTimers();
    fireEvent.change(search, { target: { value: "rain" } });
    fireEvent.change(screen.getByLabelText("Status"), { target: { value: "DRAFT" } });
    await act(() => vi.advanceTimersByTimeAsync(400));

    const params = new URLSearchParams(window.location.search);
    expect(params.get("q")).toBe("rain");
    expect(params.get("status")).toBe("DRAFT");
  });
});
