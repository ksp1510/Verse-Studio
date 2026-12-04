import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { ApiError } from "@/lib/api/client";
import type { Poem } from "@/lib/poems/api";
import { PoemEditorRoute } from "./poem-editor";

const push = vi.fn();
vi.mock("next/navigation", () => ({
  useParams: () => ({ id: "p1" }),
  useRouter: () => ({ push, replace: vi.fn() }),
}));

const api = vi.hoisted(() => ({
  getPoem: vi.fn(),
  updatePoem: vi.fn(),
  trashPoem: vi.fn(),
}));
vi.mock("@/lib/collections/api", async (importOriginal) => ({
  ...(await importOriginal<typeof import("@/lib/collections/api")>()),
  collectionsContaining: () => Promise.resolve([]),
  listCollections: () => Promise.resolve({ items: [], page: 0, size: 100, totalItems: 0, totalPages: 0 }),
}));

vi.mock("@/lib/poems/api", async (importOriginal) => ({
  ...(await importOriginal<typeof import("@/lib/poems/api")>()),
  ...api,
}));

function poem(overrides: Partial<Poem> = {}): Poem {
  return {
    id: "p1",
    title: "Monsoon",
    body: "Rain on tin",
    language: "en",
    status: "DRAFT",
    tags: ["weather"],
    wordCount: 3,
    lineCount: 1,
    revision: 4,
    createdAt: "2026-12-01T10:00:00Z",
    updatedAt: "2026-12-01T10:00:00Z",
    deletedAt: null,
    writtenAt: "2026-12-01T10:00:00Z",
    ...overrides,
  };
}

function renderEditor() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <PoemEditorRoute />
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  Object.values(api).forEach((fn) => fn.mockReset());
  push.mockReset();
});

describe("PoemEditor", () => {
  it("autosaves edits with the current revision", async () => {
    api.getPoem.mockResolvedValue(poem());
    api.updatePoem.mockImplementation((_id: string, draft: Poem, revision: number) =>
      Promise.resolve(poem({ ...draft, revision: revision + 1, updatedAt: new Date().toISOString() })),
    );
    renderEditor();

    const body = await screen.findByLabelText("Poem");
    fireEvent.change(body, { target: { value: "Rain on tin roofs" } });
    expect(screen.getByRole("status")).toHaveTextContent("Unsaved changes");
    expect(screen.getByText("4 words · 1 lines")).toBeInTheDocument();

    await vi.waitFor(() => expect(api.updatePoem).toHaveBeenCalledTimes(1), { timeout: 3000 });
    expect(api.updatePoem).toHaveBeenCalledWith(
      "p1",
      { title: "Monsoon", body: "Rain on tin roofs", language: "en", status: "DRAFT", tags: ["weather"] },
      4,
    );
    await vi.waitFor(() => expect(screen.getByRole("status")).toHaveTextContent("Saved just now"));

    fireEvent.change(screen.getByLabelText("Title"), { target: { value: "Monsoon II" } });
    await vi.waitFor(() => expect(api.updatePoem).toHaveBeenCalledTimes(2), { timeout: 3000 });
    expect(api.updatePoem.mock.calls[1][2]).toBe(5);
  });

  it("stops and explains when the poem changed elsewhere", async () => {
    api.getPoem.mockResolvedValueOnce(poem()).mockResolvedValueOnce(poem({ body: "Their text", revision: 9 }));
    api.updatePoem.mockRejectedValue(new ApiError(409, "REVISION_CONFLICT", "changed"));
    renderEditor();

    fireEvent.change(await screen.findByLabelText("Poem"), { target: { value: "My text" } });
    expect(await screen.findByRole("alert", {}, { timeout: 3000 })).toHaveTextContent(
      "This poem was changed in another tab or on another device.",
    );
    expect(screen.getByLabelText("Poem")).toHaveAttribute("readonly");

    fireEvent.click(screen.getByRole("button", { name: "Load the latest version" }));
    await vi.waitFor(() => expect(screen.getByLabelText("Poem")).toHaveValue("Their text"));
    expect(screen.getByLabelText("Poem")).not.toHaveAttribute("readonly");
    expect(screen.queryByRole("alert")).not.toBeInTheDocument();
  });

  it("shows a poem in the trash read-only", async () => {
    api.getPoem.mockResolvedValue(poem({ deletedAt: "2026-12-02T10:00:00Z" }));
    renderEditor();

    expect(await screen.findByText("This poem is in the trash.")).toBeInTheDocument();
    expect(screen.queryByLabelText("Poem")).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Restore" })).toBeInTheDocument();
  });

  it("explains a missing poem", async () => {
    api.getPoem.mockRejectedValue(new ApiError(404, "NOT_FOUND", "Poem not found."));
    renderEditor();
    expect(await screen.findByRole("alert")).toHaveTextContent("This poem doesn't exist or was deleted.");
  });
});
