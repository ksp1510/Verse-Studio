import Link from "next/link";
import type { ReactNode } from "react";
import { kindOf, POEM_KINDS, type PoemSummary } from "@/lib/poems/api";
import { displayTitle, formatDate, formatDateTime, relativeTime, statusLabels } from "@/lib/poems/format";

/** One library row. `actions` replaces the link behaviour for the trash view. */
export function PoemCard({ poem, actions }: { poem: PoemSummary; actions?: ReactNode }) {
  const content = (
    <>
      <div className="flex items-baseline justify-between gap-3">
        <h2 className="truncate font-serif text-xl" lang={poem.language ?? undefined} dir="auto">
          {displayTitle(poem.title)}
        </h2>
        <time
          dateTime={poem.updatedAt}
          title={formatDateTime(poem.updatedAt)}
          className="shrink-0 text-xs text-muted"
        >
          {relativeTime(poem.deletedAt ?? poem.updatedAt)}
        </time>
      </div>
      {poem.excerpt && (
        <p
          className="mt-2 line-clamp-3 whitespace-pre-line font-serif text-sm leading-6 text-muted"
          lang={poem.language ?? undefined}
          dir="auto"
        >
          {poem.excerpt}
        </p>
      )}
      <div className="mt-3 flex flex-wrap items-center gap-1.5 text-xs">
        {kindOf(poem) !== "POEM" && (
          <span className="rounded-full bg-accent/10 px-2 py-0.5 text-accent">{POEM_KINDS[kindOf(poem)].label}</span>
        )}
        <span className="rounded-full border border-border px-2 py-0.5">{statusLabels[poem.status]}</span>
        {poem.aiExcluded && (
          <span className="rounded-full border border-dashed border-border px-2 py-0.5" title="Kept away from the companion">
            Private
          </span>
        )}
        {poem.tags.map((tag) => (
          <span key={tag} className="rounded-full bg-border/60 px-2 py-0.5">
            {tag}
          </span>
        ))}
        <span className="ml-auto text-muted">
          Written {formatDate(poem.writtenAt)} · {poem.wordCount} words
        </span>
      </div>
    </>
  );

  if (actions) {
    return (
      <li className="rounded-lg border border-border bg-surface p-4">
        {content}
        <div className="mt-3 flex gap-3 border-t border-border pt-3 text-sm">{actions}</div>
      </li>
    );
  }
  return (
    <li>
      <Link
        href={`/write/${poem.id}`}
        className="block rounded-lg border border-border bg-surface p-4 transition-colors hover:border-accent/50"
      >
        {content}
      </Link>
    </li>
  );
}
