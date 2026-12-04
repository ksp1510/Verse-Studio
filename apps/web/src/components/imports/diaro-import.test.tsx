import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { ApiError } from "@/lib/api/client";
import type { ImportItem, ImportReport } from "@/lib/imports/api";
import { DiaroImport } from "./diaro-import";

const importDiaro = vi.hoisted(() => vi.fn());
vi.mock("@/lib/imports/api", () => ({ importDiaro: (...args: unknown[]) => importDiaro(...args) }));

function item(overrides: Partial<ImportItem>): ImportItem {
  return {
    sourceId: Math.random().toString(36),
    title: "Coldness",
    excerpt: "Cold wind",
    writtenAt: "2023-07-25T21:14:31Z",
    language: "en",
    status: "FINISHED",
    tags: ["posted"],
    action: "IMPORT",
    reason: null,
    poemId: null,
    ...overrides,
  };
}

const preview: ImportReport = {
  dryRun: true,
  imported: 2,
  alreadyImported: 0,
  skipped: 1,
  items: [
    item({}),
    item({ title: "", language: "gu", status: "DRAFT", tags: [], excerpt: "ક્ષિતિજ પર" }),
    item({ title: "The first", action: "SKIP", reason: "Empty entry", excerpt: "" }),
  ],
};

function renderImport() {
  const client = new QueryClient({ defaultOptions: { mutations: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <DiaroImport />
    </QueryClientProvider>,
  );
}

function choose(name = "Diaro_20261204_1.zip") {
  const file = new File(["PK"], name, { type: "application/zip" });
  fireEvent.change(screen.getByLabelText("Diaro backup"), { target: { files: [file] } });
  return file;
}

// No beforeEach reset: calling mockClear/mockReset on this mock makes Vitest 5 report
// the rejection in "shows why a file can't be read" as unhandled, although React Query
// handles it. Each test sets its own responses, and call assertions use unique files.

describe("DiaroImport", () => {
  it("previews, then imports on confirmation", async () => {
    importDiaro.mockResolvedValueOnce(preview).mockResolvedValueOnce({ ...preview, dryRun: false });
    renderImport();

    const file = choose();
    await vi.waitFor(() => expect(importDiaro).toHaveBeenCalledWith(file, true));
    expect(await screen.findByText(/to import/)).toHaveTextContent("2 poems to import, 1 skipped.");
    expect(screen.getByText("Will be imported (2)")).toBeInTheDocument();
    expect(screen.getByText("Untitled")).toBeInTheDocument();
    expect(screen.getByText("Empty entry")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Import 2 poems" }));
    expect(await screen.findByText("2 poems imported.")).toBeInTheDocument();
    expect(importDiaro).toHaveBeenLastCalledWith(file, false);
    expect(screen.getByRole("link", { name: "Open the library" })).toHaveAttribute("href", "/library?sort=written");
  });

  it("shows why a file can't be read", async () => {
    importDiaro.mockImplementation(() =>
      Promise.reject(
        new ApiError(400, "INVALID_IMPORT_FILE", "That isn't a Diaro backup. Export an unencrypted backup (.zip)."),
      ),
    );
    renderImport();
    choose("DiaroBackup.denc");
    expect(await screen.findByRole("alert")).toHaveTextContent("That isn't a Diaro backup.");
  });

  it("has nothing to do when everything was imported before", async () => {
    importDiaro.mockResolvedValue({
      ...preview,
      imported: 0,
      skipped: 0,
      alreadyImported: 1,
      items: [item({ action: "ALREADY_IMPORTED", poemId: "p1" })],
    });
    renderImport();
    choose();
    expect(await screen.findByRole("button", { name: "Nothing to import" })).toBeDisabled();
    expect(screen.getByText("Already in your library (1)")).toBeInTheDocument();
  });
});
