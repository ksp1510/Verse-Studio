import { fireEvent, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { type Design, templateStyle } from "@/lib/design/model";
import type { PoemDraft } from "@/lib/poems/api";
import type { Post } from "@/lib/publishing/model";
import { setupStudio } from "@/test/studio";
import { gridRange } from "@/lib/publishing/calendar";
import { ContentCalendar } from "./content-calendar";
import { PostEditorRoute } from "./post-editor";
import { PublishingHome } from "./publishing-home";

const route = vi.hoisted(() => ({ id: "post1", push: vi.fn() }));
vi.mock("next/navigation", () => ({
  useParams: () => ({ id: route.id }),
  usePathname: () => `/publishing/${route.id}`,
  useRouter: () => ({ push: route.push, replace: vi.fn() }),
}));
vi.mock("@/lib/design/fonts", () => ({ fontStack: () => "Test", ensureFonts: async () => {} }));

const publishing = vi.hoisted(() => ({
  listPosts: vi.fn(),
  getPost: vi.fn(),
  createPost: vi.fn(),
  updatePost: vi.fn(),
  approvePost: vi.fn(),
  markPosted: vi.fn(),
  reopenPost: vi.fn(),
  recordEngagement: vi.fn(),
  deletePost: vi.fn(),
  suggestCaption: vi.fn(),
}));
vi.mock("@/lib/publishing/api", async (original) => ({ ...(await original<object>()), ...publishing }));

const design = vi.hoisted(() => ({ getDesign: vi.fn(), listDesigns: vi.fn(), getBrand: vi.fn(), createDesign: vi.fn() }));
vi.mock("@/lib/design/api", async (original) => ({ ...(await original<object>()), ...design }));

const companion = vi.hoisted(() => ({ getCompanionSettings: vi.fn() }));
vi.mock("@/lib/companion/api", async (original) => ({ ...(await original<object>()), ...companion }));

const fakeContext = {
  font: "10px Test",
  measureText(text: string) {
    return { width: text.length * 0.5 * Number(/([\d.]+)px/.exec(this.font)![1]) };
  },
  fillText() {},
  createLinearGradient: () => ({ addColorStop() {} }),
  setTransform() {},
  save() {},
  restore() {},
  clearRect() {},
  fillRect() {},
  strokeRect() {},
};

const clipboard = { writeText: vi.fn(async () => {}) };

beforeEach(() => {
  vi.spyOn(HTMLCanvasElement.prototype, "getContext").mockImplementation((() => fakeContext) as never);
  HTMLCanvasElement.prototype.toBlob = function (callback: BlobCallback) {
    callback(new Blob(["png"], { type: "image/png" }));
  };
  Object.defineProperty(navigator, "clipboard", { value: clipboard, configurable: true });
  [...Object.values(publishing), ...Object.values(design), ...Object.values(companion), route.push, clipboard.writeText].forEach((fn) =>
    fn.mockReset(),
  );
  design.getBrand.mockResolvedValue({ signature: "", palette: [], font: "SERIF", template: "PAPER" });
  companion.getCompanionSettings.mockResolvedValue({ enabled: true, available: true });
});

afterEach(() => {
  vi.restoreAllMocks();
  // @ts-expect-error -- set by the share test
  delete navigator.canShare;
  // @ts-expect-error -- set by the share test
  delete navigator.share;
});

const monsoon: PoemDraft = { title: "Monsoon", body: "The rain writes letters\nand no one answers.", language: "en", status: "DRAFT", tags: [] };

async function withPoem(extra: Partial<PoemDraft> = {}) {
  const studio = await setupStudio();
  const poem = await studio.server.createPoem({ ...monsoon, ...extra, clientId: "seed", writtenAt: "2026-12-01T10:00:00Z" });
  await studio.engine.sync();
  return { ...studio, poem };
}

const aDesign = (poemId: string, extra: Partial<Design> = {}): Design => ({
  id: "d1",
  poemId,
  name: "Monsoon square",
  format: "SQUARE",
  template: "PAPER",
  style: templateStyle("PAPER"),
  lines: null,
  revision: 0,
  createdAt: "2026-12-05T10:00:00Z",
  updatedAt: "2026-12-05T10:00:00Z",
  ...extra,
});

const aPost = (poemId: string, extra: Partial<Post> = {}): Post => ({
  id: "post1",
  poemId,
  designId: null,
  kind: "FEED",
  caption: "",
  hashtags: [],
  altText: "",
  status: "DRAFT",
  scheduledAt: null,
  postedAt: null,
  postUrl: null,
  revision: 0,
  createdAt: "2026-12-05T10:00:00Z",
  updatedAt: "2026-12-05T10:00:00Z",
  ...extra,
});

/** The server's PUT: applies the changes, and an approved post whose content changed becomes a draft. */
function serverSaves(poemId: string, base: Partial<Post> = {}) {
  let current = aPost(poemId, base);
  publishing.updatePost.mockImplementation(async (_id: string, changes: Partial<Post>, revision: number) => {
    const contentChanged = ["designId", "kind", "caption", "altText"].some((k) => changes[k as keyof Post] !== current[k as keyof Post])
      || JSON.stringify(changes.hashtags) !== JSON.stringify(current.hashtags);
    current = { ...current, ...changes, revision: revision + 1, status: current.status === "APPROVED" && contentChanged ? "DRAFT" : current.status };
    return current;
  });
  return () => current;
}

describe("The post editor", () => {
  it("saves the caption and hashtags, counts them, and approves once there's an image", async () => {
    const { render, poem } = await withPoem();
    publishing.getPost.mockResolvedValue(aPost(poem.id));
    design.listDesigns.mockResolvedValue([aDesign(poem.id)]);
    design.getDesign.mockResolvedValue(aDesign(poem.id));
    const latest = serverSaves(poem.id);
    publishing.approvePost.mockImplementation(async () => ({ ...latest(), status: "APPROVED", revision: latest().revision + 1 }));
    render(<PostEditorRoute />);

    const approve = await screen.findByRole("button", { name: "Approve" });
    expect(approve).toBeDisabled();
    expect(screen.getByText("Write a caption first.")).toBeInTheDocument();

    await userEvent.type(screen.getByLabelText("Caption"), "Rain, all night.");
    await userEvent.type(screen.getByLabelText("Add hashtags"), "#poetry #monsoon bad-tag ");
    expect(within(screen.getByRole("list", { name: "Hashtags" })).getAllByRole("listitem")).toHaveLength(2);
    expect(screen.getByText(/Left out.*bad-tag/)).toBeInTheDocument();
    // "Rain, all night." + blank line + "#poetry #monsoon" = 16 + 2 + 16.
    expect(screen.getByText(/^34 \/ 2,200 characters/)).toBeInTheDocument();
    expect(screen.getByText("Choose an image first.")).toBeInTheDocument();

    await userEvent.selectOptions(screen.getByLabelText("Image"), "d1");
    await waitFor(() => expect(screen.getByRole("button", { name: "Approve" })).toBeEnabled());
    await userEvent.click(screen.getByRole("button", { name: "Approve" }));
    expect(await screen.findByText(/^Approved\. It stays approved/)).toBeInTheDocument();
    const saved = publishing.updatePost.mock.calls.at(-1)![1];
    expect(saved).toMatchObject({ caption: "Rain, all night.", hashtags: ["poetry", "monsoon"], designId: "d1" });
    expect(publishing.approvePost).toHaveBeenCalledWith("post1");
    expect(screen.queryByRole("button", { name: "Approve" })).not.toBeInTheDocument();
  });

  it("returns to Draft when an approved post's caption changes", async () => {
    const { render, poem } = await withPoem();
    const approved = aPost(poem.id, { status: "APPROVED", designId: "d1", caption: "Rain." });
    publishing.getPost.mockResolvedValue(approved);
    design.listDesigns.mockResolvedValue([aDesign(poem.id)]);
    design.getDesign.mockResolvedValue(aDesign(poem.id));
    serverSaves(poem.id, approved);
    render(<PostEditorRoute />);
    expect(await screen.findByText("Approved")).toBeInTheDocument();
    await userEvent.type(screen.getByLabelText("Caption"), " More.");
    expect(await screen.findByRole("button", { name: "Approve" }, { timeout: 3000 })).toBeInTheDocument();
    expect(screen.getByLabelText("Caption")).toHaveValue("Rain. More.");
  });

  it("shows a suggested caption and uses it only when asked", async () => {
    const { render, poem } = await withPoem();
    publishing.getPost.mockResolvedValue(aPost(poem.id, { caption: "My own words" }));
    design.listDesigns.mockResolvedValue([]);
    serverSaves(poem.id, { caption: "My own words" });
    publishing.suggestCaption.mockResolvedValue({ caption: "What does the rain owe the roof?", hashtags: ["poetry", "monsoon"] });
    render(<PostEditorRoute />);
    await userEvent.click(await screen.findByRole("button", { name: "Suggest a caption" }));
    const suggestion = await screen.findByLabelText("Suggested caption");
    expect(within(suggestion).getByText("#poetry #monsoon")).toBeInTheDocument();
    expect(screen.getByLabelText("Caption")).toHaveValue("My own words");
    expect(publishing.suggestCaption).toHaveBeenCalledWith({ poemId: poem.id, designId: null, kind: "FEED" });
    await userEvent.click(within(suggestion).getByRole("button", { name: "Use this" }));
    expect(screen.getByLabelText("Caption")).toHaveValue("What does the rain owe the roof?");
    expect(within(screen.getByRole("list", { name: "Hashtags" })).getByText("#monsoon")).toBeInTheDocument();
  });

  it("can't suggest for a poem kept away from the companion, and flags a story in a square image", async () => {
    const { render, poem } = await withPoem({ aiExcluded: true });
    publishing.getPost.mockResolvedValue(aPost(poem.id, { designId: "d1", kind: "STORY" }));
    design.listDesigns.mockResolvedValue([aDesign(poem.id)]);
    design.getDesign.mockResolvedValue(aDesign(poem.id));
    render(<PostEditorRoute />);
    expect(await screen.findByRole("button", { name: "Suggest a caption" })).toBeDisabled();
    expect(await screen.findByText(/A story should use the Story format/)).toBeInTheDocument();
  });

  it("copies the caption, shares the image, and marks the post as posted", async () => {
    const { render, poem } = await withPoem();
    const ready = aPost(poem.id, { status: "APPROVED", designId: "d1", caption: "Rain.", hashtags: ["poetry"] });
    publishing.getPost.mockResolvedValue(ready);
    design.listDesigns.mockResolvedValue([aDesign(poem.id)]);
    design.getDesign.mockResolvedValue(aDesign(poem.id));
    const share = vi.fn(async () => {});
    Object.assign(navigator, { canShare: () => true, share });
    publishing.markPosted.mockResolvedValue({ ...ready, status: "POSTED", postedAt: "2026-12-05T12:00:00Z", postUrl: "https://www.instagram.com/p/x/", revision: 1 });
    publishing.reopenPost.mockResolvedValue({ ...ready, status: "DRAFT", revision: 2 });
    render(<PostEditorRoute />);

    await userEvent.click(await screen.findByRole("button", { name: "Copy caption" }));
    expect(clipboard.writeText).toHaveBeenCalledWith("Rain.\n\n#poetry");
    expect(await screen.findByText(/Caption copied\. Paste it/)).toBeInTheDocument();

    await userEvent.click(screen.getByRole("button", { name: "Share…" }));
    await waitFor(() => expect(share).toHaveBeenCalled());
    const shared = (share.mock.calls[0] as unknown as [{ files: File[] }])[0].files[0];
    expect(shared.name).toBe("monsoon-square.png");
    expect(shared.type).toBe("image/png");

    fireEvent.change(screen.getByPlaceholderText("https://www.instagram.com/p/…"), { target: { value: " https://www.instagram.com/p/x/ " } });
    await userEvent.click(screen.getByRole("button", { name: "Mark as posted" }));
    expect(await screen.findByText("Marked as posted.")).toBeInTheDocument();
    expect(publishing.markPosted).toHaveBeenCalledWith("post1", "https://www.instagram.com/p/x/");
    expect(screen.getByRole("link", { name: "See it on Instagram" })).toHaveAttribute("href", "https://www.instagram.com/p/x/");
    expect(screen.getByLabelText("Caption")).toBeDisabled();
    expect(screen.queryByRole("button", { name: "Copy caption" })).not.toBeInTheDocument();

    await userEvent.click(screen.getByRole("button", { name: "Reopen" }));
    expect(await screen.findByText("Reopened as a draft.")).toBeInTheDocument();
    expect(screen.getByLabelText("Caption")).toBeEnabled();
  });
});

describe("Engagement", () => {
  it("is recorded for a posted post and shown in the Publishing Manager", async () => {
    const { render, poem } = await withPoem();
    const done = aPost(poem.id, { status: "POSTED", designId: "d1", caption: "Rain.", postedAt: "2026-12-01T12:00:00Z" });
    publishing.getPost.mockResolvedValue(done);
    design.listDesigns.mockResolvedValue([aDesign(poem.id)]);
    design.getDesign.mockResolvedValue(aDesign(poem.id));
    publishing.recordEngagement.mockImplementation(async (_id: string, numbers: object) => ({
      ...done,
      engagement: { ...numbers, updatedAt: "2026-12-05T12:00:00Z" },
      revision: 1,
    }));
    render(<PostEditorRoute />);
    const form = await screen.findByRole("form", { name: "Engagement" });
    await userEvent.type(within(form).getByLabelText("Likes"), "1x");
    expect(within(form).getByText(/whole numbers/)).toBeInTheDocument();
    expect(within(form).getByRole("button", { name: "Save engagement" })).toBeDisabled();
    await userEvent.clear(within(form).getByLabelText("Likes"));
    await userEvent.type(within(form).getByLabelText("Likes"), "120");
    await userEvent.type(within(form).getByLabelText("Saves"), "15");
    await userEvent.click(within(form).getByRole("button", { name: "Save engagement" }));
    expect(await screen.findByText("Engagement saved.")).toBeInTheDocument();
    expect(publishing.recordEngagement).toHaveBeenCalledWith("post1", { likes: 120, comments: null, saves: 15, reach: null });
    expect(screen.getByLabelText("Likes")).toHaveValue("120");
  });
});

describe("The Publishing Manager", () => {
  it("groups posts and starts a new one from a poem", async () => {
    const { render, poem } = await withPoem();
    const hourAgo = new Date(Date.now() - 3_600_000).toISOString();
    const nextWeek = new Date(Date.now() + 7 * 86_400_000).toISOString();
    publishing.listPosts.mockResolvedValue([
      aPost(poem.id, { id: "a", scheduledAt: hourAgo, caption: "Due one" }),
      aPost(poem.id, { id: "b", caption: "Just a draft" }),
      aPost(poem.id, { id: "c", status: "APPROVED", designId: "d1", scheduledAt: nextWeek }),
      aPost(poem.id, { id: "d", status: "POSTED", postedAt: hourAgo, engagement: { likes: 1200, comments: 3, saves: null, reach: null, updatedAt: hourAgo } }),
    ]);
    publishing.createPost.mockResolvedValue(aPost(poem.id, { id: "new" }));
    render(<PublishingHome />);

    for (const [heading, caption] of [["Due", "Due one"], ["Drafts", "Just a draft"]] as const) {
      const group = (await screen.findByRole("heading", { name: new RegExp(`^${heading} \\(1\\)`) })).closest("section")!;
      expect(within(group).getByText(caption)).toBeInTheDocument();
    }
    expect(screen.getByRole("heading", { name: /^Scheduled \(1\)/ })).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: /^Posted \(1\)/ })).toBeInTheDocument();
    expect(screen.getByText(/1,200 likes/)).toBeInTheDocument();
    expect(screen.queryByRole("heading", { name: /Approved, not scheduled/ })).not.toBeInTheDocument();
    expect(await screen.findAllByText("Monsoon")).toHaveLength(4);

    await userEvent.click(screen.getByRole("button", { name: "New post" }));
    await userEvent.click(await within(await screen.findByRole("list", { name: "Poems" })).findByRole("button", { name: /Monsoon/ }));
    await waitFor(() => expect(route.push).toHaveBeenCalledWith("/publishing/new"));
    expect(publishing.createPost).toHaveBeenCalledWith({ poemId: poem.id, designId: null, kind: "FEED", scheduledAt: null });
  });
});

describe("The Content Calendar", () => {
  it("shows the month's posts on their days, moves between months, and plans a post on a day", async () => {
    const { render, poem } = await withPoem();
    const now = new Date();
    const fifteenth = new Date(now.getFullYear(), now.getMonth(), 15, 10, 30);
    publishing.listPosts.mockImplementation(async (range: { from: string; to: string }) =>
      new Date(range.from) <= fifteenth && fifteenth < new Date(range.to)
        ? [aPost(poem.id, { status: "APPROVED", designId: "d1", scheduledAt: fifteenth.toISOString() })]
        : [],
    );
    publishing.createPost.mockResolvedValue(aPost(poem.id, { id: "planned" }));
    render(<ContentCalendar />);

    const grid = await screen.findByRole("table");
    const cell = within(grid).getByRole("button", { name: new RegExp(`Plan a post on .*\\b15\\b`) }).closest("td")!;
    const chip = await within(cell).findByRole("link", { name: /Monsoon, (Approved|Due),/ });
    expect(chip).toHaveAttribute("href", "/publishing/post1");
    expect(publishing.listPosts).toHaveBeenCalledWith(gridRange({ year: now.getFullYear(), month: now.getMonth() }));

    await userEvent.click(screen.getByRole("button", { name: "Next →" }));
    const next = new Date(now.getFullYear(), now.getMonth() + 1, 1);
    await waitFor(() => expect(publishing.listPosts).toHaveBeenLastCalledWith(gridRange({ year: next.getFullYear(), month: next.getMonth() })));
    await waitFor(() => expect(screen.queryByRole("link", { name: /Monsoon,/ })).not.toBeInTheDocument());
    await userEvent.click(screen.getByRole("button", { name: "Today" }));
    expect(await within(screen.getByRole("table")).findByRole("link", { name: /Monsoon,/ })).toBeInTheDocument();

    const twentieth = new Date(now.getFullYear(), now.getMonth(), 20);
    await userEvent.click(within(screen.getByRole("table")).getByRole("button", { name: new RegExp(`Plan a post on .*\\b20\\b`) }));
    await userEvent.click(await within(await screen.findByRole("list", { name: "Poems" })).findByRole("button", { name: /Monsoon/ }));
    await waitFor(() => expect(route.push).toHaveBeenCalledWith("/publishing/planned"));
    expect(publishing.createPost).toHaveBeenCalledWith({
      poemId: poem.id,
      designId: null,
      kind: "FEED",
      scheduledAt: new Date(twentieth.getFullYear(), twentieth.getMonth(), 20, 18, 0).toISOString(),
    });
  });
});
