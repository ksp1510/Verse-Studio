"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { useMemo } from "react";
import { diffLines } from "@/lib/literary/diff";
import {
  dismissProposal,
  listProposals,
  literaryFailureMessage,
  literaryKeys,
  type Proposal,
} from "@/lib/literary/api";
import { useOnline } from "@/lib/offline/provider";
import { useStudio } from "@/lib/offline/studio";
import { displayTitle, languages } from "@/lib/poems/format";
import { poemKeys } from "@/lib/poems/api";

export interface ProposalsProps {
  conversationId: string;
  /** Saves the editor's changes first, when the conversation is beside the poem. */
  beforeApply?: () => Promise<void>;
  /** After applying: the poem changed or created. */
  onApplied?: (proposal: Proposal, poemId: string) => void;
}

/** Under a conversation: revisions and new poems the companion proposed, for the writer to apply (LIT-04 to LIT-06). */
export function Proposals({ conversationId, beforeApply, onApplied }: ProposalsProps) {
  const online = useOnline();
  const proposals = useQuery({
    queryKey: literaryKeys.proposals(conversationId),
    queryFn: () => listProposals(conversationId),
    enabled: online,
  });
  const items = proposals.data ?? [];
  if (items.length === 0) return null;
  return (
    <section aria-label="Proposed by the companion" className="space-y-3">
      {items.map((proposal) => (
        <ProposalCard key={proposal.id} proposal={proposal} beforeApply={beforeApply} onApplied={onApplied} />
      ))}
    </section>
  );
}

function languageName(code: string | null) {
  return languages.find((l) => l.code === code)?.label ?? code ?? "";
}

export function ProposalCard({
  proposal,
  beforeApply,
  onApplied,
}: {
  proposal: Proposal;
  beforeApply?: () => Promise<void>;
  onApplied?: (proposal: Proposal, poemId: string) => void;
}) {
  const online = useOnline();
  const studio = useStudio();
  const queryClient = useQueryClient();
  const revision = proposal.kind === "REVISION";
  const refresh = () => queryClient.invalidateQueries({ queryKey: literaryKeys.proposals(proposal.conversationId) });

  const apply = useMutation({
    mutationFn: async () => {
      if (!studio) throw new Error("Still opening");
      await beforeApply?.();
      return studio.applyProposal(proposal);
    },
    onSuccess: (poemId) => {
      void refresh();
      void queryClient.invalidateQueries({ queryKey: poemKeys.all });
      onApplied?.(proposal, poemId);
    },
  });
  const dismiss = useMutation({ mutationFn: () => dismissProposal(proposal.id), onSuccess: () => void refresh() });
  const error = apply.error ?? dismiss.error;

  const before = revision ? proposal.current?.body : undefined;
  const diff = useMemo(() => (before === undefined ? null : diffLines(before, proposal.body)), [before, proposal.body]);
  const titleChanged = revision && proposal.current && proposal.current.title !== proposal.title;

  if (proposal.status === "APPLIED") {
    return (
      <div className="rounded-lg border border-border bg-surface px-3 py-2 text-sm text-muted">
        {revision ? "Applied to " : "Saved as a new poem: "}
        {proposal.resultPoemId ? (
          <Link href={`/write/${proposal.resultPoemId}`} className="text-foreground underline-offset-2 hover:underline">
            {displayTitle(proposal.title)}
          </Link>
        ) : (
          displayTitle(proposal.title)
        )}
        {revision && ". The text it replaced is in Versions."}
      </div>
    );
  }

  const gone = revision && !proposal.current;
  const heading = revision
    ? `Proposed revision of “${displayTitle(proposal.current?.title ?? proposal.title)}”`
    : `Proposed new poem${proposal.language ? ` in ${languageName(proposal.language)}` : ""}`;

  return (
    <article aria-label={heading} className="rounded-lg border border-accent/40 bg-surface p-3 text-sm">
      <h3 className="font-medium">{heading}</h3>
      {proposal.note && (
        <p className="mt-1 text-muted" dir="auto">
          {proposal.note}
        </p>
      )}

      {gone ? (
        <p className="mt-2 text-muted">This poem is no longer available to the companion (kept away or in the trash).</p>
      ) : revision && diff ? (
        <div className="mt-3 overflow-x-auto rounded-md border border-border bg-background p-2 font-serif text-[0.95rem] leading-relaxed">
          {titleChanged && (
            <p className="mb-2 font-sans text-xs text-muted">
              Title: <del className="text-danger">{proposal.current!.title}</del> →{" "}
              <ins className="text-success no-underline">{proposal.title}</ins>
            </p>
          )}
          <ol aria-label="Changes">
            {diff.map((line, i) =>
              line.type === "changed" ? (
                <li key={i} dir="auto" className="whitespace-pre-wrap">
                  <span className="sr-only">Changed: </span>
                  {line.parts.map((part, j) =>
                    part.type === "removed" ? (
                      <del key={j} className="bg-danger/10 text-danger decoration-danger/50">
                        <span className="sr-only">[removed: </span>
                        {part.text}
                        <span className="sr-only">]</span>
                      </del>
                    ) : part.type === "added" ? (
                      <ins key={j} className="bg-success/10 text-success no-underline">
                        <span className="sr-only">[added: </span>
                        {part.text}
                        <span className="sr-only">]</span>
                      </ins>
                    ) : (
                      <span key={j}>{part.text}</span>
                    ),
                  )}
                </li>
              ) : (
                <li
                  key={i}
                  dir="auto"
                  className={
                    line.type === "removed"
                      ? "whitespace-pre-wrap bg-danger/10 text-danger line-through decoration-danger/50"
                      : line.type === "added"
                        ? "whitespace-pre-wrap bg-success/10 text-success"
                        : "whitespace-pre-wrap"
                  }
                >
                  <span className="sr-only">{line.type === "removed" ? "Removed: " : line.type === "added" ? "Added: " : ""}</span>
                  {line.text || " "}
                </li>
              ),
            )}
          </ol>
        </div>
      ) : (
        <div className="mt-3 rounded-md border border-border bg-background p-2">
          {proposal.title && (
            <p className="font-serif font-medium" dir="auto">
              {proposal.title}
            </p>
          )}
          <p className="mt-1 whitespace-pre-wrap font-serif leading-relaxed" dir="auto" lang={proposal.language ?? undefined}>
            {proposal.body}
          </p>
        </div>
      )}

      {proposal.poemChanged && !gone && (
        <p className="mt-2 text-warning" role="note">
          You&apos;ve edited this poem since this was proposed. Applying replaces your newer text with the proposal; your
          text is kept in Versions.
        </p>
      )}

      <div className="mt-3 flex flex-wrap gap-2">
        {!gone && (
          <button
            type="button"
            disabled={!online || apply.isPending || dismiss.isPending}
            onClick={() => apply.mutate()}
            className="rounded-md bg-accent px-3 py-1.5 font-medium text-accent-foreground disabled:opacity-50"
          >
            {apply.isPending ? "Applying…" : revision ? "Apply" : "Save as a new poem"}
          </button>
        )}
        <button
          type="button"
          disabled={!online || apply.isPending || dismiss.isPending}
          onClick={() => dismiss.mutate()}
          className="rounded-md border border-border px-3 py-1.5 hover:bg-border/40 disabled:opacity-50"
        >
          Dismiss
        </button>
      </div>
      {error && (
        <p className="mt-2 text-danger" role="alert">
          {literaryFailureMessage(error)}
        </p>
      )}
    </article>
  );
}
