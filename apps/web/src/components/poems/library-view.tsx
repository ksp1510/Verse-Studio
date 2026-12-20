"use client";

import { keepPreviousData, useMutation, useQuery } from "@tanstack/react-query";
import Link from "next/link";
import { usePathname, useRouter, useSearchParams } from "next/navigation";
import { useEffect, useState } from "react";
import {
  KIND_IDS,
  libraryExportUrl,
  POEM_KINDS,
  poemKeys,
  type PoemKind,
  type PoemListParams,
  type PoemSort,
  type PoemStatus,
} from "@/lib/poems/api";
import { isLocalId } from "@/lib/offline/db";
import { NEEDS_CONNECTION, useOnline } from "@/lib/offline/provider";
import { failureMessage, useStudio } from "@/lib/offline/studio";
import { statusLabels } from "@/lib/poems/format";
import { PoemCard } from "./poem-card";
import { useNewPoem } from "./use-new-poem";

const PAGE_SIZE = 20;
const SORTS: Record<PoemSort, string> = { updated: "Recently edited", written: "Date written", title: "Title" };

/** Reads filters from the URL so they survive reloads and the back button. */
export function parseLibraryParams(search: URLSearchParams): PoemListParams {
  const status = search.get("status");
  const kind = search.get("kind");
  const sort = search.get("sort");
  const page = Number(search.get("page") ?? "0");
  return {
    q: search.get("q") ?? undefined,
    status: status && status in statusLabels ? (status as PoemStatus) : undefined,
    kind: kind && kind in POEM_KINDS ? (kind as PoemKind) : undefined,
    tag: search.get("tag") ?? undefined,
    sort: sort && sort in SORTS ? (sort as PoemSort) : undefined,
    trashed: search.get("trashed") === "true",
    page: Number.isInteger(page) && page > 0 ? page : undefined,
  };
}

/** Render inside <Suspense>: it reads search params. */
export function LibraryView() {
  const router = useRouter();
  const pathname = usePathname();
  const searchParams = useSearchParams();
  const params = parseLibraryParams(searchParams);
  const [text, setText] = useState(params.q ?? "");
  const newPoem = useNewPoem();

  function setParams(patch: Partial<PoemListParams>) {
    // The address as it is now, not as it was when this render happened: the search box
    // calls this 300 ms after typing, and a filter chosen meanwhile must survive.
    const next = new URLSearchParams(typeof window === "undefined" ? searchParams : window.location.search);
    for (const [key, value] of Object.entries({ page: undefined, ...patch })) {
      if (value === undefined || value === "" || value === false) next.delete(key);
      else next.set(key, String(value));
    }
    const query = next.toString();
    router.replace(query ? `${pathname}?${query}` : pathname, { scroll: false });
  }

  // Debounce typing into the URL.
  useEffect(() => {
    if (text === (params.q ?? "")) return;
    const timer = setTimeout(() => setParams({ q: text.trim() || undefined }), 300);
    return () => clearTimeout(timer);
    // eslint-disable-next-line react-hooks/exhaustive-deps -- only react to typing
  }, [text]);

  const studio = useStudio();
  const query = { ...params, size: PAGE_SIZE };
  const poems = useQuery({
    queryKey: poemKeys.list(query),
    queryFn: () => studio!.listPoems(query),
    enabled: Boolean(studio),
    placeholderData: keepPreviousData,
  });
  const tags = useQuery({ queryKey: poemKeys.tags(), queryFn: () => studio!.listTags(), enabled: Boolean(studio) });

  const online = useOnline();
  // Built on click, not while rendering: the time zone must be the browser's, never the server's.
  const exportAll = useMutation({
    mutationFn: async () => {
      await studio!.allOnServer();
      const link = document.createElement("a");
      link.href = libraryExportUrl("md");
      link.download = "";
      document.body.append(link);
      link.click();
      link.remove();
    },
  });

  const filtered = Boolean(params.q || params.status || params.kind || params.tag);
  const trashed = params.trashed ?? false;

  return (
    <section className="mx-auto max-w-3xl">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="font-serif text-3xl">{trashed ? "Trash" : "Poetry Library"}</h1>
        <div className="flex items-center gap-3 text-sm">
          {!trashed && (
            <>
              <Link href="/library/import" className="text-muted underline-offset-2 hover:underline">
                Import
              </Link>
              <button
                type="button"
                disabled={exportAll.isPending || !online}
                title={online ? "Every poem outside the trash, as Markdown files in a zip" : NEEDS_CONNECTION}
                className="text-muted underline-offset-2 enabled:hover:underline disabled:opacity-50"
                onClick={() => exportAll.mutate()}
              >
                {exportAll.isPending ? "Preparing…" : "Export all"}
              </button>
            </>
          )}
          <Link
            href={trashed ? "/library" : "/library?trashed=true"}
            className="text-muted underline-offset-2 hover:underline"
          >
            {trashed ? "← Back to library" : "Trash"}
          </Link>
          {!trashed && (
            <button
              type="button"
              disabled={newPoem.isPending}
              onClick={() => newPoem.mutate()}
              className="rounded-md bg-accent px-3 py-1.5 font-medium text-accent-foreground disabled:opacity-60"
            >
              New poem
            </button>
          )}
        </div>
      </div>
      {exportAll.isError && <p className="mt-2 text-sm text-danger">{failureMessage(exportAll.error)}</p>}
      {newPoem.isError && <p className="mt-2 text-sm text-danger">Couldn&apos;t create a poem. Try again.</p>}

      <div className="mt-6 flex flex-wrap gap-2">
        <input
          type="search"
          aria-label="Search poems"
          placeholder="Search titles and lines…"
          value={text}
          onChange={(e) => setText(e.target.value)}
          className="min-w-56 flex-1 rounded-md border border-border bg-surface px-3 py-2"
        />
        <select
          aria-label="Kind"
          value={params.kind ?? ""}
          onChange={(e) => setParams({ kind: (e.target.value || undefined) as PoemKind | undefined })}
          className="rounded-md border border-border bg-surface px-2 py-2 text-sm"
        >
          <option value="">All kinds</option>
          {KIND_IDS.map((value) => (
            <option key={value} value={value}>
              {POEM_KINDS[value].plural}
            </option>
          ))}
        </select>
        <select
          aria-label="Status"
          value={params.status ?? ""}
          onChange={(e) => setParams({ status: (e.target.value || undefined) as PoemStatus | undefined })}
          className="rounded-md border border-border bg-surface px-2 py-2 text-sm"
        >
          <option value="">Any status</option>
          {Object.entries(statusLabels).map(([value, label]) => (
            <option key={value} value={value}>
              {label}
            </option>
          ))}
        </select>
        <select
          aria-label="Tag"
          value={params.tag ?? ""}
          onChange={(e) => setParams({ tag: e.target.value || undefined })}
          className="max-w-44 rounded-md border border-border bg-surface px-2 py-2 text-sm"
        >
          <option value="">Any tag</option>
          {params.tag && !tags.data?.includes(params.tag) && <option value={params.tag}>{params.tag}</option>}
          {tags.data?.map((tag) => (
            <option key={tag} value={tag}>
              {tag}
            </option>
          ))}
        </select>
        <select
          aria-label="Sort"
          value={params.sort ?? "updated"}
          onChange={(e) => setParams({ sort: e.target.value === "updated" ? undefined : (e.target.value as PoemSort) })}
          className="rounded-md border border-border bg-surface px-2 py-2 text-sm"
        >
          {Object.entries(SORTS).map(([value, label]) => (
            <option key={value} value={value}>
              {label}
            </option>
          ))}
        </select>
      </div>

      <div className="mt-6" aria-busy={poems.isFetching}>
        {poems.isPending && <p className="text-muted" role="status">Loading poems…</p>}
        {poems.isError && (
          <div role="alert" className="space-y-2">
            <p>Couldn&apos;t load your poems.</p>
            <button className="rounded-md border border-border px-3 py-1.5 text-sm" onClick={() => poems.refetch()}>
              Try again
            </button>
          </div>
        )}
        {poems.data && (
          <>
            <p className="mb-3 text-sm text-muted" role="status">
              {poems.data.totalItems === 1 ? "1 poem" : `${poems.data.totalItems} poems`}
            </p>
            {poems.data.items.length === 0 ? (
              <EmptyState trashed={trashed} filtered={filtered} onNew={() => newPoem.mutate()} />
            ) : (
              <ul className="space-y-3">
                {poems.data.items.map((poem) =>
                  trashed ? <TrashedRow key={poem.id} poem={poem} /> : <PoemCard key={poem.id} poem={poem} />,
                )}
              </ul>
            )}
            {poems.data.totalPages > 1 && (
              <nav aria-label="Pages" className="mt-6 flex items-center justify-between text-sm">
                <button
                  type="button"
                  disabled={poems.data.page === 0}
                  onClick={() => setParams({ page: poems.data.page - 1 || undefined })}
                  className="rounded-md border border-border px-3 py-1.5 disabled:opacity-40"
                >
                  Previous
                </button>
                <span className="text-muted">
                  Page {poems.data.page + 1} of {poems.data.totalPages}
                </span>
                <button
                  type="button"
                  disabled={poems.data.page + 1 >= poems.data.totalPages}
                  onClick={() => setParams({ page: poems.data.page + 1 })}
                  className="rounded-md border border-border px-3 py-1.5 disabled:opacity-40"
                >
                  Next
                </button>
              </nav>
            )}
          </>
        )}
      </div>
    </section>
  );
}

function EmptyState({ trashed, filtered, onNew }: { trashed: boolean; filtered: boolean; onNew: () => void }) {
  if (trashed) return <p className="text-muted">The trash is empty.</p>;
  if (filtered) return <p className="text-muted">No poems match. Try other words or clear a filter.</p>;
  return (
    <div className="rounded-lg border border-dashed border-border p-8 text-center">
      <p className="font-serif text-xl">Your library is empty.</p>
      <p className="mt-1 text-sm text-muted">Every poem you write appears here.</p>
      <button
        type="button"
        onClick={onNew}
        className="mt-4 rounded-md bg-accent px-3 py-1.5 text-sm font-medium text-accent-foreground"
      >
        Write your first poem
      </button>
    </div>
  );
}

function TrashedRow({ poem }: { poem: Parameters<typeof PoemCard>[0]["poem"] }) {
  const studio = useStudio();
  const restore = useMutation({ mutationFn: () => studio!.restorePoem(poem.id) });
  const destroy = useMutation({ mutationFn: () => studio!.deletePoemForever(poem.id) });
  const failure = restore.error ?? destroy.error;
  const busy = restore.isPending || destroy.isPending;
  const online = useOnline() || isLocalId(poem.id);

  return (
    <PoemCard
      poem={poem}
      actions={
        <>
          <button type="button" disabled={busy} onClick={() => restore.mutate()} className="hover:underline disabled:opacity-60">
            Restore
          </button>
          <button
            type="button"
            disabled={busy || !online}
            title={online ? undefined : NEEDS_CONNECTION}
            className="text-danger enabled:hover:underline disabled:opacity-50"
            onClick={() => {
              if (window.confirm("Delete this poem and all its versions forever? This can't be undone.")) {
                destroy.mutate();
              }
            }}
          >
            Delete forever
          </button>
          {failure && <span className="text-danger">{failureMessage(failure)}</span>}
        </>
      }
    />
  );
}
