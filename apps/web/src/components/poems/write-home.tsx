"use client";

import { useQuery } from "@tanstack/react-query";
import Link from "next/link";
import { useStudio } from "@/lib/offline/studio";
import { POEM_KINDS, poemKeys, type PoemKind } from "@/lib/poems/api";
import { PoemCard } from "./poem-card";
import { useNewPoem } from "./use-new-poem";

const RECENT = { sort: "updated", size: 5 } as const;
const PROSE: PoemKind[] = ["STORY", "LETTER", "ESSAY"];

/** Writing Studio landing: start a poem or continue a recent one. */
export function WriteHome() {
  const newPoem = useNewPoem();
  const studio = useStudio();
  const recent = useQuery({
    queryKey: poemKeys.list(RECENT),
    queryFn: () => studio!.listPoems(RECENT),
    enabled: Boolean(studio),
  });

  return (
    <section className="mx-auto max-w-2xl">
      <h1 className="font-serif text-3xl">Writing Studio</h1>
      <p className="mt-1 text-muted">Everything saves as you write. Earlier text stays in each poem&apos;s versions.</p>
      <button
        type="button"
        disabled={newPoem.isPending}
        onClick={() => newPoem.mutate()}
        className="mt-6 rounded-md bg-accent px-4 py-2 font-medium text-accent-foreground disabled:opacity-60"
      >
        {newPoem.isPending ? "Starting…" : "Start a new poem"}
      </button>
      <p className="mt-3 text-sm text-muted">
        Or start a{" "}
        {PROSE.map((kind, i) => (
          <span key={kind}>
            {i > 0 && (i === PROSE.length - 1 ? " or " : ", ")}
            <button
              type="button"
              disabled={newPoem.isPending}
              onClick={() => newPoem.mutate(kind)}
              className="text-foreground underline-offset-2 hover:underline disabled:opacity-60"
            >
              {POEM_KINDS[kind].noun}
            </button>
          </span>
        ))}
        . You can change the kind in the editor.
      </p>
      {newPoem.isError && <p className="mt-2 text-sm text-danger">Couldn&apos;t create a poem. Try again.</p>}

      {recent.data && recent.data.items.length > 0 && (
        <div className="mt-10">
          <div className="mb-3 flex items-baseline justify-between">
            <h2 className="text-sm font-semibold uppercase tracking-wide text-muted">Continue writing</h2>
            <Link href="/library" className="text-sm text-muted hover:underline">
              All poems →
            </Link>
          </div>
          <ul className="space-y-3">
            {recent.data.items.map((poem) => (
              <PoemCard key={poem.id} poem={poem} />
            ))}
          </ul>
        </div>
      )}
      {recent.isError && <p className="mt-6 text-sm text-muted">Couldn&apos;t load recent poems.</p>}
    </section>
  );
}
