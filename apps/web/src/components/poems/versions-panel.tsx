"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type FormEvent } from "react";
import { ApiError } from "@/lib/api/client";
import { failureMessage, type Studio } from "@/lib/offline/studio";
import { getVersion, listVersions, poemKeys, saveVersion } from "@/lib/poems/api";
import { displayTitle, formatDateTime, relativeTime, versionKindLabels } from "@/lib/poems/format";

/**
 * Version history beside the editor. Versions live on the server, so this
 * panel needs a connection. `prepare` saves pending edits first, so restores
 * never discard unsaved typing.
 */
export function VersionsPanel({
  poemId,
  studio,
  onClose,
  prepare,
  onRestored,
}: {
  poemId: string;
  studio: Studio;
  onClose: () => void;
  prepare: () => Promise<void>;
  onRestored: () => void;
}) {
  const queryClient = useQueryClient();
  const [selected, setSelected] = useState<string | null>(null);
  const [label, setLabel] = useState("");

  // Sends this poem's waiting changes first, so the list includes them; fails offline.
  const versions = useQuery({
    queryKey: poemKeys.versions(poemId),
    queryFn: async () => listVersions(await studio.onServer(poemId)),
    retry: false,
  });
  const preview = useQuery({
    queryKey: poemKeys.version(poemId, selected ?? ""),
    queryFn: async () => getVersion(await studio.resolveId(poemId), selected!),
    enabled: selected !== null,
    staleTime: Infinity,
  });

  const save = useMutation({
    mutationFn: async () => {
      await prepare();
      return saveVersion(await studio.onServer(poemId), label.trim());
    },
    onSuccess: () => {
      setLabel("");
      void queryClient.invalidateQueries({ queryKey: poemKeys.versions(poemId) });
    },
  });

  const restore = useMutation({
    mutationFn: async (versionId: string) => {
      await prepare();
      return studio.restoreVersion(poemId, versionId);
    },
    onSuccess: () => {
      setSelected(null);
      void queryClient.invalidateQueries({ queryKey: poemKeys.versions(poemId) });
      onRestored();
    },
  });

  function onSave(event: FormEvent) {
    event.preventDefault();
    save.mutate();
  }

  return (
    <aside
      aria-label="Versions"
      className="fixed top-14 bottom-0 right-0 z-10 lg:bottom-auto flex w-full max-w-sm flex-col border-l border-border bg-surface shadow-lg lg:sticky lg:top-8 lg:h-[calc(100vh-4rem)] lg:rounded-lg lg:border lg:shadow-none"
    >
      <div className="flex items-center justify-between border-b border-border px-4 py-3">
        <h2 className="font-medium">Versions</h2>
        <button type="button" aria-label="Close versions" className="text-muted hover:text-foreground" onClick={onClose}>
          ×
        </button>
      </div>

      <form onSubmit={onSave} className="flex gap-2 border-b border-border px-4 py-3">
        <input
          aria-label="Version name"
          placeholder="Name this version (optional)"
          value={label}
          maxLength={80}
          onChange={(e) => setLabel(e.target.value)}
          className="min-w-0 flex-1 rounded-md border border-border bg-background px-2 py-1 text-sm"
        />
        <button
          type="submit"
          disabled={save.isPending}
          className="rounded-md bg-accent px-3 py-1 text-sm font-medium text-accent-foreground disabled:opacity-60"
        >
          Save
        </button>
      </form>
      {save.isError && <p className="px-4 pt-2 text-sm text-danger">{failureMessage(save.error)}</p>}

      {selected ? (
        <div className="flex min-h-0 flex-1 flex-col">
          <div className="flex items-center justify-between px-4 py-3 text-sm">
            <button type="button" className="text-muted hover:underline" onClick={() => setSelected(null)}>
              ← All versions
            </button>
            <button
              type="button"
              disabled={!preview.data || restore.isPending}
              className="rounded-md border border-border px-2.5 py-1 hover:bg-border/40 disabled:opacity-60"
              onClick={() => {
                if (window.confirm("Replace the current text with this version? The current text stays in Versions.")) {
                  restore.mutate(selected);
                }
              }}
            >
              {restore.isPending ? "Restoring…" : "Restore this version"}
            </button>
          </div>
          {restore.isError && (
            <p role="alert" className="px-4 pb-2 text-sm text-danger">
              {restore.error instanceof ApiError && restore.error.isConflict
                ? "The poem changed meanwhile. Close and reopen it, then try again."
                : failureMessage(restore.error)}
            </p>
          )}
          <div className="min-h-0 flex-1 overflow-y-auto px-4 pb-4">
            {preview.isPending && <p className="text-sm text-muted">Loading…</p>}
            {preview.data && (
              <>
                <p className="text-xs text-muted">
                  {versionKindLabels[preview.data.kind]} · {formatDateTime(preview.data.createdAt)}
                </p>
                <h3 className="mt-2 font-serif text-xl" dir="auto">
                  {displayTitle(preview.data.title)}
                </h3>
                <p className="mt-3 whitespace-pre-wrap font-serif leading-7" dir="auto">
                  {preview.data.body}
                </p>
              </>
            )}
          </div>
        </div>
      ) : (
        <ol className="min-h-0 flex-1 overflow-y-auto">
          {versions.isPending && <li className="px-4 py-3 text-sm text-muted">Loading…</li>}
          {versions.isError && (
            <li className="px-4 py-3 text-sm text-danger">
              {failureMessage(versions.error) === "That didn't work. Try again."
                ? "Couldn't load versions."
                : "Versions need a connection. They'll be here when you're back online."}
            </li>
          )}
          {versions.data?.items.length === 0 && (
            <li className="px-4 py-3 text-sm text-muted">
              No versions yet. Earlier text is saved here automatically as you write, or save one yourself.
            </li>
          )}
          {versions.data?.items.map((version) => (
            <li key={version.id} className="border-b border-border last:border-b-0">
              <button
                type="button"
                className="w-full px-4 py-3 text-left hover:bg-border/30"
                onClick={() => setSelected(version.id)}
              >
                <span className="flex items-baseline justify-between gap-2 text-sm">
                  <span className="truncate font-medium">{version.label ?? versionKindLabels[version.kind]}</span>
                  <time dateTime={version.createdAt} title={formatDateTime(version.createdAt)} className="shrink-0 text-xs text-muted">
                    {relativeTime(version.createdAt)}
                  </time>
                </span>
                <span className="mt-1 line-clamp-2 block whitespace-pre-line text-xs text-muted" dir="auto">
                  {version.excerpt || "Empty"}
                </span>
              </button>
            </li>
          ))}
        </ol>
      )}
    </aside>
  );
}
