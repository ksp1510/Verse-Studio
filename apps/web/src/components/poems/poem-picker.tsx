"use client";

import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { useStudio } from "@/lib/offline/studio";
import { poemKeys } from "@/lib/poems/api";
import { displayTitle } from "@/lib/poems/format";

/** Find a poem in this browser's library and choose it. */
export function PoemPicker({
  heading = "Choose a poem",
  disabled,
  onChoose,
  onCancel,
  error,
}: {
  heading?: string;
  disabled?: boolean;
  onChoose: (poemId: string) => void;
  onCancel: () => void;
  error?: string | null;
}) {
  const studio = useStudio();
  const [q, setQ] = useState("");
  const params = { q, sort: "updated", size: 8 } as const;
  const poems = useQuery({
    queryKey: poemKeys.list(params),
    queryFn: () => studio!.listPoems(params),
    enabled: Boolean(studio),
  });
  return (
    <div className="mt-6 max-w-xl rounded-lg border border-border bg-surface p-4">
      <div className="flex items-center justify-between">
        <h2 className="font-medium">{heading}</h2>
        <button type="button" onClick={onCancel} className="text-sm text-muted hover:underline">
          Cancel
        </button>
      </div>
      <input
        aria-label="Find a poem"
        placeholder="Find a poem…"
        value={q}
        autoFocus
        onChange={(e) => setQ(e.target.value)}
        className="mt-3 w-full rounded-md border border-border bg-background px-2 py-1.5 text-sm"
      />
      <ul className="mt-3 divide-y divide-border" aria-label="Poems">
        {poems.data?.items.map((p) => (
          <li key={p.id}>
            <button
              type="button"
              disabled={disabled || !studio}
              onClick={() => onChoose(p.id)}
              className="w-full py-2 text-left text-sm hover:underline disabled:opacity-50"
            >
              <span className="font-serif" dir="auto">
                {displayTitle(p.title)}
              </span>
              <span className="ml-2 text-xs text-muted" dir="auto">
                {p.excerpt.split("\n")[0]}
              </span>
            </button>
          </li>
        ))}
      </ul>
      {poems.data?.items.length === 0 && <p className="mt-2 text-sm text-muted">No poems match.</p>}
      {error && <p className="mt-2 text-sm text-danger">{error}</p>}
    </div>
  );
}
