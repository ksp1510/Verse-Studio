"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { useState, type ChangeEvent } from "react";
import { ApiError } from "@/lib/api/client";
import { importDiaro, type ImportItem, type ImportReport } from "@/lib/imports/api";
import { NEEDS_CONNECTION, useOfflineSync, useOnline } from "@/lib/offline/provider";
import { poemKeys } from "@/lib/poems/api";
import { displayTitle, formatDate, languages, statusLabels } from "@/lib/poems/format";

function errorMessage(error: unknown): string {
  if (error instanceof ApiError) {
    if (error.isNetworkError) return "Can't reach Verse Studio. Check your connection and try again.";
    if (error.status === 413) return "That file is too large to import.";
    return error.message;
  }
  return "Something went wrong. Try again.";
}

function languageLabel(code: string | null) {
  return languages.find((language) => language.code === code)?.label.split(" ")[0] ?? "—";
}

/** Upload a Diaro backup, review what will happen, then import. */
export function DiaroImport() {
  const sync = useOfflineSync();
  const online = useOnline();
  const queryClient = useQueryClient();
  const [file, setFile] = useState<File | null>(null);

  const preview = useMutation({ mutationFn: (f: File) => importDiaro(f, true) });
  const commit = useMutation({
    mutationFn: (f: File) => importDiaro(f, false),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: poemKeys.all });
      // Bring the new poems into this browser's copy now rather than at the next timed sync.
      sync?.scheduler.syncNow();
    },
  });

  function onFile(event: ChangeEvent<HTMLInputElement>) {
    const chosen = event.target.files?.[0] ?? null;
    setFile(chosen);
    commit.reset();
    if (chosen) preview.mutate(chosen);
    else preview.reset();
  }

  return (
    <section className="mx-auto max-w-3xl">
      <Link href="/library" className="text-sm text-muted hover:underline">
        ← Library
      </Link>
      <h1 className="mt-3 font-serif text-3xl">Import from Diaro</h1>

      {commit.data ? (
        <Done report={commit.data} />
      ) : (
        <>
          <ol className="mt-4 list-decimal space-y-1 pl-5 text-sm text-muted">
            <li>In Diaro, open Settings → Backup &amp; Restore and create a backup.</li>
            <li>Leave &ldquo;Create encrypted backup file&rdquo; off. Encrypted backups can&apos;t be read here.</li>
            <li>Choose the backup .zip below. You&apos;ll see what will be imported before anything is saved.</li>
          </ol>

          <label className="mt-6 block">
            <span className="text-sm font-medium">Diaro backup</span>
            <input
              type="file"
              disabled={!online}
              accept=".zip,.xml,application/zip,text/xml"
              onChange={onFile}
              className="mt-1 block w-full text-sm file:mr-3 file:rounded-md file:border file:border-border file:bg-surface file:px-3 file:py-1.5"
            />
          </label>

          {!online && (
            <p className="mt-3 text-sm text-muted" role="status">
              Importing needs a connection. Try again when you&apos;re online.
            </p>
          )}
          {preview.isPending && (
            <p className="mt-6 text-muted" role="status">
              Reading the backup…
            </p>
          )}
          {preview.isError && (
            <p className="mt-6 text-danger" role="alert">
              {errorMessage(preview.error)}
            </p>
          )}
          {preview.data && file && (
            <Preview
              report={preview.data}
              importing={commit.isPending}
              error={commit.isError ? errorMessage(commit.error) : null}
              online={online}
              onImport={() => commit.mutate(file)}
            />
          )}
        </>
      )}
    </section>
  );
}

function Preview({
  report,
  importing,
  error,
  online,
  onImport,
}: {
  report: ImportReport;
  importing: boolean;
  online: boolean;
  error: string | null;
  onImport: () => void;
}) {
  const toImport = report.items.filter((item) => item.action === "IMPORT");
  const skipped = report.items.filter((item) => item.action === "SKIP");
  const already = report.items.filter((item) => item.action === "ALREADY_IMPORTED");

  return (
    <div className="mt-8 space-y-8">
      <div className="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-border bg-surface p-4">
        <p role="status">
          <strong>{toImport.length}</strong> {toImport.length === 1 ? "poem" : "poems"} to import
          {already.length > 0 && <>, {already.length} already in your library</>}
          {skipped.length > 0 && <>, {skipped.length} skipped</>}.
        </p>
        <button
          type="button"
          disabled={importing || toImport.length === 0 || !online}
          title={online ? undefined : NEEDS_CONNECTION}
          onClick={onImport}
          className="rounded-md bg-accent px-4 py-2 font-medium text-accent-foreground disabled:opacity-60"
        >
          {importing ? "Importing…" : toImport.length === 0 ? "Nothing to import" : `Import ${toImport.length} poems`}
        </button>
      </div>
      {error && (
        <p role="alert" className="text-danger">
          {error}
        </p>
      )}

      {toImport.length > 0 && (
        <ItemList title="Will be imported" items={toImport} />
      )}
      {skipped.length > 0 && <ItemList title="Skipped" items={skipped} showReason />}
      {already.length > 0 && <ItemList title="Already in your library" items={already} />}
    </div>
  );
}

function ItemList({ title, items, showReason }: { title: string; items: ImportItem[]; showReason?: boolean }) {
  return (
    <div>
      <h2 className="mb-2 text-sm font-semibold uppercase tracking-wide text-muted">
        {title} ({items.length})
      </h2>
      <ul className="divide-y divide-border rounded-lg border border-border bg-surface">
        {items.map((item) => (
          <li key={item.sourceId} className="px-4 py-3">
            <div className="flex items-baseline justify-between gap-3">
              <span className="truncate font-serif" lang={item.language ?? undefined} dir="auto">
                {displayTitle(item.title)}
              </span>
              <span className="shrink-0 text-xs text-muted">{formatDate(item.writtenAt)}</span>
            </div>
            {item.excerpt && (
              <p className="mt-1 line-clamp-1 text-xs text-muted" lang={item.language ?? undefined} dir="auto">
                {item.excerpt.split("\n")[0]}
              </p>
            )}
            <p className="mt-1 text-xs text-muted">
              {showReason ? (
                item.reason
              ) : (
                <>
                  {statusLabels[item.status]} · {languageLabel(item.language)}
                  {item.tags.length > 0 && <> · {item.tags.join(", ")}</>}
                </>
              )}
            </p>
          </li>
        ))}
      </ul>
    </div>
  );
}

function Done({ report }: { report: ImportReport }) {
  return (
    <div className="mt-6 rounded-lg border border-border bg-surface p-6" role="status">
      <p className="font-serif text-xl">
        {report.imported === 1 ? "1 poem imported." : `${report.imported} poems imported.`}
      </p>
      <p className="mt-1 text-sm text-muted">
        Each keeps its Diaro date as the date written.
        {report.alreadyImported > 0 && ` ${report.alreadyImported} were already in your library and were left as they are.`}
        {report.skipped > 0 && ` ${report.skipped} entries were skipped.`}
      </p>
      <Link
        href="/library?sort=written"
        className="mt-4 inline-block rounded-md bg-accent px-4 py-2 font-medium text-accent-foreground"
      >
        Open the library
      </Link>
    </div>
  );
}
