"use client";

import { useMutation } from "@tanstack/react-query";
import { useCompanionStatus } from "@/lib/companion/use-companion-status";
import { designFailureMessage, type DesignSuggestion, suggestDesign } from "@/lib/design/api";

/** Suggest a design (PRD DES-09): the companion picks lines, a template and colours; the writer can change anything. */
export function SuggestDesign({
  poemId,
  aiExcluded,
  onSuggestion,
}: {
  poemId: string;
  aiExcluded: boolean;
  onSuggestion: (suggestion: DesignSuggestion) => void;
}) {
  const companion = useCompanionStatus();
  const suggest = useMutation({ mutationFn: () => suggestDesign(poemId), onSuccess: onSuggestion });
  const reason = aiExcluded ? "This poem is kept away from the companion" : companion.ready ? undefined : companion.reason;
  return (
    <div className="flex flex-col gap-1">
      <button
        type="button"
        disabled={Boolean(reason) || suggest.isPending}
        title={reason}
        onClick={() => suggest.mutate()}
        className="rounded-md border border-border px-4 py-2 hover:bg-border/40 disabled:opacity-50"
      >
        {suggest.isPending ? "Thinking…" : "Suggest a design"}
      </button>
      {suggest.isSuccess && (
        <p role="status" className="max-w-xs text-sm text-muted" dir="auto">
          {suggest.data.reason}
        </p>
      )}
      {suggest.isError && (
        <p role="alert" className="max-w-xs text-sm text-danger">
          {designFailureMessage(suggest.error)}
        </p>
      )}
    </div>
  );
}
