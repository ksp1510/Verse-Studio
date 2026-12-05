import { act, fireEvent, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import type { Message, StreamHandlers, TurnDone } from "@/lib/companion/api";
import type { PoemDraft } from "@/lib/poems/api";
import { setupStudio } from "@/test/studio";
import { PoemEditorRoute } from "@/components/poems/poem-editor";
import { CompanionSettings } from "@/components/settings/companion-settings";

const route = vi.hoisted(() => ({ id: "p1" }));
vi.mock("next/navigation", () => ({
  usePathname: () => `/write/${encodeURIComponent(route.id)}`,
  useRouter: () => ({ push: vi.fn(), replace: vi.fn() }),
}));

const api = vi.hoisted(() => ({
  getConversation: vi.fn(),
  sendMessage: vi.fn(),
  createConversation: vi.fn(),
  listConversations: vi.fn(),
  getCompanionSettings: vi.fn(),
  updateCompanionSettings: vi.fn(),
  getCompanionUsage: vi.fn(),
}));
vi.mock("@/lib/companion/api", async (original) => ({ ...(await original<object>()), ...api }));

const conversation = (id: string, referenceId: string) => ({
  id, title: null, context: { type: "POEM" as const, referenceId }, messageCount: 0,
  createdAt: "2026-12-05T10:00:00Z", updatedAt: "2026-12-05T10:00:00Z",
});

function message(role: Message["role"], content: string, clientMessageId: string | null = null): Message {
  return { id: `${role}-${content}`, role, content, references: [], toolUses: [], clientMessageId, createdAt: "2026-12-05T10:00:00Z" };
}

const monsoon: PoemDraft = { title: "Monsoon", body: "Rain on tin", language: "en", status: "DRAFT", tags: [] };

async function withPoem(extra: Partial<PoemDraft> = {}) {
  const studio = await setupStudio();
  const poem = await studio.server.createPoem({ ...monsoon, ...extra, clientId: "seed", writtenAt: "2026-12-01T10:00:00Z" });
  await studio.engine.sync();
  route.id = poem.id;
  return { ...studio, poem };
}

const askButton = () => screen.findByRole("button", { name: "Ask the companion" });

beforeEach(() => {
  Object.values(api).forEach((fn) => fn.mockReset());
  api.getCompanionSettings.mockResolvedValue({ enabled: true, available: true });
  api.listConversations.mockResolvedValue({ items: [], page: 0, size: 1, totalItems: 0, totalPages: 0 });
});

describe("Ask the companion in the poem editor", () => {
  it("syncs the latest text first, then starts a conversation about the poem", async () => {
    const { render, server, poem } = await withPoem();
    api.createConversation.mockResolvedValue(conversation("c1", poem.id));
    api.getConversation.mockResolvedValue({ conversation: conversation("c1", poem.id), messages: [] });
    let bodyWhenAsked = "";
    api.sendMessage.mockImplementation(async (_id: string, input: { message: string; clientMessageId: string }, handlers: StreamHandlers) => {
      bodyWhenAsked = server.poems.get(poem.id)!.body;
      handlers.onDelta?.("The tin is doing a lot of work.");
      const done: TurnDone = {
        conversation: conversation("c1", poem.id),
        userMessage: message("USER", input.message, input.clientMessageId),
        reply: message("ASSISTANT", "The tin is doing a lot of work."),
        usage: { inputTokens: 1, cachedInputTokens: 0, outputTokens: 1 },
        replayed: false,
      };
      return done;
    });
    render(<PoemEditorRoute />);

    // Typed just now: still only in this browser.
    fireEvent.change(await screen.findByLabelText("Poem"), { target: { value: "Rain on tin roofs" } });
    await userEvent.click(await askButton());
    const panel = await screen.findByRole("complementary", { name: "Companion" });
    expect(panel).toHaveTextContent("About Monsoon");
    await waitFor(() => expect(screen.getByLabelText("Message the companion")).toBeEnabled());
    await userEvent.type(screen.getByLabelText("Message the companion"), "What's working?{Enter}");

    expect(await screen.findByText("The tin is doing a lot of work.")).toBeInTheDocument();
    expect(api.createConversation).toHaveBeenCalledWith({ type: "POEM", referenceId: poem.id });
    expect(bodyWhenAsked).toBe("Rain on tin roofs");
    expect(api.listConversations).toHaveBeenCalledWith(1, 0, poem.id);
  });

  it("sends a suggestion's full request, not just its label", async () => {
    const { render, poem } = await withPoem();
    api.createConversation.mockResolvedValue(conversation("c2", poem.id));
    api.getConversation.mockResolvedValue({ conversation: conversation("c2", poem.id), messages: [] });
    api.sendMessage.mockRejectedValue(new Error("stop here"));
    render(<PoemEditorRoute />);

    await userEvent.click(await askButton());
    for (const label of ["Light edits only", "Check my line breaks", "Does the ending land?", "Read it as a stranger"]) {
      expect(await screen.findByRole("button", { name: label })).toBeInTheDocument();
    }
    await userEvent.click(screen.getByRole("button", { name: "Rate this poem" }));

    await waitFor(() => expect(api.sendMessage).toHaveBeenCalled());
    const sent = api.sendMessage.mock.calls[0][1].message as string;
    expect(sent).toMatch(/^Rate this poem for originality and uniqueness, out of 10/);
    expect(sent).toContain("suggest three titles");
  });

  it("reopens the latest conversation about the poem", async () => {
    const { render, server, poem } = await withPoem();
    api.listConversations.mockResolvedValue({ items: [conversation("c7", poem.id)], page: 0, size: 1, totalItems: 1, totalPages: 1 });
    api.getConversation.mockResolvedValue({
      conversation: conversation("c7", poem.id),
      messages: [message("USER", "Earlier question"), message("ASSISTANT", "Earlier answer")],
    });
    render(<PoemEditorRoute />);

    await userEvent.click(await askButton());

    expect(await screen.findByText("Earlier answer")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Full view" })).toHaveAttribute("href", "/companion/c7");

    // A follow-up also sends the editor's latest text to the server first.
    let bodyWhenAsked = "";
    api.sendMessage.mockImplementationOnce(async () => {
      bodyWhenAsked = server.poems.get(poem.id)!.body;
      throw new Error("stop here");
    });
    fireEvent.change(screen.getByLabelText("Poem"), { target: { value: "Rain on tin, revised" } });
    await waitFor(() => expect(screen.getByLabelText("Message the companion")).toBeEnabled());
    await userEvent.type(screen.getByLabelText("Message the companion"), "And now?{Enter}");
    await waitFor(() => expect(api.sendMessage).toHaveBeenCalled());
    expect(bodyWhenAsked).toBe("Rain on tin, revised");
    await userEvent.click(screen.getByRole("button", { name: "New" }));
    expect(screen.queryByText("Earlier answer")).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Suggest a few titles" })).toBeInTheDocument();
  });

  it("keeps a poem away from the companion, offline too, and syncs it", async () => {
    const { render, server, poem, engine, setOnline } = await withPoem();
    render(<PoemEditorRoute />);
    await userEvent.click(await askButton());
    await screen.findByRole("complementary", { name: "Companion" });

    act(() => setOnline(false));
    await userEvent.click(screen.getByRole("checkbox", { name: "Keep away from the companion" }));

    // The panel closes and can't be opened for this poem.
    expect(screen.queryByRole("complementary", { name: "Companion" })).not.toBeInTheDocument();
    expect(await askButton()).toBeDisabled();
    await waitFor(async () => expect((await engine.getPoem(poem.id))?.aiExcluded).toBe(true), { timeout: 3000 });
    expect(server.poems.get(poem.id)?.aiExcluded).toBeFalsy();

    act(() => setOnline(true));
    await act(() => engine.sync());
    expect(server.poems.get(poem.id)?.aiExcluded).toBe(true);
  });

  it("shows the switch already on for a poem kept away", async () => {
    const { render } = await withPoem({ aiExcluded: true });
    render(<PoemEditorRoute />);
    expect(await screen.findByRole("checkbox", { name: "Keep away from the companion" })).toBeChecked();
    expect(await askButton()).toHaveAttribute("title", "This poem is kept away from the companion");
  });
});

describe("Companion settings", () => {
  it("shows this month's spending and switches the companion off", async () => {
    api.getCompanionUsage.mockResolvedValue({ available: true, month: "2026-12", calls: 12, spentUsd: 0.0512, budgetUsd: 10, budgetReached: false });
    api.updateCompanionSettings.mockResolvedValue({ enabled: false, available: true });
    const { render } = await setupStudio();
    render(<CompanionSettings />);

    expect(await screen.findByText("December 2026")).toBeInTheDocument();
    expect(screen.getByText(/\$0\.05 of \$10\.00 · 12 model calls/)).toBeInTheDocument();
    const toggle = screen.getByRole("checkbox", { name: /Use the companion/ });
    expect(toggle).toBeChecked();

    await userEvent.click(toggle);
    await waitFor(() => expect(toggle).not.toBeChecked());
    expect(api.updateCompanionSettings).toHaveBeenCalledWith(false);
  });

  it("says when the budget is used up, or the server has no key", async () => {
    api.getCompanionSettings.mockResolvedValue({ enabled: true, available: false });
    api.getCompanionUsage.mockResolvedValue({ available: false, month: "2026-12", calls: 0, spentUsd: 10.2, budgetUsd: 10, budgetReached: true });
    const { render } = await setupStudio();
    render(<CompanionSettings />);

    expect(await screen.findByText(/needs an OpenAI key/)).toBeInTheDocument();
    expect(await screen.findByText(/budget is used up/)).toBeInTheDocument();
    expect(screen.getByRole("progressbar")).toHaveAttribute("aria-valuenow", "100");
  });
});
