import { fireEvent, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { ApiError } from "@/lib/api/client";
import { type Design, templateStyle } from "@/lib/design/model";
import type { PoemDraft } from "@/lib/poems/api";
import { setupStudio } from "@/test/studio";
import { DesignEditorRoute } from "./design-editor";
import { DesignHome } from "./design-home";

const route = vi.hoisted(() => ({ id: "d1", push: vi.fn() }));
vi.mock("next/navigation", () => ({
  useParams: () => ({ id: route.id }),
  usePathname: () => `/design/${route.id}`,
  useRouter: () => ({ push: route.push, replace: vi.fn() }),
}));

vi.mock("@/lib/design/fonts", () => ({ fontStack: () => "Test", ensureFonts: async () => {} }));

const api = vi.hoisted(() => ({
  listDesigns: vi.fn(),
  getDesign: vi.fn(),
  createDesign: vi.fn(),
  updateDesign: vi.fn(),
  duplicateDesign: vi.fn(),
  deleteDesign: vi.fn(),
  getBrand: vi.fn(),
  saveBrand: vi.fn(),
  suggestDesign: vi.fn(),
  uploadBackgroundPhoto: vi.fn(),
}));
vi.mock("@/lib/design/api", async (original) => ({ ...(await original<object>()), ...api }));

const companion = vi.hoisted(() => ({ getCompanionSettings: vi.fn() }));
vi.mock("@/lib/companion/api", async (original) => ({ ...(await original<object>()), ...companion }));

/** A canvas that measures each character as half its font size and records what's drawn. */
const drawn: string[] = [];
const fakeContext = {
  font: "10px Test",
  measureText(text: string) {
    return { width: text.length * 0.5 * Number(/([\d.]+)px/.exec(this.font)![1]) };
  },
  fillText: (text: string) => drawn.push(text),
  createLinearGradient: () => ({ addColorStop() {} }),
  setTransform() {},
  save() {},
  restore() {},
  clearRect() {},
  fillRect() {},
  strokeRect() {},
};

beforeEach(() => {
  drawn.length = 0;
  vi.spyOn(HTMLCanvasElement.prototype, "getContext").mockImplementation((() => fakeContext) as never);
  HTMLCanvasElement.prototype.toBlob = function (callback: BlobCallback) {
    callback(new Blob(["png"], { type: "image/png" }));
  };
  [...Object.values(api), ...Object.values(companion), route.push].forEach((fn) => fn.mockReset());
  api.getBrand.mockResolvedValue({ signature: "— Kishan", palette: ["#123456"], font: "SERIF", template: "NIGHT" });
  companion.getCompanionSettings.mockResolvedValue({ enabled: true, available: true });
});

afterEach(() => vi.restoreAllMocks());

const monsoon: PoemDraft = {
  title: "Monsoon",
  body: "The rain writes letters\non the tin roof all night,\n\nand no one answers.",
  language: "en",
  status: "DRAFT",
  tags: [],
};

async function withPoem(extra: Partial<PoemDraft> = {}) {
  const studio = await setupStudio();
  const poem = await studio.server.createPoem({ ...monsoon, ...extra, clientId: "seed", writtenAt: "2026-12-01T10:00:00Z" });
  await studio.engine.sync();
  return { ...studio, poem };
}

const design = (poemId: string, extra: Partial<Design> = {}): Design => ({
  id: "d1",
  poemId,
  name: "Monsoon",
  format: "PORTRAIT",
  template: "PAPER",
  style: templateStyle("PAPER"),
  lines: null,
  revision: 0,
  createdAt: "2026-12-05T10:00:00Z",
  updatedAt: "2026-12-05T10:00:00Z",
  ...extra,
});

describe("The design editor", () => {
  it("draws the poem with its title and signature, and saves a new template", async () => {
    const { render, poem } = await withPoem();
    api.getDesign.mockResolvedValue(design(poem.id));
    api.updateDesign.mockImplementation(async (_id: string, changes: object, revision: number) => ({ ...design(poem.id), ...changes, revision: revision + 1 }));
    render(<DesignEditorRoute />);

    await waitFor(() => expect(drawn).toContain("and no one answers."));
    expect(drawn).toEqual(expect.arrayContaining(["Monsoon", "The rain writes letters", "— Kishan"]));
    expect(screen.getByRole("img", { name: /Monsoon: The rain writes letters/ })).toBeInTheDocument();

    await userEvent.click(screen.getByRole("button", { name: "Night" }));
    await waitFor(() => expect(api.updateDesign).toHaveBeenCalled(), { timeout: 3000 });
    const [, changes, revision] = api.updateDesign.mock.calls[0];
    expect(changes).toMatchObject({ template: "NIGHT", style: templateStyle("NIGHT") });
    expect(revision).toBe(0);
    await waitFor(() => expect(screen.getByRole("status", { name: "" })).toHaveTextContent("Saved"));
  });

  it("uses chosen lines, warns about low contrast, and downloads a PNG", async () => {
    const { render, poem } = await withPoem();
    api.getDesign.mockResolvedValue(design(poem.id));
    api.updateDesign.mockImplementation(async (_id: string, changes: object, revision: number) => ({ ...design(poem.id), ...changes, revision: revision + 1 }));
    const createUrl = vi.fn(() => "blob:png");
    URL.createObjectURL = createUrl;
    URL.revokeObjectURL = vi.fn();
    render(<DesignEditorRoute />);
    await waitFor(() => expect(drawn).toContain("The rain writes letters"));

    await userEvent.click(screen.getByRole("radio", { name: "Chosen lines" }));
    const lines = screen.getByRole("list", { name: "Poem lines" });
    drawn.length = 0;
    await userEvent.click(within(lines).getByRole("checkbox", { name: "on the tin roof all night," }));
    await waitFor(() => expect(drawn).toContain("and no one answers."));
    expect(drawn).not.toContain("on the tin roof all night,");
    await waitFor(() => expect(api.updateDesign).toHaveBeenCalled(), { timeout: 3000 });
    expect(api.updateDesign.mock.calls.at(-1)![1].lines).toEqual([0, 3]);

    fireEvent.change(screen.getByLabelText("Text colour"), { target: { value: "#eeeae0" } });
    expect(await screen.findByText(/may be hard to read/)).toBeInTheDocument();

    await userEvent.click(screen.getByRole("button", { name: "Download PNG" }));
    await waitFor(() => expect(createUrl).toHaveBeenCalled());
  });

  it("puts the writer's own photo behind the text, even without Gemini", async () => {
    const { render, poem } = await withPoem({ aiExcluded: true });
    companion.getCompanionSettings.mockResolvedValue({ enabled: true, available: true, imagesAvailable: false });
    api.getDesign.mockResolvedValue(design(poem.id));
    api.updateDesign.mockImplementation(async (_id: string, changes: object, revision: number) => ({ ...design(poem.id), ...changes, revision: revision + 1 }));
    const photo = { imageId: "img1", averageColor: "#eeeeee", scrimColor: "#ffffff", scrimOpacity: 0.3, idea: null, reason: "", photo: true };
    api.uploadBackgroundPhoto.mockResolvedValue({ ...design(poem.id), revision: 1, backgroundImage: photo });
    vi.spyOn(globalThis, "fetch").mockRejectedValue(new Error("offline in tests"));
    render(<DesignEditorRoute />);
    await waitFor(() => expect(drawn).toContain("The rain writes letters"));

    expect(screen.getByRole("button", { name: /Paint a background/ })).toBeDisabled();
    expect(screen.getByText(/Your own photo still works/)).toBeInTheDocument();
    const file = new File(["jpeg"], "boats.jpg", { type: "image/jpeg" });
    await userEvent.upload(screen.getByLabelText("Your photo"), file);
    await waitFor(() => expect(api.uploadBackgroundPhoto).toHaveBeenCalledWith("d1", file));
    expect(await screen.findByText("Your photo.")).toBeInTheDocument();
    expect(screen.getByRole("slider", { name: "Shade over the picture" })).toHaveValue("0.3");
  });

  it("says when the text doesn't fit", async () => {
    const long = Array.from({ length: 120 }, (_, i) => `line ${i}`).join("\n");
    const { render, poem } = await withPoem({ body: long });
    api.getDesign.mockResolvedValue(design(poem.id, { format: "SQUARE" }));
    render(<DesignEditorRoute />);
    expect(await screen.findByText(/doesn't fit, even at the smallest size/)).toBeInTheDocument();
  });

  it("reloads the latest version after a conflict", async () => {
    const { render, poem } = await withPoem();
    api.getDesign.mockResolvedValueOnce(design(poem.id)).mockResolvedValue(design(poem.id, { name: "Changed elsewhere", revision: 4 }));
    api.updateDesign.mockRejectedValue(new ApiError(409, "REVISION_CONFLICT", "stale"));
    render(<DesignEditorRoute />);
    await userEvent.click(await screen.findByRole("button", { name: "Bold" }));
    expect(await screen.findByText(/changed in another tab or on another device/, {}, { timeout: 3000 })).toBeInTheDocument();
    expect(screen.getByLabelText("Name")).toHaveValue("Changed elsewhere");
  });

  it("applies the companion's suggestion, except for a poem kept away", async () => {
    const { render, poem } = await withPoem();
    api.getDesign.mockResolvedValue(design(poem.id));
    api.updateDesign.mockImplementation(async (_id: string, changes: object, revision: number) => ({ ...design(poem.id), ...changes, revision: revision + 1 }));
    api.suggestDesign.mockResolvedValue({
      lines: [0, 1],
      template: "DUSK",
      font: "HAND",
      background: ["#101820"],
      textColor: "#f5f0e6",
      accentColor: "#d98c6e",
      reason: "The first two lines stand alone.",
    });
    render(<DesignEditorRoute />);
    await userEvent.click(await screen.findByRole("button", { name: "Suggest a design" }));
    expect(await screen.findByText("The first two lines stand alone.")).toBeInTheDocument();
    expect(api.suggestDesign).toHaveBeenCalledWith(poem.id);
    expect(screen.getByRole("button", { name: "Dusk" })).toHaveAttribute("aria-pressed", "true");
    expect(screen.getByLabelText("Font")).toHaveValue("HAND");
    expect(screen.getByRole("radio", { name: "Chosen lines" })).toHaveAttribute("aria-checked", "true");
  });

  it("can't suggest for a poem kept away from the companion", async () => {
    const { render, poem } = await withPoem({ aiExcluded: true });
    api.getDesign.mockResolvedValue(design(poem.id));
    render(<DesignEditorRoute />);
    expect(await screen.findByRole("button", { name: "Suggest a design" })).toBeDisabled();
  });
});

describe("The Design Studio page", () => {
  it("lists designs, starts one from a poem in the brand kit's style, and saves the brand kit", async () => {
    const { render, poem } = await withPoem();
    api.listDesigns.mockResolvedValue([design(poem.id, { name: "For the feed", format: "SQUARE" })]);
    api.createDesign.mockResolvedValue(design(poem.id, { id: "d9" }));
    api.saveBrand.mockImplementation(async (brand: object) => brand);
    render(<DesignHome />);

    const list = await screen.findByRole("list", { name: "" });
    expect(await within(list).findByText("For the feed")).toBeInTheDocument();
    expect(within(list).getByText(/Square · Monsoon/)).toBeInTheDocument();

    await userEvent.click(screen.getByRole("button", { name: "New design" }));
    const poems = await screen.findByRole("list", { name: "Poems" });
    await userEvent.click(await within(poems).findByRole("button", { name: /Monsoon/ }));
    await waitFor(() => expect(route.push).toHaveBeenCalledWith("/design/d9"));
    expect(api.createDesign).toHaveBeenCalledWith({ poemId: poem.id, template: "NIGHT", style: templateStyle("NIGHT", "SERIF") });

    const signature = await screen.findByRole("textbox", { name: "Signature" });
    await userEvent.clear(signature);
    await userEvent.type(signature, "@kishan.writes ");
    fireEvent.change(screen.getByLabelText("New colour"), { target: { value: "#aa3300" } });
    await userEvent.click(screen.getByRole("button", { name: "Add colour" }));
    await userEvent.click(screen.getByRole("button", { name: "Remove #123456" }));
    await userEvent.click(screen.getByRole("button", { name: "Save brand kit" }));
    expect(api.saveBrand).toHaveBeenCalledWith({ signature: "@kishan.writes", palette: ["#aa3300"], font: "SERIF", template: "NIGHT" });
  });
});
