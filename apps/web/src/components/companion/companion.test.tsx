import { act, fireEvent, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { ApiError } from "@/lib/api/client";
import type { ConversationDetail, Message, StreamHandlers, TurnDone } from "@/lib/companion/api";
import { setPendingMessage, takePendingMessage } from "@/lib/companion/pending";
import { setupStudio } from "@/test/studio";
import { CompanionHome } from "./companion-home";
import { ConversationView } from "./conversation-view";

const route = vi.hoisted(() => ({ push: vi.fn() }));
vi.mock("next/navigation", () => ({
  usePathname: () => "/companion/c1",
  useRouter: () => ({ push: route.push, replace: vi.fn() }),
}));

const api = vi.hoisted(() => ({
  getConversation: vi.fn(),
  sendMessage: vi.fn(),
  createConversation: vi.fn(),
  listConversations: vi.fn(),
  getCompanionSettings: vi.fn(),
  updateConversation: vi.fn(),
  deleteConversation: vi.fn(),
}));
vi.mock("@/lib/companion/api", async (original) => ({ ...(await original<object>()), ...api }));

const conversation = { id: "c1", title: "Rain poems", context: { type: "NONE" as const }, messageCount: 2, createdAt: "2026-12-05T10:00:00Z", updatedAt: "2026-12-05T10:00:00Z" };

function message(role: Message["role"], content: string, extra: Partial<Message> = {}): Message {
  return { id: `${role}-${content}`, role, content, references: [], toolUses: [], clientMessageId: null, createdAt: "2026-12-05T10:00:00Z", ...extra };
}

function detail(messages: Message[] = []): ConversationDetail {
  return { conversation, messages };
}

/** A reply that streams: a lookup, then the text in pieces. */
function streams(reply: string, extra: Partial<Message> = {}) {
  api.sendMessage.mockImplementationOnce(async (_id: string, input: { message: string; clientMessageId: string }, handlers: StreamHandlers) => {
    handlers.onTool?.("Searching your poems for “rain”");
    await Promise.resolve();
    handlers.onDelta?.(reply.slice(0, 5));
    handlers.onDelta?.(reply.slice(5));
    const done: TurnDone = {
      conversation,
      userMessage: message("USER", input.message, { clientMessageId: input.clientMessageId }),
      reply: message("ASSISTANT", reply, extra),
      usage: { inputTokens: 1, cachedInputTokens: 0, outputTokens: 1 },
      replayed: false,
    };
    return done;
  });
}

beforeEach(() => {
  Object.values(api).forEach((fn) => fn.mockReset());
  route.push.mockReset();
  api.getCompanionSettings.mockResolvedValue({ enabled: true, available: true });
  api.listConversations.mockResolvedValue({ items: [conversation], page: 0, size: 5, totalItems: 1, totalPages: 1 });
});

const box = () => screen.getByLabelText("Message the companion");

describe("ConversationView", () => {
  it("shows the conversation and what the companion looked at", async () => {
    api.getConversation.mockResolvedValue(detail([
      message("USER", "Which poems mention rain?"),
      message("ASSISTANT", "**Monsoon** does:\n\n> The rain writes", { references: [{ type: "POEM", id: "p1", title: "Monsoon" }] }),
    ]));
    const { render } = await setupStudio();
    render(<ConversationView id="c1" />);

    expect(await screen.findByRole("heading", { name: "Rain poems" })).toBeInTheDocument();
    expect(screen.getByText("Which poems mention rain?")).toBeInTheDocument();
    expect(screen.getByText("The rain writes").tagName).toBe("BLOCKQUOTE");
    expect(screen.getByRole("link", { name: "Monsoon" })).toHaveAttribute("href", "/write/p1");
  });

  it("streams a reply as it is written, then keeps the saved one", async () => {
    api.getConversation.mockResolvedValue(detail());
    streams("Two poems mention rain.", { references: [{ type: "COLLECTION", id: "k1", title: "Weather" }] });
    const { render } = await setupStudio();
    render(<ConversationView id="c1" />);
    await waitFor(() => expect(box()).toBeEnabled());

    await userEvent.type(box(), "Rain?{Enter}");

    expect(await screen.findByText("Two poems mention rain.")).toBeInTheDocument();
    expect(screen.getByText("Rain?")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Weather" })).toHaveAttribute("href", "/collections/k1");
    const [, input] = api.sendMessage.mock.calls[0];
    expect(input).toMatchObject({ message: "Rain?", thinkHarder: false });
    expect(input.clientMessageId).toMatch(/^[0-9a-f-]{36}$/);
    expect(box()).toHaveValue("");
  });

  it("shows what it's looking up while it works", async () => {
    api.getConversation.mockResolvedValue(detail());
    let finish: () => void = () => undefined;
    api.sendMessage.mockImplementationOnce((_id: string, _input: unknown, handlers: StreamHandlers) => {
      handlers.onTool?.("Searching your poems for “rain”");
      return new Promise((resolve) => { finish = () => resolve(undefined); });
    });
    const { render } = await setupStudio();
    render(<ConversationView id="c1" />);
    await waitFor(() => expect(box()).toBeEnabled());

    await userEvent.type(box(), "Rain?{Enter}");

    expect(await screen.findByText(/Searching your poems for “rain”/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Answering…" })).toBeDisabled();
    act(() => finish());
  });

  it("a failed reply keeps the message and retries it without sending it twice", async () => {
    api.getConversation.mockResolvedValue(detail());
    api.sendMessage.mockRejectedValueOnce(new ApiError(200, "AI_UNAVAILABLE", "The companion couldn't answer just now. Your work is safe; try again in a moment."));
    streams("Back again.");
    const { render } = await setupStudio();
    render(<ConversationView id="c1" />);
    await waitFor(() => expect(box()).toBeEnabled());

    await userEvent.type(box(), "Hello{Enter}");
    expect(await screen.findByRole("alert")).toHaveTextContent("Your work is safe");
    expect(screen.getByText("Hello")).toBeInTheDocument();

    await userEvent.click(screen.getByRole("button", { name: "Try again" }));
    expect(await screen.findByText("Back again.")).toBeInTheDocument();
    const [first, second] = api.sendMessage.mock.calls.map(([, input]) => input.clientMessageId);
    expect(second).toBe(first);
  });

  it("sends the first message typed on Companion Home", async () => {
    api.getConversation.mockResolvedValue(detail());
    streams("Hello there.");
    setPendingMessage("c1", { message: "Hi from home", thinkHarder: true });
    const { render } = await setupStudio();
    render(<ConversationView id="c1" />);

    expect(await screen.findByText("Hello there.")).toBeInTheDocument();
    expect(api.sendMessage).toHaveBeenCalledTimes(1);
    expect(api.sendMessage.mock.calls[0][1]).toMatchObject({ message: "Hi from home", thinkHarder: true });
  });

  it("offline, the message box says it needs a connection", async () => {
    api.getConversation.mockResolvedValue(detail([message("USER", "Earlier")]));
    const { render, setOnline } = await setupStudio();
    render(<ConversationView id="c1" />);
    await screen.findByText("Earlier");

    act(() => setOnline(false));

    await waitFor(() => expect(box()).toBeDisabled());
    expect(screen.getAllByText(/Needs a connection/).length).toBeGreaterThan(0);
  });
});

describe("CompanionHome", () => {
  it("starts a conversation from a suggestion and opens it", async () => {
    api.createConversation.mockResolvedValue({ ...conversation, id: "c9" });
    const { render } = await setupStudio();
    render(<CompanionHome />);

    const starter = await screen.findByRole("button", { name: "Find my poems about rain" });
    await waitFor(() => expect(starter).toBeEnabled());
    await userEvent.click(starter);

    await waitFor(() => expect(route.push).toHaveBeenCalledWith("/companion/c9"));
    expect(takePendingMessage("c9")).toEqual({ message: "Find my poems about rain", thinkHarder: false });
  });

  it("shows recent work from this browser and recent conversations", async () => {
    const { render, server, engine } = await setupStudio();
    await server.createPoem({ title: "Monsoon", body: "Rain on tin", language: "en", status: "DRAFT", tags: [], clientId: "a", writtenAt: "2026-12-01T10:00:00Z" });
    await server.createCollection({ title: "Weather Book", description: "", clientId: "b" });
    await engine.sync();
    render(<CompanionHome />);

    expect(await screen.findByRole("link", { name: /Monsoon/ })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /Weather Book/ })).toHaveAttribute("href", expect.stringMatching(/^\/collections\//));
    expect(await screen.findByRole("link", { name: /Rain poems/ })).toHaveAttribute("href", "/companion/c1");
  });

  it("says so when the companion is switched off", async () => {
    api.getCompanionSettings.mockResolvedValue({ enabled: false, available: true });
    const { render } = await setupStudio();
    render(<CompanionHome />);

    expect(await screen.findByText("The companion is switched off.")).toBeInTheDocument();
    expect(box()).toBeDisabled();
    expect(screen.getByRole("button", { name: "Find my poems about rain" })).toBeDisabled();
  });

  it("Enter sends, Shift+Enter makes a new line", async () => {
    api.createConversation.mockResolvedValue({ ...conversation, id: "c7" });
    const { render } = await setupStudio();
    render(<CompanionHome />);
    await waitFor(() => expect(box()).toBeEnabled());

    await userEvent.type(box(), "line one{Shift>}{Enter}{/Shift}line two");
    expect(box()).toHaveValue("line one\nline two");
    fireEvent.keyDown(box(), { key: "Enter" });

    await waitFor(() => expect(route.push).toHaveBeenCalledWith("/companion/c7"));
    expect(takePendingMessage("c7")?.message).toBe("line one\nline two");
  });
});
