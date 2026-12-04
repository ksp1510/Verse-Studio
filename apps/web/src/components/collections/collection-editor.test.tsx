import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import type { Collection } from "@/lib/collections/api";
import type { PoemSummary } from "@/lib/poems/api";
import { CollectionEditorRoute } from "./collection-editor";

vi.mock("next/navigation", () => ({
  useParams: () => ({ id: "c1" }),
  useRouter: () => ({ push: vi.fn(), replace: vi.fn() }),
}));

const api = vi.hoisted(() => ({ getCollection: vi.fn(), updateCollection: vi.fn() }));
vi.mock("@/lib/collections/api", async (importOriginal) => ({
  ...(await importOriginal<typeof import("@/lib/collections/api")>()),
  getCollection: (...args: unknown[]) => api.getCollection(...args),
  updateCollection: (...args: unknown[]) => api.updateCollection(...args),
}));

const poem = (id: string, title: string, extra: Partial<PoemSummary> = {}) =>
  ({ id, title, language: "en", deletedAt: null, ...extra }) as PoemSummary;

vi.mock("@/lib/poems/api", async (importOriginal) => ({
  ...(await importOriginal<typeof import("@/lib/poems/api")>()),
  listPoems: () =>
    Promise.resolve({ items: [poem("p1", "Rain"), poem("p3", "Wind")], page: 0, size: 50, totalItems: 2, totalPages: 1 }),
}));

const collection: Collection = {
  id: "c1",
  title: "Monsoon",
  description: "",
  sections: [{ id: "s1", title: "Before", poems: [poem("p1", "Rain"), poem("p2", "Old", { deletedAt: "2026-12-01T00:00:00Z" })] }],
  poemCount: 2,
  revision: 3,
  createdAt: "2026-12-01T00:00:00Z",
  updatedAt: "2026-12-01T00:00:00Z",
};

describe("CollectionEditorRoute", () => {
  it("reorders and adds poems, then saves the structure with the revision", async () => {
    api.getCollection.mockResolvedValue(collection);
    api.updateCollection.mockImplementation((_id: string, draft: Collection) =>
      Promise.resolve({ ...collection, ...draft, revision: 4 }),
    );
    const user = userEvent.setup();
    render(
      <QueryClientProvider client={new QueryClient()}>
        <CollectionEditorRoute />
      </QueryClientProvider>,
    );

    expect(await screen.findByDisplayValue("Monsoon")).toBeInTheDocument();
    expect(screen.getByText("In trash")).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "Move Rain down" }));
    await user.click(screen.getByRole("button", { name: "Add poems" }));
    const picker = screen.getByRole("complementary", { name: "Add poems" });
    expect(await within(picker).findByRole("button", { name: "Rain is in the collection" })).toBeDisabled();
    await user.click(within(picker).getByRole("button", { name: "Add Wind" }));

    await vi.waitFor(() => expect(api.updateCollection).toHaveBeenCalled(), { timeout: 3000 });
    const [id, draft, revision] = api.updateCollection.mock.lastCall!;
    expect(id).toBe("c1");
    expect(revision).toBe(3);
    expect(draft.sections[0].poems.map((p: PoemSummary) => p.id)).toEqual(["p2", "p1", "p3"]);
    expect(await screen.findByText(/^Saved/)).toBeInTheDocument();
  });
});
