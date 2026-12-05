"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useCompanionStatus } from "@/lib/companion/use-companion-status";
import {
  getInspiration,
  literaryFailureMessage,
  literaryKeys,
  newInspiration,
  type PromptKind,
  type WritingPrompt,
} from "@/lib/literary/api";
import { savePromptNote } from "@/lib/literary/prompt-note";
import { NEEDS_CONNECTION, useOnline } from "@/lib/offline/provider";
import { useStudio } from "@/lib/offline/studio";
import { relativeTime } from "@/lib/poems/format";

const KIND_LABEL: Record<PromptKind, string> = {
  THEME: "Theme",
  FORM: "Form",
  REVISIT: "Revisit",
  WILDCARD: "Wildcard",
};

/** Writing prompts drawn from the writer's own work (PRD LIT-09). */
export function InspirationPage() {
  const online = useOnline();
  const companion = useCompanionStatus();
  const queryClient = useQueryClient();
  const latest = useQuery({ queryKey: literaryKeys.inspiration(), queryFn: getInspiration, enabled: online });
  const make = useMutation({
    mutationFn: newInspiration,
    onSuccess: (set) => queryClient.setQueryData(literaryKeys.inspiration(), set),
  });
  const set = latest.data;
  const error = make.error ?? latest.error;

  return (
    <section className="mx-auto max-w-3xl">
      <h1 className="font-serif text-3xl">Inspiration</h1>
      <p className="mt-2 text-muted">
        Writing prompts drawn from your own poems: the themes you return to, forms that might suit you, a draft worth
        another look. Poems kept away from the companion are never used.
      </p>

      <div className="mt-6 flex flex-wrap items-center gap-3">
        <button
          type="button"
          disabled={!online || !companion.ready || make.isPending}
          onClick={() => make.mutate()}
          className="rounded-md bg-accent px-4 py-2 font-medium text-accent-foreground disabled:opacity-50"
        >
          {make.isPending ? "Thinking…" : set ? "New prompts" : "Give me prompts"}
        </button>
        {set && <span className="text-sm text-muted">These are from {relativeTime(set.createdAt)}.</span>}
      </div>
      {!online && <p className="mt-3 text-sm text-muted">{NEEDS_CONNECTION}.</p>}
      {online && !companion.ready && companion.reason && <p className="mt-3 text-sm text-muted">{companion.reason}</p>}
      {error && (
        <p className="mt-3 text-sm text-danger" role="alert">
          {literaryFailureMessage(error)}
        </p>
      )}

      {set && set.prompts.length > 0 && (
        <ul className="mt-8 grid gap-4 sm:grid-cols-2" aria-label="Prompts">
          {set.prompts.map((prompt, i) => (
            <PromptCard key={`${set.createdAt}-${i}`} prompt={prompt} />
          ))}
        </ul>
      )}
    </section>
  );
}

function PromptCard({ prompt }: { prompt: WritingPrompt }) {
  const router = useRouter();
  const studio = useStudio();
  const start = useMutation({
    mutationFn: async () => {
      if (!studio) throw new Error("Still opening");
      return studio.createPoem();
    },
    onSuccess: (poem) => {
      savePromptNote(poem.id, { title: prompt.title, prompt: prompt.prompt });
      router.push(`/write/${poem.id}`);
    },
  });

  return (
    <li className="flex flex-col rounded-lg border border-border bg-surface p-4">
      <p className="text-xs font-semibold uppercase tracking-wide text-muted">{KIND_LABEL[prompt.kind]}</p>
      <h2 className="mt-1 font-serif text-lg" dir="auto">
        {prompt.title}
      </h2>
      <p className="mt-2 flex-1 text-sm" dir="auto">
        {prompt.prompt}
      </p>
      <div className="mt-4 flex flex-wrap items-center gap-3 text-sm">
        {prompt.kind === "REVISIT" && prompt.poemId ? (
          <Link
            href={`/write/${prompt.poemId}`}
            className="rounded-md bg-accent px-3 py-1.5 font-medium text-accent-foreground"
          >
            Open the poem
          </Link>
        ) : (
          <button
            type="button"
            disabled={start.isPending}
            onClick={() => start.mutate()}
            className="rounded-md bg-accent px-3 py-1.5 font-medium text-accent-foreground disabled:opacity-50"
          >
            {start.isPending ? "Starting…" : "Start writing"}
          </button>
        )}
      </div>
      {start.isError && <p className="mt-2 text-sm text-danger">Couldn&apos;t start a poem. Try again.</p>}
    </li>
  );
}
