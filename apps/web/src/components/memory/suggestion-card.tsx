"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import {
  deleteMemory,
  KINDS,
  MAX_MEMORY,
  type Memory,
  memoryFailureMessage,
  memoryKeys,
  updateMemory,
} from "@/lib/memory/api";
import { useOnline } from "@/lib/offline/provider";

/**
 * A memory the companion suggested: Remember (optionally after editing the words) or
 * Dismiss (it won't be suggested again). Nothing is remembered until the writer chooses.
 */
export function SuggestionCard({ memory }: { memory: Memory }) {
  const online = useOnline();
  const queryClient = useQueryClient();
  const [editing, setEditing] = useState(false);
  const [text, setText] = useState(memory.text);
  const done = () => queryClient.invalidateQueries({ queryKey: memoryKeys.all });
  const accept = useMutation({
    mutationFn: () => updateMemory(memory.id, { accept: true, ...(text.trim() !== memory.text ? { text: text.trim() } : {}) }),
    onSuccess: done,
  });
  const dismiss = useMutation({ mutationFn: () => deleteMemory(memory.id), onSuccess: done });
  const busy = !online || accept.isPending || dismiss.isPending;
  const error = accept.error ?? dismiss.error;

  return (
    <li className="rounded-lg border border-border bg-surface p-3 text-sm">
      <p className="text-xs font-medium uppercase tracking-wide text-muted">{KINDS[memory.kind].label}</p>
      {editing ? (
        <textarea
          aria-label="Memory"
          value={text}
          maxLength={MAX_MEMORY}
          rows={2}
          dir="auto"
          onChange={(e) => setText(e.target.value)}
          className="mt-1 block w-full resize-y rounded border border-border bg-background px-2 py-1"
        />
      ) : (
        <p className="mt-1" dir="auto">
          {memory.text}
        </p>
      )}
      <div className="mt-2 flex flex-wrap items-center gap-2">
        <button
          type="button"
          disabled={busy || !text.trim()}
          onClick={() => accept.mutate()}
          className="rounded-md bg-accent px-3 py-1 text-accent-foreground disabled:opacity-50"
        >
          Remember
        </button>
        {!editing && (
          <button type="button" disabled={busy} onClick={() => setEditing(true)} className="rounded-md border border-border px-3 py-1">
            Edit
          </button>
        )}
        <button
          type="button"
          disabled={busy}
          onClick={() => dismiss.mutate()}
          className="rounded-md px-3 py-1 text-muted hover:text-foreground"
        >
          Dismiss
        </button>
      </div>
      {error && (
        <p className="mt-2 text-danger" role="alert">
          {memoryFailureMessage(error)}
        </p>
      )}
    </li>
  );
}
