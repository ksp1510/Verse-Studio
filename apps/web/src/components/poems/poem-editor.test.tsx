import { fireEvent, screen } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import type { PoemDraft } from "@/lib/poems/api";
import { setupStudio } from "@/test/studio";
import { PoemEditorRoute } from "./poem-editor";

const route = vi.hoisted(() => ({ id: "p1", push: vi.fn() }));
vi.mock("next/navigation", () => ({
  usePathname: () => `/write/${encodeURIComponent(route.id)}`,
  useRouter: () => ({ push: route.push, replace: vi.fn() }),
}));

const monsoon: PoemDraft = { title: "Monsoon", body: "Rain on tin", language: "en", status: "DRAFT", tags: ["weather"] };

/** A studio whose server holds one poem, already downloaded into this browser. */
async function withPoem(extra: Partial<PoemDraft> = {}) {
  const studio = await setupStudio();
  const poem = await studio.server.createPoem({ ...monsoon, ...extra, clientId: "seed", writtenAt: "2026-12-01T10:00:00Z" });
  await studio.engine.sync();
  route.id = poem.id;
  return { ...studio, poem };
}

const poemBox = () => screen.findByLabelText("Poem");

beforeEach(() => {
  route.push.mockReset();
  window.history.replaceState(null, "", "/");
});

describe("PoemEditor", () => {
  it("saves to this browser as you type and syncs it to the server", async () => {
    const { server, engine, poem, render } = await withPoem();
    render(<PoemEditorRoute />);

    fireEvent.change(await poemBox(), { target: { value: "Rain on tin roofs" } });
    expect(screen.getByText("Unsaved changes")).toBeInTheDocument();
    expect(screen.getByText("4 words · 1 lines")).toBeInTheDocument();
    await screen.findByText(/^Saved/, {}, { timeout: 3000 });

    expect((await engine.getPoem(poem.id))?.body).toBe("Rain on tin roofs");
    await engine.sync();
    expect(server.poems.get(poem.id)?.body).toBe("Rain on tin roofs");
  });

  it("keeps working offline and sends the text once back online", async () => {
    const { server, engine, poem, render, setOnline } = await withPoem();
    setOnline(false);
    render(<PoemEditorRoute />);

    fireEvent.change(await poemBox(), { target: { value: "Written on a train" } });
    await screen.findByText(/^Saved/, {}, { timeout: 3000 });
    await engine.sync();
    expect(engine.currentStatus).toMatchObject({ state: "offline", pending: 1 });

    setOnline(true);
    await engine.sync();
    expect(server.poems.get(poem.id)?.body).toBe("Written on a train");
  });

  it("shows an edit from another device when you're not typing", async () => {
    const { server, engine, poem, render } = await withPoem();
    render(<PoemEditorRoute />);
    expect(await poemBox()).toHaveValue("Rain on tin");

    server.editElsewhere(poem.id, "Their text");
    await engine.sync();
    await vi.waitFor(() => expect(screen.getByLabelText("Poem")).toHaveValue("Their text"));
  });

  it("stops and keeps your text when the poem changed elsewhere mid-edit", async () => {
    const { server, engine, poem, render } = await withPoem();
    render(<PoemEditorRoute />);

    fireEvent.change(await poemBox(), { target: { value: "My text" } });
    // Before the autosave runs, another device's edit arrives.
    server.editElsewhere(poem.id, "Their text");
    await engine.sync();

    expect(await screen.findByRole("alert", {}, { timeout: 3000 })).toHaveTextContent(
      "This poem was changed in another tab or on another device.",
    );
    expect(screen.getByLabelText("Poem")).toHaveAttribute("readonly");

    // Once synced, the server keeps "My text" as a version (sent against the old revision).
    server.calls = [];
    await engine.sync();
    expect(server.calls).toContain(`updatePoem ${poem.id} My text`);
    expect(server.poems.get(poem.id)?.body).toBe("Their text");

    fireEvent.click(screen.getByRole("button", { name: "Load the latest version" }));
    await vi.waitFor(() => expect(screen.getByLabelText("Poem")).toHaveValue("Their text"));
    expect(screen.getByLabelText("Poem")).not.toHaveAttribute("readonly");
  });

  it("tells you when your offline edit lost to a newer one, and shows the newer text", async () => {
    const { server, engine, poem, render, setOnline } = await withPoem();
    setOnline(false);
    render(<PoemEditorRoute />);
    fireEvent.change(await poemBox(), { target: { value: "Mine, on a train" } });
    await screen.findByText(/^Saved/, {}, { timeout: 3000 });

    server.editElsewhere(poem.id, "Theirs, at home");
    setOnline(true);
    await engine.sync();

    expect(await screen.findByText(/changed on another device while you were offline/, {}, { timeout: 3000 })).toBeInTheDocument();
    expect(screen.getByLabelText("Poem")).toHaveValue("Theirs, at home");
  });

  it("gives a poem written offline its real address once it syncs", async () => {
    const studio = await setupStudio();
    studio.setOnline(false);
    const draft = await studio.engine.createPoem();
    route.id = draft.id;
    studio.render(<PoemEditorRoute />);

    fireEvent.change(await poemBox(), { target: { value: "New, offline" } });
    await screen.findByText(/^Saved/, {}, { timeout: 3000 });
    studio.setOnline(true);
    await studio.engine.sync();

    const [saved] = studio.server.poems.values();
    expect(saved.body).toBe("New, offline");
    await vi.waitFor(() => expect(window.location.pathname).toBe(`/write/${saved.id}`));
    expect(screen.getByLabelText("Poem")).toHaveValue("New, offline"); // still the same editor
  });

  it("moves to the real address even when the poem synced before the editor opened", async () => {
    const studio = await setupStudio();
    const draft = await studio.engine.createPoem({ title: "Quick" });
    await studio.engine.sync();
    route.id = draft.id;
    studio.render(<PoemEditorRoute />);

    const [saved] = studio.server.poems.values();
    await vi.waitFor(() => expect(window.location.pathname).toBe(`/write/${saved.id}`));
    expect(await screen.findByLabelText("Title")).toHaveValue("Quick");
  });

  it("shows a poem in the trash read-only", async () => {
    const { server, engine, poem, render } = await withPoem();
    await server.trashPoem(poem.id);
    await engine.sync();
    render(<PoemEditorRoute />);

    expect(await screen.findByText("This poem is in the trash.")).toBeInTheDocument();
    expect(screen.queryByLabelText("Poem")).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Restore" })).toBeInTheDocument();
  });

  it("explains a missing poem, and one not on this device yet", async () => {
    const studio = await setupStudio();
    route.id = "nope";
    const first = studio.render(<PoemEditorRoute />);
    expect(await screen.findByRole("alert")).toHaveTextContent("This poem doesn't exist or was deleted.");
    first.unmount();

    studio.setOnline(false);
    route.id = "elsewhere";
    studio.render(<PoemEditorRoute />);
    expect(await screen.findByRole("alert")).toHaveTextContent("This poem isn't on this device yet.");
  });
});
