import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { translateSuggestions } from "@/components/companion/companion-panel";
import type { KeptAnalysis, Proposal } from "@/lib/literary/api";
import { readPromptNote } from "@/lib/literary/prompt-note";
import type { PoemDraft } from "@/lib/poems/api";
import { setupStudio } from "@/test/studio";
import { AnalysisPanel } from "./analysis-panel";
import { InspirationPage } from "./inspiration-page";
import { Proposals } from "./proposals";

const push = vi.hoisted(() => vi.fn());
vi.mock("next/navigation", () => ({
  usePathname: () => "/inspiration",
  useRouter: () => ({ push, replace: vi.fn() }),
}));

const literary = vi.hoisted(() => ({
  getAnalysis: vi.fn(),
  analysePoem: vi.fn(),
  listProposals: vi.fn(),
  applyProposal: vi.fn(),
  dismissProposal: vi.fn(),
  getInspiration: vi.fn(),
  newInspiration: vi.fn(),
}));
vi.mock("@/lib/literary/api", async (original) => ({ ...(await original<object>()), ...literary }));

const server = vi.hoisted(() => ({ getPoem: vi.fn() }));
vi.mock("@/lib/poems/api", async (original) => ({ ...(await original<object>()), ...server }));

const companion = vi.hoisted(() => ({ getCompanionSettings: vi.fn() }));
vi.mock("@/lib/companion/api", async (original) => ({ ...(await original<object>()), ...companion }));

const monsoon: PoemDraft = {
  title: "Monsoon",
  body: "The rain writes letters\non the tin roof all night,\nand no one answers.",
  language: "en",
  status: "DRAFT",
  tags: [],
};

async function withPoem() {
  const studio = await setupStudio();
  const poem = await studio.server.createPoem({ ...monsoon, clientId: "seed", writtenAt: "2026-12-01T10:00:00Z" });
  await studio.engine.sync();
  return { ...studio, poem };
}

const revision = (poemId: string, extra: Partial<Proposal> = {}): Proposal => ({
  id: "r1",
  conversationId: "c1",
  kind: "REVISION",
  poemId,
  title: "Monsoon",
  body: "The rain writes letters\non the tin roof all night;\nno one answers.",
  language: "en",
  note: "Tightened the ending.",
  status: "PENDING",
  resultPoemId: null,
  poemChanged: false,
  current: { title: "Monsoon", body: monsoon.body, revision: 0 },
  createdAt: "2026-12-05T10:00:00Z",
  ...extra,
});

beforeEach(() => {
  [...Object.values(literary), ...Object.values(server), ...Object.values(companion), push].forEach((fn) => fn.mockReset());
  companion.getCompanionSettings.mockResolvedValue({ enabled: true, available: true });
});

describe("Proposals under a conversation", () => {
  it("shows a revision's changes line by line and applies it to the poem", async () => {
    const { render, poem, server: fake, engine } = await withPoem();
    const proposal = revision(poem.id);
    literary.listProposals.mockResolvedValue([proposal]);
    literary.applyProposal.mockImplementation(async (id: string, expected: number) => {
      const stored = fake.poems.get(poem.id)!;
      expect(expected).toBe(stored.revision);
      fake.poems.set(poem.id, { ...stored, body: proposal.body, revision: stored.revision + 1 });
      return { ...proposal, id, status: "APPLIED", resultPoemId: poem.id };
    });
    server.getPoem.mockImplementation((id: string) => fake.getPoem(id));
    const onApplied = vi.fn();
    render(<Proposals conversationId="c1" onApplied={onApplied} />);

    const card = await screen.findByRole("article", { name: "Proposed revision of “Monsoon”" });
    expect(within(card).getByText("Tightened the ending.")).toBeInTheDocument();
    const lines = within(within(card).getByRole("list", { name: "Changes" })).getAllByRole("listitem");
    expect(lines.map((li) => li.textContent)).toEqual([
      "The rain writes letters",
      "Changed: on the tin roof all [removed: night,][added: night;]",
      "Changed: [removed: and ]no one answers.",
    ]);
    expect(within(lines[1]).getByText("night,", { selector: "del" })).toBeInTheDocument();
    expect(within(lines[1]).getByText("night;", { selector: "ins" })).toBeInTheDocument();

    await userEvent.click(within(card).getByRole("button", { name: "Apply" }));

    await waitFor(() => expect(onApplied).toHaveBeenCalledWith(proposal, poem.id));
    expect(literary.applyProposal).toHaveBeenCalledWith("r1", 0);
    expect((await engine.getPoem(poem.id))?.body).toBe(proposal.body);
  });

  it("warns when the poem changed since, and says when it's no longer visible", async () => {
    const { render, poem } = await withPoem();
    literary.listProposals.mockResolvedValue([
      revision(poem.id, { poemChanged: true }),
      revision("gone", { id: "r2", current: null, title: "Secret" }),
    ]);
    render(<Proposals conversationId="c1" />);

    expect(await screen.findByText(/You've edited this poem since this was proposed/)).toBeInTheDocument();
    const gone = screen.getByRole("article", { name: "Proposed revision of “Secret”" });
    expect(within(gone).getByText(/no longer available to the companion/)).toBeInTheDocument();
    expect(within(gone).queryByRole("button", { name: "Apply" })).not.toBeInTheDocument();
  });

  it("saves a translation as a new poem, or dismisses it", async () => {
    const { render, poem } = await withPoem();
    const translation: Proposal = {
      ...revision(poem.id),
      id: "n1",
      kind: "NEW_POEM",
      title: "ચોમાસું",
      body: "વરસાદ પત્રો લખે છે",
      language: "gu",
      current: null,
    };
    literary.listProposals.mockResolvedValue([translation]);
    literary.dismissProposal.mockResolvedValue(undefined);
    render(<Proposals conversationId="c1" />);

    const card = await screen.findByRole("article", { name: "Proposed new poem in ગુજરાતી (Gujarati)" });
    expect(within(card).getByText("વરસાદ પત્રો લખે છે")).toBeInTheDocument();
    expect(within(card).getByRole("button", { name: "Save as a new poem" })).toBeInTheDocument();
    await userEvent.click(within(card).getByRole("button", { name: "Dismiss" }));
    expect(literary.dismissProposal).toHaveBeenCalledWith("n1");
  });

  it("links to the poem once applied", async () => {
    const { render, poem } = await withPoem();
    literary.listProposals.mockResolvedValue([revision(poem.id, { status: "APPLIED", resultPoemId: poem.id })]);
    render(<Proposals conversationId="c1" />);
    expect(await screen.findByRole("link", { name: "Monsoon" })).toHaveAttribute("href", `/write/${poem.id}`);
    expect(screen.getByText(/The text it replaced is in Versions/)).toBeInTheDocument();
  });
});

const kept = (current: boolean): KeptAnalysis => ({
  model: "gpt-6.2-sol",
  createdAt: "2026-12-05T10:00:00Z",
  current,
  analysis: {
    summary: "A night of rain as unanswered letters.",
    originality: { score: 7, reason: "The letter conceit is fresh." },
    imagery: [{ quote: "The rain writes letters", note: "Rain as a writer." }],
    sound: [],
    form: "Three lines.",
    tone: "Lonely.",
    strongest: { quote: "and no one answers.", why: "It lands the conceit." },
    toWorkOn: [{ quote: "all night,", suggestion: "Try a semicolon." }],
    titles: ["Letters", "Gutter Mail", "Tin Roof"],
  },
});

describe("The Analysis panel", () => {
  it("analyses on request and offers the title ideas", async () => {
    const { render } = await setupStudio();
    literary.getAnalysis.mockResolvedValue(null);
    literary.analysePoem.mockResolvedValue(kept(true));
    const onUseTitle = vi.fn();
    render(<AnalysisPanel poemId="p1" prepare={async () => "p1"} onUseTitle={onUseTitle} onClose={() => {}} />);

    await userEvent.click(await screen.findByRole("button", { name: "Analyse this poem" }));

    expect(await screen.findByLabelText("7 out of 10")).toBeInTheDocument();
    expect(screen.getByText("The letter conceit is fresh.")).toBeInTheDocument();
    expect(screen.getByText("and no one answers.")).toBeInTheDocument();
    expect(screen.getByText("Try a semicolon.")).toBeInTheDocument();
    expect(literary.analysePoem).toHaveBeenCalledWith("p1");
    await userEvent.click(screen.getByRole("button", { name: "Use “Gutter Mail” as the title" }));
    expect(onUseTitle).toHaveBeenCalledWith("Gutter Mail");
  });

  it("says when the poem changed since and analyses again", async () => {
    const { render } = await setupStudio();
    literary.getAnalysis.mockResolvedValue(kept(false));
    literary.analysePoem.mockResolvedValue(kept(true));
    render(<AnalysisPanel poemId="p1" prepare={async () => "p1"} onClose={() => {}} />);

    expect(await screen.findByText("You've changed the poem (or its kind) since this analysis.")).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Analyse again" }));
    await waitFor(() => expect(screen.queryByText("You've changed the poem (or its kind) since this analysis.")).not.toBeInTheDocument());
    expect(literary.analysePoem).toHaveBeenCalledTimes(1);
  });
});

describe("The Inspiration page", () => {
  it("shows prompts, links a draft to revisit, and starts a poem with the prompt above it", async () => {
    const { render } = await setupStudio();
    literary.getInspiration.mockResolvedValue(null);
    literary.newInspiration.mockResolvedValue({
      createdAt: "2026-12-05T10:00:00Z",
      prompts: [
        { kind: "THEME", title: "The gutter's reply", prompt: "Write the letter the gutter sends back.", poemId: null },
        { kind: "REVISIT", title: "Back to Monsoon", prompt: "Give it a new last line.", poemId: "p9" },
      ],
    });
    render(<InspirationPage />);

    await userEvent.click(await screen.findByRole("button", { name: "Give me prompts" }));
    const prompts = await screen.findByRole("list", { name: "Prompts" });
    expect(within(prompts).getByRole("link", { name: "Open the poem" })).toHaveAttribute("href", "/write/p9");
    expect(screen.getByRole("button", { name: "New prompts" })).toBeInTheDocument();

    await userEvent.click(within(prompts).getByRole("button", { name: "Start writing" }));
    await waitFor(() => expect(push).toHaveBeenCalled());
    const id = String(push.mock.calls[0][0]).replace("/write/", "");
    expect(readPromptNote(id)).toEqual({ title: "The gutter's reply", prompt: "Write the letter the gutter sends back." });
  });
});

describe("Translate buttons", () => {
  it("offer every language but the poem's own", () => {
    expect(translateSuggestions("gu").map((s) => s.label)).toEqual(["Translate into English", "Translate into Hindi"]);
    expect(translateSuggestions(null)).toHaveLength(3);
    expect(translateSuggestions("en")[0].message).toMatch(/^Translate this poem into Gujarati and propose it as a new poem/);
  });
});
