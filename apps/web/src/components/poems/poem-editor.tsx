"use client";

import { useMutation, useQuery } from "@tanstack/react-query";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { ApiError } from "@/lib/api/client";
import { isLocalId, type LocalPoem } from "@/lib/offline/db";
import { useRouteId } from "@/lib/route-id";
import { useDocumentTitle } from "@/lib/use-document-title";
import { NEEDS_CONNECTION, useOfflineSync, useOnline, useStableId, useSyncOnOpen } from "@/lib/offline/provider";
import { failureMessage, useStudio, type Studio } from "@/lib/offline/studio";
import { sameDraft } from "@/lib/offline/sync-engine";
import {
  draftOf,
  exportUrl,
  KIND_IDS,
  kindOf,
  POEM_KINDS,
  poemKeys,
  type ExportFormat,
  type PoemKind,
  type Poem,
  type PoemDraft,
  type PoemStatus,
} from "@/lib/poems/api";
import { PoemCollections } from "@/components/collections/poem-collections";
import { CompanionPanel } from "@/components/companion/companion-panel";
import { Autosaver, type SaveStatus } from "@/lib/poems/autosaver";
import { displayTitle, languages, relativeTime, statusLabels } from "@/lib/poems/format";
import { countLines, countWords } from "@/lib/poems/text";
import { TagInput } from "./tag-input";
import { AnalysisPanel } from "@/components/literary/analysis-panel";
import { useNewDesign } from "@/lib/design/use-new-design";
import { useNewPost } from "@/lib/publishing/use-new-post";
import { clearPromptNote, type PromptNote, readPromptNote } from "@/lib/literary/prompt-note";
import { VersionsPanel } from "./versions-panel";

/** Reads the poem id from the URL; render inside <Suspense>. */
const poemPath = (id: string) => `/write/${id}`;

export function PoemEditorRoute() {
  const id = useRouteId();
  const current = useStableId("poem", id, poemPath);
  useSyncOnOpen(current);
  return <PoemLoader key={current} id={current} />;
}

function PoemLoader({ id }: { id: string }) {
  const studio = useStudio();
  // Bumped to remount the editor with the latest text (after a restore, a conflict, or an edit from elsewhere).
  const [generation, setGeneration] = useState(0);
  const [reopen, setReopen] = useState<EditorPanel>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const poem = useQuery({
    queryKey: poemKeys.detail(id),
    queryFn: () => studio!.getPoem(id),
    enabled: Boolean(studio),
    refetchOnWindowFocus: false,
  });

  if (!studio || poem.isPending) {
    return <p className="text-muted" role="status">Opening poem…</p>;
  }
  if (poem.isError) {
    const notFound = poem.error instanceof ApiError && poem.error.status === 404;
    const notHere = poem.error instanceof ApiError && poem.error.code === "NOT_AVAILABLE_OFFLINE";
    return (
      <div role="alert" className="max-w-xl space-y-3">
        <p>
          {notHere
            ? "This poem isn't on this device yet. Open it again when you're online."
            : notFound
              ? "This poem doesn't exist or was deleted."
              : "Couldn't open this poem."}
        </p>
        <div className="flex gap-3 text-sm">
          {!notFound && (
            <button className="rounded-md border border-border px-3 py-1.5" onClick={() => poem.refetch()}>
              Try again
            </button>
          )}
          <Link className="rounded-md border border-border px-3 py-1.5" href="/library">
            Go to the library
          </Link>
        </div>
      </div>
    );
  }

  /** Remounts the editor with the latest text, optionally with a side panel open. */
  async function reload(message: string | null = null, panel: EditorPanel = null) {
    await poem.refetch();
    setNotice(message);
    setReopen(panel);
    setGeneration((g) => g + 1);
  }

  if (poem.data.deletedAt) {
    return <TrashedPoem id={id} poem={poem.data} studio={studio} onRestored={() => reload()} />;
  }
  return (
    <>
      {notice && (
        <div role="status" className="mx-auto mb-4 flex max-w-2xl items-start justify-between gap-3 rounded-lg border border-border bg-surface p-3 text-sm">
          <p>{notice}</p>
          <button type="button" className="text-muted hover:underline" onClick={() => setNotice(null)}>
            Dismiss
          </button>
        </div>
      )}
      <PoemEditor key={generation} id={id} initial={poem.data} studio={studio} onReload={reload} initialPanel={reopen} />
    </>
  );
}

const statusText: Record<SaveStatus, string> = {
  saved: "Saved",
  pending: "Unsaved changes",
  saving: "Saving…",
  error: "Couldn't save. Retrying…",
  conflict: "Not saved",
};

type EditorPanel = "versions" | "analysis" | "companion" | null;

function PoemEditor({
  id,
  initial,
  studio,
  onReload,
  initialPanel = null,
}: {
  id: string;
  initial: LocalPoem;
  studio: Studio;
  onReload: (notice?: string | null, panel?: EditorPanel) => Promise<void>;
  initialPanel?: EditorPanel;
}) {
  const router = useRouter();
  const sync = useOfflineSync();
  const [draft, setDraft] = useState<PoemDraft>(() => draftOf(initial));
  const [status, setStatus] = useState<SaveStatus>("saved");
  const [lastSavedAt, setLastSavedAt] = useState(initial.updatedAt);
  const [panel, setPanel] = useState<EditorPanel>(initialPanel);
  useDocumentTitle(displayTitle(draft.title));
  const versionsOpen = panel === "versions";
  const kind = kindOf(draft);
  const companionOpen = panel === "companion" && !draft.aiExcluded;
  const analysisOpen = panel === "analysis" && !draft.aiExcluded;
  const online = useOnline();
  const newDesign = useNewDesign();
  const newPost = useNewPost();
  const [actionError, setActionError] = useState<string | null>(null);
  /** The text this editor last loaded or saved: saves are refused if the poem changed underneath it. */
  const basedOn = useRef<PoemDraft>(draftOf(initial));
  const saverRef = useRef<Autosaver<PoemDraft> | null>(null);

  useEffect(() => {
    const saver = new Autosaver<PoemDraft>({
      // Saves go to this browser first (instant, works offline); syncing sends them on.
      save: async (value) => {
        const saved = await studio.savePoem(id, value, basedOn.current);
        basedOn.current = value;
        setLastSavedAt(saved.updatedAt);
      },
      onStatus: setStatus,
      isConflict: (error) => (error as { isConflict?: boolean } | null)?.isConflict === true,
    });
    saverRef.current = saver;
    return () => {
      // Leaving the page: save what's left, then stop.
      void saver.flush().finally(() => saver.dispose());
    };
  }, [id, studio]);

  // An edit from another device arrived: show it, unless the writer is mid-edit
  // (then their next save reports the conflict and keeps their text as a version).
  useEffect(
    () =>
      sync?.engine.onEvent(async (event) => {
        const conflict = event.type === "poem-conflict" && (await studio.resolveId(id)) === event.id;
        if (!conflict && !(event.type === "data-changed" && event.source === "server")) return;
        const saver = saverRef.current;
        if (!saver || saver.hasUnsavedChanges || saver.currentStatus !== "saved") return;
        const latest = await studio.getPoem(id).catch(() => null);
        if (!latest || latest.deletedAt || sameDraft(draftOf(latest), basedOn.current)) return;
        if (saver.hasUnsavedChanges) return; // started typing meanwhile
        // Decided by the poem, not the event: both events of one sync may get here, in either order.
        const lostToNewer = Boolean(latest.conflictAt) && latest.conflictAt !== initial.conflictAt;
        await onReload(
          lostToNewer
            ? "This poem was changed on another device while you were offline. This is the newer text; yours is kept in Versions."
            : null,
        );
      }),
    [sync, studio, id, onReload, initial.conflictAt],
  );

  useEffect(() => {
    function onKeyDown(event: KeyboardEvent) {
      if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === "s") {
        event.preventDefault();
        void saverRef.current?.flush();
      }
    }
    function onBeforeUnload(event: BeforeUnloadEvent) {
      if (saverRef.current?.hasUnsavedChanges) event.preventDefault();
    }
    window.addEventListener("keydown", onKeyDown);
    window.addEventListener("beforeunload", onBeforeUnload);
    return () => {
      window.removeEventListener("keydown", onKeyDown);
      window.removeEventListener("beforeunload", onBeforeUnload);
    };
  }, []);

  /** Saves and syncs the editor's text, then gives the server id: for what the server reads (companion, analysis). */
  async function onServer(): Promise<string> {
    await saverRef.current?.flush();
    const saved = saverRef.current?.currentStatus;
    if (saved === "conflict" || saved === "error") {
      throw new ApiError(409, "UNSAVED", "This poem has changes that couldn't be saved yet. Sort those out, then ask again.");
    }
    return studio.onServer(id);
  }

  function change(patch: Partial<PoemDraft>) {
    const next = { ...draft, ...patch };
    setDraft(next);
    saverRef.current?.update(next);
  }

  /** Saves pending edits first so the file has the latest text. */
  async function download(format: ExportFormat) {
    setActionError(null);
    try {
      await saverRef.current?.flush();
      const serverId = await studio.onServer(id);
      const link = document.createElement("a");
      link.href = exportUrl(serverId, format);
      link.download = "";
      document.body.append(link);
      link.click();
      link.remove();
    } catch (error) {
      setActionError(failureMessage(error));
    }
  }

  /** The print view reads from the server: open the tab now (a direct click), point it there once synced. */
  async function openPrint() {
    setActionError(null);
    const tab = window.open("", "_blank");
    try {
      await saverRef.current?.flush();
      const serverId = await studio.onServer(id);
      if (tab) tab.location.href = `/print/poems/${serverId}`;
    } catch (error) {
      tab?.close();
      setActionError(failureMessage(error));
    }
  }

  const trash = useMutation({
    mutationFn: async () => {
      await saverRef.current?.flush();
      await studio.trashPoem(id);
    },
    onSuccess: () => router.push("/library"),
  });

  const conflict = status === "conflict";

  return (
    <div className={`mx-auto flex max-w-6xl gap-8 ${versionsOpen ? "lg:pr-0" : ""}`}>
      <article className="min-w-0 flex-1">
        <div className="mx-auto max-w-2xl">
          <div className="mb-6 flex flex-wrap items-center justify-between gap-3 text-sm">
            <Link href="/library" className="text-muted hover:underline">
              ← Library
            </Link>
            <div className="flex items-center gap-3">
              <span role="status" aria-live="polite" className={status === "error" || conflict ? "text-danger" : "text-muted"}>
                {status === "saved" ? `Saved ${relativeTime(lastSavedAt)}` : statusText[status]}
              </span>
              <button
                type="button"
                className="rounded-md border border-border px-2.5 py-1 hover:bg-border/40 disabled:opacity-50"
                aria-expanded={versionsOpen}
                disabled={!online && !versionsOpen}
                title={online ? undefined : NEEDS_CONNECTION}
                onClick={() => setPanel((open) => (open === "versions" ? null : "versions"))}
              >
                Versions
              </button>
              <button
                type="button"
                className="rounded-md border border-border px-2.5 py-1 hover:bg-border/40 disabled:opacity-50"
                aria-expanded={analysisOpen}
                disabled={(!online || Boolean(draft.aiExcluded)) && !analysisOpen}
                title={draft.aiExcluded ? `This ${POEM_KINDS[kind].noun} is kept away from the companion` : online ? undefined : NEEDS_CONNECTION}
                onClick={() => setPanel((open) => (open === "analysis" ? null : "analysis"))}
              >
                Analysis
              </button>
              <button
                type="button"
                className="rounded-md border border-border px-2.5 py-1 hover:bg-border/40 disabled:opacity-50"
                aria-expanded={companionOpen}
                disabled={(!online || Boolean(draft.aiExcluded)) && !companionOpen}
                title={draft.aiExcluded ? `This ${POEM_KINDS[kind].noun} is kept away from the companion` : online ? undefined : NEEDS_CONNECTION}
                onClick={() => setPanel((open) => (open === "companion" ? null : "companion"))}
              >
                Ask the companion
              </button>
            </div>
          </div>

          {conflict && (
            <div role="alert" className="mb-6 rounded-lg border border-danger/40 bg-danger/5 p-4 text-sm">
              <p className="font-medium">This poem was changed in another tab or on another device.</p>
              <p className="mt-1 text-muted">
                Your latest edits here weren&apos;t saved over it. They&apos;re kept in Versions, so you can bring them
                back.
              </p>
              <button
                type="button"
                className="mt-3 rounded-md bg-accent px-3 py-1.5 font-medium text-accent-foreground"
                onClick={() => void onReload()}
              >
                Load the latest version
              </button>
            </div>
          )}

          <PromptNoteBox poemId={id} />

          <input
            aria-label="Title"
            placeholder="Untitled"
            value={draft.title}
            maxLength={200}
            readOnly={conflict}
            lang={draft.language ?? undefined}
            dir="auto"
            onChange={(e) => change({ title: e.target.value })}
            className="w-full bg-transparent font-serif text-3xl outline-none placeholder:text-muted/60"
          />

          <div className="mt-4 flex flex-wrap items-center gap-x-4 gap-y-2 text-sm">
            <label className="flex items-center gap-1.5">
              <span className="text-muted">Kind</span>
              <select
                value={kind}
                disabled={conflict}
                onChange={(e) => change({ kind: e.target.value as PoemKind })}
                className="rounded-md border border-border bg-surface px-2 py-1"
              >
                {KIND_IDS.map((value) => (
                  <option key={value} value={value}>
                    {POEM_KINDS[value].label}
                  </option>
                ))}
              </select>
            </label>
            <label className="flex items-center gap-1.5">
              <span className="text-muted">Status</span>
              <select
                value={draft.status}
                disabled={conflict}
                onChange={(e) => change({ status: e.target.value as PoemStatus })}
                className="rounded-md border border-border bg-surface px-2 py-1"
              >
                {Object.entries(statusLabels).map(([value, label]) => (
                  <option key={value} value={value}>
                    {label}
                  </option>
                ))}
              </select>
            </label>
            <label className="flex items-center gap-1.5">
              <span className="text-muted">Language</span>
              <select
                value={draft.language ?? ""}
                disabled={conflict}
                onChange={(e) => change({ language: e.target.value || null })}
                className="rounded-md border border-border bg-surface px-2 py-1"
              >
                <option value="">Not set</option>
                {languages.map((language) => (
                  <option key={language.code} value={language.code}>
                    {language.label}
                  </option>
                ))}
              </select>
            </label>
            <div className="min-w-48 flex-1">
              <TagInput tags={draft.tags} disabled={conflict} onChange={(tags) => change({ tags })} />
            </div>
          </div>
          <label
            className="mt-3 flex w-fit items-center gap-2 text-sm text-muted"
            title={`The companion won't search, read or send this ${POEM_KINDS[kind].noun} to OpenAI. Works offline.`}
          >
            <input
              type="checkbox"
              checked={Boolean(draft.aiExcluded)}
              disabled={conflict}
              onChange={(e) => change({ aiExcluded: e.target.checked })}
            />
            Keep away from the companion
          </label>

          <textarea
            aria-label="Poem"
            placeholder="Begin here…"
            value={draft.body}
            readOnly={conflict}
            lang={draft.language ?? undefined}
            dir="auto"
            spellCheck
            onChange={(e) => change({ body: e.target.value })}
            className="mt-6 min-h-[60vh] w-full resize-none bg-transparent font-serif text-lg leading-8 outline-none [field-sizing:content] placeholder:text-muted/60"
          />

          <footer className="mt-6 flex flex-wrap items-center justify-between gap-3 border-t border-border pt-4 text-sm text-muted">
            <span>
              {countWords(draft.body)} words · {countLines(draft.body)} {kind === "POEM" ? "lines" : "paragraphs"}
            </span>
            <fieldset
              disabled={!online}
              title={online ? undefined : NEEDS_CONNECTION}
              className="flex items-center gap-3 disabled:opacity-50"
            >
              <span>Export</span>
              <button type="button" className="enabled:hover:text-foreground enabled:hover:underline" onClick={() => void download("txt")}>
                Text
              </button>
              <button type="button" className="enabled:hover:text-foreground enabled:hover:underline" onClick={() => void download("md")}>
                Markdown
              </button>
              <button type="button" className="enabled:hover:text-foreground enabled:hover:underline" onClick={() => void openPrint()}>
                PDF / Print
              </button>
            </fieldset>
            <button
              type="button"
              disabled={!online || newDesign.isPending}
              title={online ? undefined : NEEDS_CONNECTION}
              className="enabled:hover:text-foreground enabled:hover:underline disabled:opacity-50"
              onClick={async () => {
                setActionError(null);
                await saverRef.current?.flush();
                newDesign.mutate({ studio, poemId: id });
              }}
            >
              {newDesign.isPending ? "Starting a design…" : "Design an image"}
            </button>
            <button
              type="button"
              disabled={!online || newPost.isPending}
              title={online ? undefined : NEEDS_CONNECTION}
              className="enabled:hover:text-foreground enabled:hover:underline disabled:opacity-50"
              onClick={async () => {
                setActionError(null);
                await saverRef.current?.flush();
                newPost.mutate({ studio, poemId: id });
              }}
            >
              {newPost.isPending ? "Starting a post…" : "Plan a post"}
            </button>
            <button
              type="button"
              className="hover:text-danger hover:underline disabled:opacity-60"
              disabled={trash.isPending}
              onClick={() => {
                if (window.confirm(`Move "${displayTitle(draft.title)}" to the trash?`)) trash.mutate();
              }}
            >
              Move to trash
            </button>
          </footer>
          <div className="mt-3">
            <PoemCollections poemId={id} />
          </div>
          {newDesign.isError && (
            <p role="alert" className="mt-2 text-sm text-danger">
              Couldn&apos;t start a design: {failureMessage(newDesign.error)}
            </p>
          )}
          {newPost.isError && (
            <p role="alert" className="mt-2 text-sm text-danger">
              Couldn&apos;t start a post: {failureMessage(newPost.error)}
            </p>
          )}
          {trash.isError && (
            <p role="alert" className="mt-2 text-sm text-danger">
              Couldn&apos;t move this poem to the trash. Try again.
            </p>
          )}
          {actionError && (
            <p role="alert" className="mt-2 text-sm text-danger">
              {actionError}
            </p>
          )}
        </div>
      </article>

      {versionsOpen && (
        <VersionsPanel
          poemId={id}
          studio={studio}
          onClose={() => setPanel(null)}
          prepare={async () => {
            await saverRef.current?.flush();
            if (saverRef.current?.currentStatus === "conflict" || saverRef.current?.currentStatus === "error") {
              throw new Error("Unsaved changes");
            }
          }}
          onRestored={() => onReload()}
        />
      )}
      {analysisOpen && (
        <AnalysisPanel
          poemId={id}
          kind={kind}
          prepare={onServer}
          onUseTitle={(title) => change({ title })}
          onClose={() => setPanel(null)}
        />
      )}
      {companionOpen && (
        <CompanionPanel
          type="POEM"
          kind={kind}
          name={displayTitle(draft.title)}
          serverId={isLocalId(id) ? undefined : id}
          language={draft.language}
          onClose={() => setPanel(null)}
          prepare={onServer}
          onApplied={(proposal, poemId) => {
            if (proposal.kind !== "REVISION") return;
            void studio.resolveId(id).then((serverId) => {
              if (serverId === poemId) {
                void onReload("Applied the companion's revision. The text it replaced is in Versions.", "companion");
              }
            });
          }}
        />
      )}
    </div>
  );
}

function TrashedPoem({
  id,
  poem,
  studio,
  onRestored,
}: {
  id: string;
  poem: Poem;
  studio: Studio;
  onRestored: () => void;
}) {
  const router = useRouter();
  const online = useOnline() || isLocalId(id);
  const restore = useMutation({ mutationFn: () => studio.restorePoem(id), onSuccess: onRestored });
  const destroy = useMutation({
    mutationFn: () => studio.deletePoemForever(id),
    onSuccess: () => router.push("/library?trashed=true"),
  });
  const failure = restore.error ?? destroy.error;

  return (
    <article className="mx-auto max-w-2xl">
      <div role="status" className="mb-6 rounded-lg border border-border bg-surface p-4 text-sm">
        <p className="font-medium">This poem is in the trash.</p>
        <div className="mt-3 flex gap-3">
          <button
            className="rounded-md bg-accent px-3 py-1.5 font-medium text-accent-foreground disabled:opacity-60"
            disabled={restore.isPending}
            onClick={() => restore.mutate()}
          >
            Restore
          </button>
          <button
            className="rounded-md border border-border px-3 py-1.5 text-danger disabled:opacity-60"
            disabled={destroy.isPending || !online}
            title={online ? undefined : NEEDS_CONNECTION}
            onClick={() => {
              if (window.confirm("Delete this poem and all its versions forever? This can't be undone.")) {
                destroy.mutate();
              }
            }}
          >
            Delete forever
          </button>
        </div>
        {failure && <p className="mt-2 text-danger">{failureMessage(failure)}</p>}
      </div>
      <h1 className="font-serif text-3xl" lang={poem.language ?? undefined} dir="auto">
        {displayTitle(poem.title)}
      </h1>
      <p className="mt-6 whitespace-pre-wrap font-serif text-lg leading-8" lang={poem.language ?? undefined} dir="auto">
        {poem.body}
      </p>
    </article>
  );
}

/** The prompt this poem was started from on the Inspiration page, until dismissed (PRD LIT-09). */
function PromptNoteBox({ poemId }: { poemId: string }) {
  // The editor only renders once the poem is read from this browser, so storage is there.
  const [note, setNote] = useState<PromptNote | null>(() => readPromptNote(poemId));
  if (!note) return null;
  return (
    <aside aria-label="Prompt" className="mb-6 rounded-lg border border-border bg-surface p-3 text-sm">
      <div className="flex items-start justify-between gap-3">
        <div className="min-w-0">
          <p className="font-medium" dir="auto">
            {note.title}
          </p>
          <p className="mt-1 text-muted" dir="auto">
            {note.prompt}
          </p>
        </div>
        <button
          type="button"
          className="shrink-0 text-muted hover:underline"
          onClick={() => {
            clearPromptNote(poemId);
            setNote(null);
          }}
        >
          Dismiss
        </button>
      </div>
    </aside>
  );
}
