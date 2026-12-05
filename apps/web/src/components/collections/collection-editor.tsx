"use client";

import { keepPreviousData, useMutation, useQuery } from "@tanstack/react-query";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { CompanionPanel } from "@/components/companion/companion-panel";
import { ApiError } from "@/lib/api/client";
import {
  collectionExportUrl,
  collectionKeys,
  draftOfCollection,
  type Collection,
  type CollectionDraft,
  type Section,
} from "@/lib/collections/api";
import { isLocalId } from "@/lib/offline/db";
import { useRouteId } from "@/lib/route-id";
import { useDocumentTitle } from "@/lib/use-document-title";
import { NEEDS_CONNECTION, useOfflineSync, useOnline, useStableId, useSyncOnOpen } from "@/lib/offline/provider";
import { failureMessage, useStudio, type Studio } from "@/lib/offline/studio";
import type { CollectionBody } from "@/lib/offline/sync-api";
import { collectionBody } from "@/lib/offline/sync-engine";
import {
  addPoems,
  movePoem,
  movePoemToSection,
  moveSection,
  newSection,
  removePoem,
  removeSection,
  renameSection,
} from "@/lib/collections/structure";
import { poemKeys, type ExportFormat, type PoemSummary } from "@/lib/poems/api";
import { Autosaver, type SaveStatus } from "@/lib/poems/autosaver";
import { displayTitle, relativeTime } from "@/lib/poems/format";

const statusText: Record<SaveStatus, string> = {
  saved: "Saved",
  pending: "Unsaved changes",
  saving: "Saving…",
  error: "Couldn't save. Retrying…",
  conflict: "Not saved",
};

/** What gets saved: the structure with poem ids. */
const bodyOf = (draft: CollectionDraft): CollectionBody => ({
  title: draft.title,
  description: draft.description,
  sections: draft.sections.map((s) => ({ id: s.id, title: s.title, poemIds: s.poems.map((p) => p.id) })),
});

const smallButton =
  "rounded px-1.5 py-0.5 text-muted hover:bg-border/60 hover:text-foreground disabled:opacity-30 disabled:hover:bg-transparent";

/** Render inside <Suspense>: it reads the collection id from the URL. */
const collectionPath = (id: string) => `/collections/${id}`;

export function CollectionEditorRoute() {
  const routeId = useRouteId();
  const studio = useStudio();
  const id = useStableId("collection", routeId, collectionPath);
  useSyncOnOpen(id);

  const collection = useQuery({
    queryKey: collectionKeys.detail(id),
    queryFn: () => studio!.getCollection(id),
    enabled: Boolean(studio),
    refetchOnWindowFocus: false,
  });
  // Remount the editor after a reload so its draft starts from the latest copy.
  const [generation, setGeneration] = useState(0);

  if (!studio || collection.isPending) return <p className="text-muted" role="status">Opening collection…</p>;
  if (collection.isError) {
    const notFound = collection.error instanceof ApiError && collection.error.status === 404;
    return (
      <div role="alert" className="mx-auto max-w-2xl space-y-3">
        <p>{notFound ? "This collection doesn't exist or was deleted." : "Couldn't open this collection."}</p>
        <Link href="/collections" className="text-sm underline">
          Back to collections
        </Link>
      </div>
    );
  }
  return (
    <CollectionEditor
      key={`${id}:${generation}`}
      id={id}
      studio={studio}
      initial={collection.data}
      onReload={async () => {
        await collection.refetch();
        setGeneration((n) => n + 1);
      }}
    />
  );
}

function CollectionEditor({
  id,
  studio,
  initial,
  onReload,
}: {
  id: string;
  studio: Studio;
  initial: Collection;
  onReload: () => Promise<void>;
}) {
  const router = useRouter();
  const sync = useOfflineSync();
  const [draft, setDraft] = useState<CollectionDraft>(() => draftOfCollection(initial));
  const [status, setStatus] = useState<SaveStatus>("saved");
  const [lastSavedAt, setLastSavedAt] = useState(initial.updatedAt);
  const [panel, setPanel] = useState<"picker" | "companion" | null>(null);
  useDocumentTitle(draft.title.trim() || "Untitled collection");
  const pickerOpen = panel === "picker";
  const companionOpen = panel === "companion";
  const [actionError, setActionError] = useState<string | null>(null);
  /** The structure this editor last loaded or saved: saves are refused if it changed underneath. */
  const basedOn = useRef<CollectionBody>(bodyOf(draftOfCollection(initial)));
  const saverRef = useRef<Autosaver<CollectionDraft> | null>(null);

  useEffect(() => {
    const saver = new Autosaver<CollectionDraft>({
      save: async (value) => {
        const body = bodyOf(value);
        const saved = await studio.saveCollection(id, body, basedOn.current);
        basedOn.current = body;
        setLastSavedAt(saved.updatedAt);
      },
      onStatus: setStatus,
      delay: 800,
      isConflict: (error) => (error as { isConflict?: boolean } | null)?.isConflict === true,
    });
    saverRef.current = saver;
    return () => {
      void saver.flush().finally(() => saver.dispose());
    };
  }, [id, studio]);

  // Changes from elsewhere (another device, a poem added from the editor): show them when idle.
  useEffect(
    () =>
      sync?.engine.onEvent(async (event) => {
        if (event.type !== "data-changed" && event.type !== "collection-reset") return;
        const saver = saverRef.current;
        if (!saver || saver.hasUnsavedChanges || saver.currentStatus !== "saved") return;
        const latest = await sync.engine.getCollection(id);
        if (!latest || saver.hasUnsavedChanges) return;
        const resolve = async (c: CollectionBody) => ({
          ...c,
          sections: await Promise.all(
            c.sections.map(async (s) => ({ ...s, poemIds: await Promise.all(s.poemIds.map((p) => studio.resolveId(p))) })),
          ),
        });
        const [mine, theirs] = await Promise.all([resolve(basedOn.current), resolve(latest)]);
        if (JSON.stringify(collectionBody(mine)) !== JSON.stringify(collectionBody(theirs))) await onReload();
      }),
    [sync, studio, id, onReload],
  );

  useEffect(() => {
    function onBeforeUnload(event: BeforeUnloadEvent) {
      if (saverRef.current?.hasUnsavedChanges) event.preventDefault();
    }
    window.addEventListener("beforeunload", onBeforeUnload);
    return () => window.removeEventListener("beforeunload", onBeforeUnload);
  }, []);

  function change(patch: Partial<CollectionDraft>) {
    const next = { ...draft, ...patch };
    setDraft(next);
    saverRef.current?.update(next);
  }
  const setSections = (sections: Section[]) => change({ sections });

  /** Exports and the manuscript view come from the server: send waiting changes first. */
  async function onServer(): Promise<string> {
    await saverRef.current?.flush();
    return studio.onServer(id);
  }

  async function download(format: ExportFormat) {
    setActionError(null);
    try {
      const link = document.createElement("a");
      link.href = collectionExportUrl(await onServer(), format);
      link.download = "";
      document.body.append(link);
      link.click();
      link.remove();
    } catch (error) {
      setActionError(failureMessage(error));
    }
  }

  async function openPreview() {
    setActionError(null);
    const tab = window.open("", "_blank");
    try {
      const serverId = await onServer();
      if (tab) tab.location.href = `/print/collections/${serverId}`;
    } catch (error) {
      tab?.close();
      setActionError(failureMessage(error));
    }
  }

  const online = useOnline();
  const remove = useMutation({
    mutationFn: async () => {
      await saverRef.current?.flush();
      await studio.deleteCollection(id);
    },
    onSuccess: () => {
      saverRef.current?.dispose();
      router.push("/collections");
    },
  });

  const conflict = status === "conflict";
  const sections = draft.sections;
  const poemCount = sections.reduce((n, section) => n + section.poems.length, 0);
  const inCollection = new Set(sections.flatMap((section) => section.poems.map((poem) => poem.id)));

  return (
    <div className="mx-auto flex max-w-6xl gap-8">
      <article className="min-w-0 flex-1">
        <div className="flex flex-wrap items-center justify-between gap-3 text-sm">
          <Link href="/collections" className="text-muted hover:underline">
            ← Collections
          </Link>
          <div className="flex items-center gap-3">
            <span role="status" aria-live="polite" className={status === "error" || conflict ? "text-danger" : "text-muted"}>
              {status === "saved" ? `Saved ${relativeTime(lastSavedAt)}` : statusText[status]}
            </span>
            <button
              type="button"
              className="rounded-md border border-border px-2.5 py-1 hover:bg-border/40 disabled:opacity-50"
              aria-expanded={companionOpen}
              disabled={!online && !companionOpen}
              title={online ? undefined : NEEDS_CONNECTION}
              onClick={() => setPanel((open) => (open === "companion" ? null : "companion"))}
            >
              Ask the companion
            </button>
          </div>
        </div>

        {conflict && (
          <div role="alert" className="mt-4 rounded-lg border border-danger/40 bg-surface p-4 text-sm">
            <p className="font-medium">This collection was changed somewhere else.</p>
            <p className="mt-1 text-muted">
              Perhaps a poem was added from the editor. Reload to see the latest version; changes made here since
              the last save will be lost.
            </p>
            <button
              type="button"
              onClick={() => void onReload()}
              className="mt-3 rounded-md bg-accent px-3 py-1.5 font-medium text-accent-foreground"
            >
              Reload collection
            </button>
          </div>
        )}

        {/* min-w-0: a fieldset is otherwise as wide as its content, which overflows a phone. */}
        <fieldset disabled={conflict} className="mt-4 min-w-0 space-y-3">
          <input
            aria-label="Collection title"
            placeholder="Untitled collection"
            value={draft.title}
            maxLength={200}
            dir="auto"
            onChange={(e) => change({ title: e.target.value })}
            className="w-full bg-transparent font-serif text-3xl outline-none placeholder:text-muted/60"
          />
          <textarea
            aria-label="Description"
            placeholder="A note about this collection (optional)"
            value={draft.description}
            maxLength={2000}
            rows={2}
            dir="auto"
            onChange={(e) => change({ description: e.target.value })}
            className="w-full resize-y rounded-md border border-border bg-surface px-3 py-2 text-sm"
          />

          <div className="flex flex-wrap items-center justify-between gap-3 pt-2 text-sm">
            <span className="text-muted">
              {poemCount} {poemCount === 1 ? "poem" : "poems"} · {sections.length}{" "}
              {sections.length === 1 ? "section" : "sections"}
            </span>
            <div className="flex flex-wrap gap-2">
              <button
                type="button"
                onClick={() => setPanel((open) => (open === "picker" ? null : "picker"))}
                aria-expanded={pickerOpen}
                className="rounded-md bg-accent px-3 py-1.5 font-medium text-accent-foreground"
              >
                Add poems
              </button>
              <button
                type="button"
                onClick={() => setSections([...sections, newSection()])}
                className="rounded-md border border-border px-3 py-1.5"
              >
                Add section
              </button>
            </div>
          </div>

          <ol className="space-y-6 pt-2">
            {sections.map((section, sectionIndex) => (
              <li key={section.id} className="rounded-lg border border-border bg-surface p-4">
                <div className="flex items-center gap-2">
                  <input
                    aria-label={`Section ${sectionIndex + 1} title`}
                    placeholder={sections.length === 1 ? "Section title (optional)" : `Section ${sectionIndex + 1}`}
                    value={section.title}
                    maxLength={200}
                    dir="auto"
                    onChange={(e) => setSections(renameSection(sections, section.id, e.target.value))}
                    className="min-w-0 flex-1 bg-transparent font-serif text-lg outline-none placeholder:text-muted/60"
                  />
                  <button
                    type="button"
                    aria-label={`Move section ${sectionIndex + 1} up`}
                    disabled={sectionIndex === 0}
                    onClick={() => setSections(moveSection(sections, sectionIndex, -1))}
                    className={smallButton}
                  >
                    ↑
                  </button>
                  <button
                    type="button"
                    aria-label={`Move section ${sectionIndex + 1} down`}
                    disabled={sectionIndex === sections.length - 1}
                    onClick={() => setSections(moveSection(sections, sectionIndex, 1))}
                    className={smallButton}
                  >
                    ↓
                  </button>
                  {sections.length > 1 && (
                    <button
                      type="button"
                      aria-label={`Remove section ${sectionIndex + 1}`}
                      title="Remove the section; its poems join the section above"
                      onClick={() => setSections(removeSection(sections, sectionIndex))}
                      className={smallButton}
                    >
                      ✕
                    </button>
                  )}
                </div>

                {section.poems.length === 0 ? (
                  <p className="mt-3 text-sm text-muted">No poems in this section yet.</p>
                ) : (
                  <ol className="mt-3 divide-y divide-border">
                    {section.poems.map((poem, poemIndex) => {
                      const first = sectionIndex === 0 && poemIndex === 0;
                      const last = sectionIndex === sections.length - 1 && poemIndex === section.poems.length - 1;
                      return (
                        <li key={poem.id} className="flex items-center gap-2 py-2 text-sm">
                          <span className="w-6 shrink-0 text-right text-xs text-muted">{poemIndex + 1}</span>
                          <Link
                            href={`/write/${poem.id}`}
                            className={`min-w-0 flex-1 truncate font-serif text-base hover:underline ${
                              poem.deletedAt ? "text-muted line-through" : ""
                            }`}
                            lang={poem.language ?? undefined}
                            dir="auto"
                          >
                            {displayTitle(poem.title)}
                          </Link>
                          {poem.deletedAt && (
                            <span className="shrink-0 text-xs text-danger" title="Left out of the manuscript">
                              In trash
                            </span>
                          )}
                          {sections.length > 1 && (
                            <select
                              aria-label={`Section for ${displayTitle(poem.title)}`}
                              value={section.id}
                              onChange={(e) => setSections(movePoemToSection(sections, poem.id, e.target.value))}
                              className="max-w-32 shrink-0 rounded border border-border bg-surface px-1 py-0.5 text-xs"
                            >
                              {sections.map((s, i) => (
                                <option key={s.id} value={s.id}>
                                  {s.title.trim() || `Section ${i + 1}`}
                                </option>
                              ))}
                            </select>
                          )}
                          <button
                            type="button"
                            aria-label={`Move ${displayTitle(poem.title)} up`}
                            disabled={first}
                            onClick={() => setSections(movePoem(sections, sectionIndex, poemIndex, -1))}
                            className={smallButton}
                          >
                            ↑
                          </button>
                          <button
                            type="button"
                            aria-label={`Move ${displayTitle(poem.title)} down`}
                            disabled={last}
                            onClick={() => setSections(movePoem(sections, sectionIndex, poemIndex, 1))}
                            className={smallButton}
                          >
                            ↓
                          </button>
                          <button
                            type="button"
                            aria-label={`Remove ${displayTitle(poem.title)} from the collection`}
                            title="Remove from the collection (the poem stays in your library)"
                            onClick={() => setSections(removePoem(sections, poem.id))}
                            className={smallButton}
                          >
                            ✕
                          </button>
                        </li>
                      );
                    })}
                  </ol>
                )}
              </li>
            ))}
          </ol>
        </fieldset>

        <footer className="mt-8 flex flex-wrap items-center justify-between gap-3 border-t border-border pt-4 text-sm text-muted">
          <fieldset
            disabled={!online}
            title={online ? undefined : NEEDS_CONNECTION}
            className="flex items-center gap-3 disabled:opacity-50"
          >
            <button
              type="button"
              className="font-medium text-foreground enabled:hover:underline"
              onClick={() => void openPreview()}
            >
              Preview manuscript / PDF
            </button>
            <span>Export</span>
            <button type="button" className="enabled:hover:text-foreground enabled:hover:underline" onClick={() => void download("md")}>
              Markdown
            </button>
            <button type="button" className="enabled:hover:text-foreground enabled:hover:underline" onClick={() => void download("txt")}>
              Text
            </button>
          </fieldset>
          <button
            type="button"
            disabled={remove.isPending || !(online || isLocalId(id))}
            title={online || isLocalId(id) ? undefined : NEEDS_CONNECTION}
            className="text-danger enabled:hover:underline disabled:opacity-50"
            onClick={() => {
              if (window.confirm("Delete this collection? Its poems stay in your library.")) remove.mutate();
            }}
          >
            Delete collection
          </button>
        </footer>
        {remove.isError && <p className="mt-2 text-sm text-danger">{failureMessage(remove.error)}</p>}
        {actionError && (
          <p role="alert" className="mt-2 text-sm text-danger">
            {actionError}
          </p>
        )}
      </article>

      {pickerOpen && (
        <PoemPicker
          studio={studio}
          sections={sections}
          inCollection={inCollection}
          disabled={conflict}
          onAdd={(poems, sectionId) => setSections(addPoems(sections, poems, sectionId))}
          onClose={() => setPanel(null)}
        />
      )}
      {companionOpen && (
        <CompanionPanel
          type="COLLECTION"
          name={draft.title.trim() || "Untitled collection"}
          serverId={isLocalId(id) ? undefined : id}
          onClose={() => setPanel(null)}
          prepare={async () => {
            const serverId = await onServer();
            if (saverRef.current?.currentStatus === "conflict") {
              throw new ApiError(409, "UNSAVED", "This collection has changes that couldn't be saved yet. Reload it, then ask again.");
            }
            return serverId;
          }}
        />
      )}
    </div>
  );
}

function PoemPicker({
  studio,
  sections,
  inCollection,
  disabled,
  onAdd,
  onClose,
}: {
  studio: Studio;
  sections: Section[];
  inCollection: Set<string>;
  disabled: boolean;
  onAdd: (poems: PoemSummary[], sectionId: string) => void;
  onClose: () => void;
}) {
  const [text, setText] = useState("");
  const [query, setQuery] = useState("");
  const [sectionId, setSectionId] = useState(sections[sections.length - 1]?.id ?? "");
  const target = sections.some((s) => s.id === sectionId) ? sectionId : (sections[sections.length - 1]?.id ?? "");

  useEffect(() => {
    const timer = setTimeout(() => setQuery(text.trim()), 250);
    return () => clearTimeout(timer);
  }, [text]);

  const params = { q: query || undefined, sort: "written" as const, size: 50 };
  const poems = useQuery({
    queryKey: poemKeys.list(params),
    queryFn: () => studio.listPoems(params),
    placeholderData: keepPreviousData,
  });

  return (
    <aside aria-label="Add poems" className="sticky top-6 h-fit max-h-[calc(100vh-3rem)] w-80 shrink-0 overflow-hidden rounded-lg border border-border bg-surface">
      <div className="flex items-center justify-between border-b border-border px-4 py-3">
        <h2 className="font-medium">Add poems</h2>
        <button type="button" onClick={onClose} className={smallButton} aria-label="Close">
          ✕
        </button>
      </div>
      <div className="space-y-2 border-b border-border p-3">
        <input
          type="search"
          aria-label="Search poems to add"
          placeholder="Search titles and lines…"
          value={text}
          onChange={(e) => setText(e.target.value)}
          className="w-full rounded-md border border-border bg-background px-3 py-1.5 text-sm"
        />
        {sections.length > 1 && (
          <label className="flex items-center gap-2 text-xs text-muted">
            Add to
            <select
              value={target}
              onChange={(e) => setSectionId(e.target.value)}
              className="min-w-0 flex-1 rounded border border-border bg-background px-1 py-0.5"
            >
              {sections.map((s, i) => (
                <option key={s.id} value={s.id}>
                  {s.title.trim() || `Section ${i + 1}`}
                </option>
              ))}
            </select>
          </label>
        )}
      </div>
      <div className="max-h-[60vh] overflow-y-auto" aria-busy={poems.isFetching}>
        {poems.isPending && <p className="p-4 text-sm text-muted">Loading poems…</p>}
        {poems.isError && <p className="p-4 text-sm text-danger">Couldn&apos;t load poems.</p>}
        {poems.data?.items.length === 0 && <p className="p-4 text-sm text-muted">No poems match.</p>}
        <ul className="divide-y divide-border">
          {poems.data?.items.map((poem) => {
            const added = inCollection.has(poem.id);
            return (
              <li key={poem.id} className="flex items-center gap-2 px-4 py-2 text-sm">
                <span className="min-w-0 flex-1 truncate font-serif" lang={poem.language ?? undefined} dir="auto">
                  {displayTitle(poem.title)}
                </span>
                <button
                  type="button"
                  disabled={added || disabled}
                  aria-label={added ? `${displayTitle(poem.title)} is in the collection` : `Add ${displayTitle(poem.title)}`}
                  onClick={() => onAdd([poem], target)}
                  className="shrink-0 rounded border border-border px-2 py-0.5 text-xs disabled:border-transparent disabled:text-muted"
                >
                  {added ? "Added" : "Add"}
                </button>
              </li>
            );
          })}
        </ul>
        {poems.data && poems.data.totalItems > poems.data.items.length && (
          <p className="px-4 py-2 text-xs text-muted">
            Showing {poems.data.items.length} of {poems.data.totalItems}. Search to find others.
          </p>
        )}
      </div>
    </aside>
  );
}
