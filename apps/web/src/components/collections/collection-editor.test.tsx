import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import type { PoemDraft } from "@/lib/poems/api";
import { setupStudio } from "@/test/studio";
import { CollectionEditorRoute } from "./collection-editor";

const route = vi.hoisted(() => ({ id: "" }));
vi.mock("next/navigation", () => ({
  usePathname: () => `/collections/${encodeURIComponent(route.id)}`,
  useRouter: () => ({ push: vi.fn(), replace: vi.fn() }),
}));

const draft = (title: string): PoemDraft & { clientId: string; writtenAt: string } => ({
  title, body: title.toLowerCase(), language: "en", status: "DRAFT", tags: [], clientId: title, writtenAt: "2026-12-01T00:00:00Z",
});

beforeEach(() => window.history.replaceState(null, "", "/"));

describe("CollectionEditorRoute", () => {
  it("reorders and adds poems, saving to this browser and then the server", async () => {
    const { server, engine, render } = await setupStudio();
    const rain = await server.createPoem(draft("Rain"));
    const old = await server.createPoem(draft("Old"));
    const wind = await server.createPoem(draft("Wind"));
    await server.trashPoem(old.id);
    const c = await server.createCollection({ title: "Monsoon", description: "", clientId: "c" });
    await server.updateCollection(c.id, { title: "Monsoon", description: "", sections: [{ id: "s1", title: "Before", poemIds: [rain.id, old.id] }] }, 0);
    await engine.sync();
    route.id = c.id;

    const user = userEvent.setup();
    render(<CollectionEditorRoute />);
    expect(await screen.findByDisplayValue("Monsoon")).toBeInTheDocument();
    expect(screen.getByText("In trash")).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "Move Rain down" }));
    await user.click(screen.getByRole("button", { name: "Add poems" }));
    const picker = screen.getByRole("complementary", { name: "Add poems" });
    expect(await within(picker).findByRole("button", { name: "Rain is in the collection" })).toBeDisabled();
    await user.click(within(picker).getByRole("button", { name: "Add Wind" }));

    await screen.findByText(/^Saved/, {}, { timeout: 3000 });
    await vi.waitFor(async () =>
      expect((await engine.getCollection(c.id))?.sections[0].poemIds).toEqual([old.id, rain.id, wind.id]),
    );
    await engine.sync();
    expect(server.collections.get(c.id)?.sections[0].poemIds).toEqual([old.id, rain.id, wind.id]);
  });

  it("builds a collection offline with a poem written offline", async () => {
    const { server, engine, render, setOnline } = await setupStudio();
    setOnline(false);
    const poem = await engine.createPoem({ title: "Train" });
    const collection = await engine.createCollection("Journeys");
    route.id = collection.id;

    const user = userEvent.setup();
    render(<CollectionEditorRoute />);
    expect(await screen.findByDisplayValue("Journeys")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Add poems" }));
    await user.click(await screen.findByRole("button", { name: "Add Train" }));
    await screen.findByText(/^Saved/, {}, { timeout: 3000 });

    setOnline(true);
    await engine.sync();
    const [savedPoem] = server.poems.values();
    const [saved] = server.collections.values();
    expect(saved.title).toBe("Journeys");
    expect(saved.sections.flatMap((s) => s.poemIds)).toEqual([savedPoem.id]);
    expect(await engine.resolveId(poem.id)).toBe(savedPoem.id);
    await vi.waitFor(() => expect(window.location.pathname).toBe(`/collections/${saved.id}`));
  });
});
