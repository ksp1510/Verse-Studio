"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { useParams, useRouter } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { ApiError } from "@/lib/api/client";
import {
  deletePoemForever,
  draftOf,
  exportUrl,
  getPoem,
  poemKeys,
  restorePoem,
  trashPoem,
  updatePoem,
  type ExportFormat,
  type Poem,
  type PoemDraft,
  type PoemStatus,
} from "@/lib/poems/api";
import { PoemCollections } from "@/components/collections/poem-collections";
import { Autosaver, type SaveStatus } from "@/lib/poems/autosaver";
import { displayTitle, languages, relativeTime, statusLabels } from "@/lib/poems/format";
import { countLines, countWords } from "@/lib/poems/text";
import { TagInput } from "./tag-input";
import { VersionsPanel } from "./versions-panel";

/** Reads the poem id from the URL; render inside <Suspense>. */
export function PoemEditorRoute() {
  const { id } = useParams<{ id: string }>();
  return <PoemLoader key={id} id={id} />;
}

function PoemLoader({ id }: { id: string }) {
  const queryClient = useQueryClient();
  // Bumped to remount the editor with the server's text (after a restore or a conflict).
  const [generation, setGeneration] = useState(0);
  const poem = useQuery({
    queryKey: poemKeys.detail(id),
    queryFn: () => getPoem(id),
    refetchOnWindowFocus: false,
  });

  if (poem.isPending) {
    return <p className="text-muted" role="status">Opening poem…</p>;
  }
  if (poem.isError) {
    const notFound = poem.error instanceof ApiError && poem.error.status === 404;
    return (
      <div role="alert" className="max-w-xl space-y-3">
        <p>{notFound ? "This poem doesn't exist or was deleted." : "Couldn't open this poem."}</p>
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

  function showServerCopy(latest: Poem) {
    queryClient.setQueryData(poemKeys.detail(id), latest);
    setGeneration((g) => g + 1);
  }

  async function reload() {
    const result = await poem.refetch();
    if (result.data) showServerCopy(result.data);
  }

  if (poem.data.deletedAt) {
    return <TrashedPoem poem={poem.data} onRestored={showServerCopy} />;
  }
  return <PoemEditor key={generation} initial={poem.data} onReload={reload} onReplaced={showServerCopy} />;
}

const statusText: Record<SaveStatus, string> = {
  saved: "Saved",
  pending: "Unsaved changes",
  saving: "Saving…",
  error: "Couldn't save. Retrying…",
  conflict: "Not saved",
};

function PoemEditor({
  initial,
  onReload,
  onReplaced,
}: {
  initial: Poem;
  onReload: () => Promise<void>;
  onReplaced: (poem: Poem) => void;
}) {
  const id = initial.id;
  const router = useRouter();
  const queryClient = useQueryClient();
  const [draft, setDraft] = useState<PoemDraft>(() => draftOf(initial));
  const [status, setStatus] = useState<SaveStatus>("saved");
  const [lastSavedAt, setLastSavedAt] = useState(initial.updatedAt);
  const [versionsOpen, setVersionsOpen] = useState(false);
  const revision = useRef(initial.revision);
  const saverRef = useRef<Autosaver<PoemDraft> | null>(null);

  useEffect(() => {
    const saver = new Autosaver<PoemDraft>({
      save: async (value) => {
        const saved = await updatePoem(id, value, revision.current);
        revision.current = saved.revision;
        setLastSavedAt(saved.updatedAt);
        queryClient.setQueryData(poemKeys.detail(id), saved);
        void queryClient.invalidateQueries({ queryKey: poemKeys.versions(id) });
        void queryClient.invalidateQueries({ queryKey: poemKeys.lists() });
        void queryClient.invalidateQueries({ queryKey: poemKeys.tags() });
      },
      onStatus: setStatus,
      isConflict: (error) => error instanceof ApiError && error.isConflict,
    });
    saverRef.current = saver;
    return () => {
      // Leaving the page: save what's left, then stop.
      void saver.flush().finally(() => saver.dispose());
    };
  }, [id, queryClient]);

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

  function change(patch: Partial<PoemDraft>) {
    const next = { ...draft, ...patch };
    setDraft(next);
    saverRef.current?.update(next);
  }

  /** Saves pending edits first so the file has the latest text. */
  async function download(format: ExportFormat) {
    await saverRef.current?.flush();
    const link = document.createElement("a");
    link.href = exportUrl(id, format);
    link.download = "";
    document.body.append(link);
    link.click();
    link.remove();
  }

  const trash = useMutation({
    mutationFn: async () => {
      await saverRef.current?.flush();
      await trashPoem(id);
    },
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: poemKeys.all });
      router.push("/library");
    },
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
                className="rounded-md border border-border px-2.5 py-1 hover:bg-border/40"
                aria-expanded={versionsOpen}
                onClick={() => setVersionsOpen((open) => !open)}
              >
                Versions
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
              {countWords(draft.body)} words · {countLines(draft.body)} lines
            </span>
            <span className="flex items-center gap-3">
              <span>Export</span>
              <button type="button" className="hover:text-foreground hover:underline" onClick={() => void download("txt")}>
                Text
              </button>
              <button type="button" className="hover:text-foreground hover:underline" onClick={() => void download("md")}>
                Markdown
              </button>
              <a
                href={`/print/poems/${id}`}
                target="_blank"
                rel="noopener"
                className="hover:text-foreground hover:underline"
                onClick={() => void saverRef.current?.flush()}
              >
                PDF / Print
              </a>
            </span>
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
          {trash.isError && (
            <p role="alert" className="mt-2 text-sm text-danger">
              Couldn&apos;t move this poem to the trash. Try again.
            </p>
          )}
        </div>
      </article>

      {versionsOpen && (
        <VersionsPanel
          poemId={id}
          onClose={() => setVersionsOpen(false)}
          prepare={async () => {
            await saverRef.current?.flush();
            if (saverRef.current?.currentStatus === "conflict" || saverRef.current?.currentStatus === "error") {
              throw new Error("Unsaved changes");
            }
            return revision.current;
          }}
          onRestored={onReplaced}
        />
      )}
    </div>
  );
}

function TrashedPoem({ poem, onRestored }: { poem: Poem; onRestored: (poem: Poem) => void }) {
  const router = useRouter();
  const queryClient = useQueryClient();

  const restore = useMutation({
    mutationFn: () => restorePoem(poem.id),
    onSuccess: (restored) => {
      void queryClient.invalidateQueries({ queryKey: poemKeys.lists() });
      onRestored(restored);
    },
  });
  const destroy = useMutation({
    mutationFn: () => deletePoemForever(poem.id),
    onSuccess: () => {
      queryClient.removeQueries({ queryKey: poemKeys.detail(poem.id) });
      void queryClient.invalidateQueries({ queryKey: poemKeys.lists() });
      router.push("/library?trashed=true");
    },
  });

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
            disabled={destroy.isPending}
            onClick={() => {
              if (window.confirm("Delete this poem and all its versions forever? This can't be undone.")) {
                destroy.mutate();
              }
            }}
          >
            Delete forever
          </button>
        </div>
        {(restore.isError || destroy.isError) && <p className="mt-2 text-danger">That didn&apos;t work. Try again.</p>}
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
