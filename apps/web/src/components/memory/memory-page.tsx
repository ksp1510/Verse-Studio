"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type FormEvent } from "react";
import {
  addMemory,
  deleteMemory,
  forgetEverything,
  getMemoryStatus,
  KINDS,
  listMemories,
  MAX_MEMORY,
  type Memory,
  memoryExportUrl,
  memoryFailureMessage,
  memoryKeys,
  type MemoryKind,
  type MemoryStatusInfo,
  updateMemory,
  updateMemorySettings,
} from "@/lib/memory/api";
import { NEEDS_CONNECTION, useOnline } from "@/lib/offline/provider";
import { SuggestionCard } from "./suggestion-card";

const kindOrder = Object.keys(KINDS) as MemoryKind[];

/** Settings → Memory (PRD MEM-02 to MEM-10): everything the companion knows, under the writer's control. */
export function MemoryPage() {
  const online = useOnline();
  const queryClient = useQueryClient();
  const status = useQuery({ queryKey: memoryKeys.status(), queryFn: getMemoryStatus, enabled: online });
  const remembered = useQuery({ queryKey: memoryKeys.list("ACTIVE"), queryFn: () => listMemories("ACTIVE"), enabled: online });
  const suggested = useQuery({
    queryKey: memoryKeys.list("SUGGESTED"),
    queryFn: () => listMemories("SUGGESTED"),
    enabled: online,
  });
  const refresh = () => queryClient.invalidateQueries({ queryKey: memoryKeys.all });
  const toggle = useMutation({
    mutationFn: (on: boolean) => updateMemorySettings(on),
    onSuccess: (saved) => queryClient.setQueryData(memoryKeys.status(), saved),
  });
  const forget = useMutation({ mutationFn: forgetEverything, onSuccess: refresh });

  const info = status.data;
  const enabled = toggle.isPending ? Boolean(toggle.variables) : Boolean(info?.memoryEnabled);
  const memories = remembered.data ?? [];
  const failed = status.error ?? remembered.error;

  function confirmForget() {
    if (
      window.confirm(
        "Forget everything? This deletes every memory and suggestion, and what the companion stored to find your poems by meaning. It can't be undone. Your poems are not touched.",
      )
    ) {
      forget.mutate();
    }
  }

  return (
    <section className="mx-auto max-w-3xl">
      <h1 className="font-serif text-3xl">Memory</h1>
      <p className="mt-2 text-muted">
        What the companion knows about you and your work. It only remembers what you approve, and you can change or delete
        anything here.
      </p>

      {!online && <p className="mt-6 text-sm text-muted">{NEEDS_CONNECTION}: memories live on the server.</p>}
      {online && failed && (
        <p className="mt-6 text-sm text-danger" role="alert">
          {memoryFailureMessage(failed)}
        </p>
      )}

      {info && (
        <div className="mt-8 space-y-12">
          <label className="flex items-start gap-3">
            <input
              type="checkbox"
              className="mt-1"
              checked={enabled}
              disabled={!online || toggle.isPending}
              onChange={(e) => toggle.mutate(e.target.checked)}
            />
            <span>
              <span className="font-medium">Use memories</span>
              <span className="block text-sm text-muted">
                When it&apos;s off, your memories are kept but not shared with the companion, and it won&apos;t suggest new
                ones.
              </span>
            </span>
          </label>

          {(suggested.data?.length ?? 0) > 0 && (
            <section aria-labelledby="suggested-heading">
              <h2 id="suggested-heading" className="font-serif text-xl">
                Suggested by the companion
              </h2>
              <p className="mt-1 text-sm text-muted">Not remembered until you choose Remember.</p>
              <ul className="mt-3 space-y-2">
                {suggested.data!.map((memory) => (
                  <SuggestionCard key={memory.id} memory={memory} />
                ))}
              </ul>
            </section>
          )}

          <section aria-labelledby="remembered-heading">
            <div className="flex flex-wrap items-baseline justify-between gap-2">
              <h2 id="remembered-heading" className="font-serif text-xl">
                Remembered
              </h2>
              <span className="text-sm text-muted">
                {info.remembered} of {info.limit}
              </span>
            </div>
            <AddMemory full={info.remembered >= info.limit} onAdded={refresh} />
            {memories.length === 0 ? (
              <p className="mt-4 text-sm text-muted">
                Nothing yet. Add something above, or accept a suggestion when the companion offers one in a conversation.
              </p>
            ) : (
              kindOrder.map((kind) => {
                const ofKind = memories.filter((m) => m.kind === kind);
                if (ofKind.length === 0) return null;
                return (
                  <div key={kind} className="mt-6">
                    <h3 className="text-xs font-semibold uppercase tracking-wide text-muted">{KINDS[kind].label}</h3>
                    <ul className="mt-2 divide-y divide-border rounded-lg border border-border bg-surface">
                      {ofKind.map((memory) => (
                        <MemoryRow key={memory.id} memory={memory} onChanged={refresh} />
                      ))}
                    </ul>
                  </div>
                );
              })
            )}
          </section>

          <section aria-labelledby="meaning-heading">
            <h2 id="meaning-heading" className="font-serif text-xl">
              Finding poems by meaning
            </h2>
            <MeaningStatus index={info.index} />
          </section>

          <section aria-labelledby="data-heading" className="border-t border-border pt-6">
            <h2 id="data-heading" className="sr-only">
              Your memory data
            </h2>
            <div className="flex flex-wrap items-center gap-4 text-sm">
              <a href={memoryExportUrl} className="underline-offset-2 hover:underline" download>
                Download memories
              </a>
              <button
                type="button"
                disabled={!online || forget.isPending}
                onClick={confirmForget}
                className="text-danger underline-offset-2 hover:underline disabled:opacity-50"
              >
                Forget everything
              </button>
            </div>
            {forget.isSuccess && <p className="mt-2 text-sm text-muted">Everything is forgotten.</p>}
            {forget.isError && <p className="mt-2 text-sm text-danger">{memoryFailureMessage(forget.error)}</p>}
          </section>
        </div>
      )}
    </section>
  );
}

function MeaningStatus({ index }: { index: MemoryStatusInfo["index"] }) {
  if (!index) return <p className="mt-1 text-sm text-muted">Not available on this server.</p>;
  if (!index.available) {
    return (
      <p className="mt-1 text-sm text-muted">
        Off: the companion is switched off (Settings → Preferences), or the server has no OpenAI key. Searching by exact
        words still works.
      </p>
    );
  }
  const poems = (n: number) => `${n} ${n === 1 ? "poem" : "poems"}`;
  return (
    <div className="mt-1 space-y-1 text-sm text-muted">
      <p>
        The companion can find <span className="text-foreground">{poems(index.searchable)}</span> by what they&apos;re
        about, not only their words
        {index.waiting > 0 ? `; ${poems(index.waiting)} new or changed will be ready within a minute or two` : ""}.
      </p>
      <p>
        Your poems are sent to OpenAI to be understood ({index.model}); poems kept away from the companion never are. It
        costs a fraction of a cent, counted in this month&apos;s companion usage.
      </p>
    </div>
  );
}

function AddMemory({ full, onAdded }: { full: boolean; onAdded: () => void }) {
  const online = useOnline();
  const [kind, setKind] = useState<MemoryKind>("PREFERENCE");
  const [text, setText] = useState("");
  const add = useMutation({
    mutationFn: () => addMemory(kind, text.trim()),
    onSuccess: () => {
      setText("");
      onAdded();
    },
  });

  function submit(event: FormEvent) {
    event.preventDefault();
    if (text.trim()) add.mutate();
  }

  return (
    <form onSubmit={submit} className="mt-3 rounded-lg border border-border bg-surface p-3">
      <div className="flex flex-wrap gap-2">
        <select
          aria-label="Kind"
          value={kind}
          onChange={(e) => setKind(e.target.value as MemoryKind)}
          className="rounded-md border border-border bg-background px-2 py-1.5 text-sm"
        >
          {kindOrder.map((k) => (
            <option key={k} value={k}>
              {KINDS[k].label}
            </option>
          ))}
        </select>
        <input
          aria-label="New memory"
          placeholder={full ? "Delete a memory to add another" : "Something the companion should remember…"}
          value={text}
          maxLength={MAX_MEMORY}
          dir="auto"
          disabled={full}
          onChange={(e) => setText(e.target.value)}
          className="min-w-48 flex-1 rounded-md border border-border bg-background px-2 py-1.5 text-sm"
        />
        <button
          type="submit"
          disabled={!online || full || add.isPending || !text.trim()}
          className="rounded-md bg-accent px-3 py-1.5 text-sm font-medium text-accent-foreground disabled:opacity-50"
        >
          Add
        </button>
      </div>
      <p className="mt-1 text-xs text-muted">{KINDS[kind].hint}.</p>
      {add.isError && (
        <p className="mt-1 text-sm text-danger" role="alert">
          {memoryFailureMessage(add.error)}
        </p>
      )}
    </form>
  );
}

function MemoryRow({ memory, onChanged }: { memory: Memory; onChanged: () => void }) {
  const online = useOnline();
  const [editing, setEditing] = useState(false);
  const [kind, setKind] = useState(memory.kind);
  const [text, setText] = useState(memory.text);
  const save = useMutation({
    mutationFn: () => updateMemory(memory.id, { kind, text: text.trim() }),
    onSuccess: () => {
      setEditing(false);
      onChanged();
    },
  });
  const remove = useMutation({ mutationFn: () => deleteMemory(memory.id), onSuccess: onChanged });
  const error = save.error ?? remove.error;

  return (
    <li className="p-3 text-sm">
      {editing ? (
        <div className="space-y-2">
          <div className="flex flex-wrap gap-2">
            <select
              aria-label="Kind"
              value={kind}
              onChange={(e) => setKind(e.target.value as MemoryKind)}
              className="rounded-md border border-border bg-background px-2 py-1"
            >
              {kindOrder.map((k) => (
                <option key={k} value={k}>
                  {KINDS[k].label}
                </option>
              ))}
            </select>
            <input
              aria-label="Memory"
              value={text}
              maxLength={MAX_MEMORY}
              dir="auto"
              onChange={(e) => setText(e.target.value)}
              className="min-w-48 flex-1 rounded-md border border-border bg-background px-2 py-1"
            />
          </div>
          <div className="flex gap-2">
            <button
              type="button"
              disabled={!online || save.isPending || !text.trim()}
              onClick={() => save.mutate()}
              className="rounded-md bg-accent px-3 py-1 text-accent-foreground disabled:opacity-50"
            >
              Save
            </button>
            <button
              type="button"
              onClick={() => {
                setEditing(false);
                setKind(memory.kind);
                setText(memory.text);
              }}
              className="rounded-md px-3 py-1 text-muted hover:text-foreground"
            >
              Cancel
            </button>
          </div>
        </div>
      ) : (
        <div className="flex items-start gap-3">
          <p className="min-w-0 flex-1" dir="auto">
            {memory.text}
            {memory.source === "COMPANION" && <span className="ml-2 text-xs text-muted">suggested by the companion</span>}
          </p>
          <button
            type="button"
            disabled={!online}
            onClick={() => setEditing(true)}
            aria-label={`Edit “${memory.text}”`}
            className="shrink-0 text-muted underline-offset-2 hover:text-foreground hover:underline"
          >
            Edit
          </button>
          <button
            type="button"
            disabled={!online || remove.isPending}
            onClick={() => remove.mutate()}
            aria-label={`Delete “${memory.text}”`}
            className="shrink-0 text-muted underline-offset-2 hover:text-danger hover:underline"
          >
            Delete
          </button>
        </div>
      )}
      {error && (
        <p className="mt-1 text-danger" role="alert">
          {memoryFailureMessage(error)}
        </p>
      )}
    </li>
  );
}
