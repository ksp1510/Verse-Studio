import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import type { Memory, MemoryStatusInfo } from "@/lib/memory/api";
import { setupStudio } from "@/test/studio";
import { MemoryPage } from "./memory-page";
import { MemorySuggestions } from "./memory-suggestions";

const api = vi.hoisted(() => ({
  getMemoryStatus: vi.fn(),
  updateMemorySettings: vi.fn(),
  listMemories: vi.fn(),
  addMemory: vi.fn(),
  updateMemory: vi.fn(),
  deleteMemory: vi.fn(),
  forgetEverything: vi.fn(),
}));
vi.mock("@/lib/memory/api", async (original) => ({ ...(await original<object>()), ...api }));

const memory = (id: string, kind: Memory["kind"], text: string, extra: Partial<Memory> = {}): Memory => ({
  id, kind, text, status: "ACTIVE", source: "WRITER", conversationId: null,
  createdAt: "2026-12-05T10:00:00Z", updatedAt: "2026-12-05T10:00:00Z", ...extra,
});

const status: MemoryStatusInfo = {
  memoryEnabled: true, remembered: 2, suggested: 1, limit: 200,
  index: { available: true, searchable: 41, waiting: 2, model: "text-embedding-3-small" },
};

const remembered = [memory("m1", "PREFERENCE", "Wants blunt feedback"), memory("m2", "PROJECT", "A monsoon chapbook")];
const suggestion = memory("s1", "STYLE", "Often writes about rain", { status: "SUGGESTED", source: "COMPANION", conversationId: "c1" });

beforeEach(() => {
  Object.values(api).forEach((fn) => fn.mockReset());
  api.getMemoryStatus.mockResolvedValue(status);
  api.listMemories.mockImplementation(async (s: string) => (s === "ACTIVE" ? remembered : [suggestion]));
  api.deleteMemory.mockResolvedValue(undefined);
});

describe("The Memory page", () => {
  it("shows what's remembered by kind, what's suggested, and meaning search", async () => {
    const { render } = await setupStudio();
    render(<MemoryPage />);

    expect(await screen.findByText("Wants blunt feedback")).toBeInTheDocument();
    expect(screen.getByText("2 of 200")).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Preferences" })).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Projects" })).toBeInTheDocument();
    const suggested = screen.getByRole("region", { name: "Suggested by the companion" });
    expect(within(suggested).getByText("Often writes about rain")).toBeInTheDocument();
    expect(screen.getByText(/41 poems/)).toBeInTheDocument();
    expect(screen.getByText(/2 poems new or changed/)).toBeInTheDocument();
    expect(screen.getByRole("checkbox", { name: /Use memories/ })).toBeChecked();
  });

  it("adds, edits and deletes a memory", async () => {
    api.addMemory.mockResolvedValue(memory("m3", "ABOUT_ME", "Writes in Gujarati"));
    api.updateMemory.mockResolvedValue(memory("m1", "STYLE", "Short lines"));
    const { render } = await setupStudio();
    render(<MemoryPage />);
    await screen.findByText("Wants blunt feedback");

    await userEvent.selectOptions(screen.getAllByRole("combobox", { name: "Kind" })[0], "ABOUT_ME");
    await userEvent.type(screen.getByLabelText("New memory"), "  Writes in Gujarati {Enter}");
    await waitFor(() => expect(api.addMemory).toHaveBeenCalledWith("ABOUT_ME", "Writes in Gujarati"));
    await waitFor(() => expect(screen.getByLabelText("New memory")).toHaveValue(""));

    await userEvent.click(screen.getByRole("button", { name: "Edit “Wants blunt feedback”" }));
    const row = screen.getByRole("textbox", { name: "Memory" });
    await userEvent.clear(row);
    await userEvent.type(row, "Short lines");
    await userEvent.click(screen.getByRole("button", { name: "Save" }));
    await waitFor(() => expect(api.updateMemory).toHaveBeenCalledWith("m1", { kind: "PREFERENCE", text: "Short lines" }));

    await userEvent.click(screen.getByRole("button", { name: "Delete “A monsoon chapbook”" }));
    await waitFor(() => expect(api.deleteMemory).toHaveBeenCalledWith("m2"));
  });

  it("forgets everything only after confirming", async () => {
    api.forgetEverything.mockResolvedValue(undefined);
    const confirm = vi.spyOn(window, "confirm").mockReturnValueOnce(false).mockReturnValueOnce(true);
    const { render } = await setupStudio();
    render(<MemoryPage />);
    const forget = await screen.findByRole("button", { name: "Forget everything" });

    await userEvent.click(forget);
    expect(api.forgetEverything).not.toHaveBeenCalled();
    await userEvent.click(forget);
    await waitFor(() => expect(api.forgetEverything).toHaveBeenCalled());
    expect(await screen.findByText("Everything is forgotten.")).toBeInTheDocument();
    expect(confirm).toHaveBeenCalledTimes(2);
    confirm.mockRestore();
  });

  it("switches memory off", async () => {
    api.updateMemorySettings.mockResolvedValue({ ...status, memoryEnabled: false });
    const { render } = await setupStudio();
    render(<MemoryPage />);
    const toggle = await screen.findByRole("checkbox", { name: /Use memories/ });
    await userEvent.click(toggle);
    await waitFor(() => expect(toggle).not.toBeChecked());
    expect(api.updateMemorySettings).toHaveBeenCalledWith(false);
  });

  it("says it needs a connection when offline", async () => {
    const { render, setOnline } = await setupStudio();
    setOnline(false);
    render(<MemoryPage />);
    expect(await screen.findByText(/memories live on the server/)).toBeInTheDocument();
    expect(api.getMemoryStatus).not.toHaveBeenCalled();
  });
});

describe("Suggestions in a conversation", () => {
  it("remembers a suggestion, edited first", async () => {
    api.updateMemory.mockResolvedValue({ ...suggestion, status: "ACTIVE" });
    const { render } = await setupStudio();
    render(<MemorySuggestions conversationId="c1" />);

    expect(await screen.findByText("Often writes about rain")).toBeInTheDocument();
    expect(api.listMemories).toHaveBeenCalledWith("SUGGESTED", "c1");
    await userEvent.click(screen.getByRole("button", { name: "Edit" }));
    const box = screen.getByRole("textbox", { name: "Memory" });
    await userEvent.clear(box);
    await userEvent.type(box, "Often writes about monsoon rain");
    await userEvent.click(screen.getByRole("button", { name: "Remember" }));
    await waitFor(() =>
      expect(api.updateMemory).toHaveBeenCalledWith("s1", { accept: true, text: "Often writes about monsoon rain" }),
    );
  });

  it("dismisses a suggestion, and shows nothing when none are waiting", async () => {
    const { render } = await setupStudio();
    const { unmount } = render(<MemorySuggestions conversationId="c1" />);
    await userEvent.click(await screen.findByRole("button", { name: "Dismiss" }));
    await waitFor(() => expect(api.deleteMemory).toHaveBeenCalledWith("s1"));
    unmount();

    api.listMemories.mockResolvedValue([]);
    render(<MemorySuggestions conversationId="c2" />);
    await waitFor(() => expect(api.listMemories).toHaveBeenCalledWith("SUGGESTED", "c2"));
    expect(screen.queryByRole("region", { name: "Suggested memories" })).not.toBeInTheDocument();
  });
});
