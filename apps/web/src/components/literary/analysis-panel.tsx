"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { ReactNode } from "react";
import { useCompanionStatus } from "@/lib/companion/use-companion-status";
import { analysePoem, type Analysis, getAnalysis, literaryFailureMessage, literaryKeys } from "@/lib/literary/api";
import { useOnline } from "@/lib/offline/provider";
import { relativeTime } from "@/lib/poems/format";

/**
 * Analysis beside the poem editor (PRD LIT-01 to LIT-03): a structured reading made on
 * request, kept until the poem's text changes. `prepare` saves and syncs the editor and
 * gives the server id, so the analysis is of the text as it is now.
 */
export function AnalysisPanel({
  poemId,
  prepare,
  onUseTitle,
  onClose,
}: {
  poemId: string;
  prepare: () => Promise<string>;
  /** Puts one of the suggested titles into the editor. */
  onUseTitle?: (title: string) => void;
  onClose: () => void;
}) {
  const online = useOnline();
  const companion = useCompanionStatus();
  const queryClient = useQueryClient();
  const kept = useQuery({
    queryKey: literaryKeys.analysis(poemId),
    queryFn: async () => getAnalysis(await prepare()),
    enabled: online,
    staleTime: 0,
  });
  const analyse = useMutation({
    mutationFn: async () => analysePoem(await prepare()),
    onSuccess: (result) => queryClient.setQueryData(literaryKeys.analysis(poemId), result),
  });
  const data = kept.data;
  const canAnalyse = online && companion.ready && !analyse.isPending;
  const error = analyse.error ?? kept.error;

  return (
    <aside
      aria-label="Analysis"
      className="fixed top-14 bottom-0 right-0 z-10 lg:bottom-auto flex w-full max-w-md flex-col border-l border-border bg-surface shadow-lg lg:sticky lg:top-8 lg:h-[calc(100vh-4rem)] lg:rounded-lg lg:border lg:shadow-none"
    >
      <div className="flex items-center justify-between border-b border-border px-4 py-3">
        <h2 className="font-medium">Analysis</h2>
        <button type="button" aria-label="Close analysis" className="text-muted hover:text-foreground" onClick={onClose}>
          ×
        </button>
      </div>

      <div className="min-h-0 flex-1 space-y-5 overflow-y-auto p-4 text-sm">
        {!online && <p className="text-muted">Analysis needs a connection.</p>}
        {online && kept.isPending && (
          <p className="text-muted" role="status">
            Opening…
          </p>
        )}
        {analyse.isPending && (
          <p className="text-muted" role="status">
            Reading your poem closely… this takes up to half a minute.
          </p>
        )}
        {error && (
          <p className="text-danger" role="alert">
            {literaryFailureMessage(error)}
          </p>
        )}

        {online && kept.isSuccess && !data && !analyse.isPending && (
          <div className="space-y-3">
            <p className="text-muted">
              A close reading of this poem: what it does, how original it is, its imagery, sound and form, its strongest
              line, a few light-touch things to work on, and title ideas. Every quote is checked against your poem.
            </p>
            <p className="text-muted">
              It uses the companion&apos;s deeper model (about one US cent, more for a long poem) and is kept until you change the poem.
            </p>
            {!companion.ready && companion.reason && <p className="text-muted">{companion.reason}</p>}
            <button
              type="button"
              disabled={!canAnalyse}
              onClick={() => analyse.mutate()}
              className="rounded-md bg-accent px-3 py-1.5 font-medium text-accent-foreground disabled:opacity-50"
            >
              Analyse this poem
            </button>
          </div>
        )}

        {data && !analyse.isPending && (
          <>
            {!data.current && (
              <div role="note" className="rounded-md border border-warning/40 bg-warning/5 p-3">
                <p>You&apos;ve changed the poem since this analysis.</p>
                <button
                  type="button"
                  disabled={!canAnalyse}
                  onClick={() => analyse.mutate()}
                  className="mt-2 rounded-md bg-accent px-3 py-1 font-medium text-accent-foreground disabled:opacity-50"
                >
                  Analyse again
                </button>
              </div>
            )}
            <AnalysisView analysis={data.analysis} onUseTitle={onUseTitle} />
            <p className="text-xs text-muted">
              Analysed {relativeTime(data.createdAt)}. A reading, not a verdict: trust your own ear.
              {data.current && (
                <>
                  {" "}
                  <button
                    type="button"
                    disabled={!canAnalyse}
                    onClick={() => analyse.mutate()}
                    className="underline-offset-2 hover:underline disabled:opacity-50"
                  >
                    Analyse again
                  </button>
                </>
              )}
            </p>
          </>
        )}
      </div>
    </aside>
  );
}

function Section({ title, children }: { title: string; children: ReactNode }) {
  return (
    <section>
      <h3 className="text-xs font-semibold uppercase tracking-wide text-muted">{title}</h3>
      <div className="mt-1.5">{children}</div>
    </section>
  );
}

function Quote({ text }: { text: string }) {
  return (
    <q className="font-serif italic" dir="auto">
      {text}
    </q>
  );
}

export function AnalysisView({ analysis, onUseTitle }: { analysis: Analysis; onUseTitle?: (title: string) => void }) {
  const { originality } = analysis;
  return (
    <div className="space-y-5">
      <p dir="auto">{analysis.summary}</p>

      <Section title="Originality">
        <p>
          <span className="font-serif text-2xl" aria-label={`${originality.score} out of 10`}>
            {originality.score}
          </span>
          <span className="text-muted"> / 10</span>
        </p>
        <p className="mt-1" dir="auto">
          {originality.reason}
        </p>
      </Section>

      {analysis.strongest && (
        <Section title="Strongest line">
          <p>
            <Quote text={analysis.strongest.quote} />
          </p>
          <p className="mt-1" dir="auto">
            {analysis.strongest.why}
          </p>
        </Section>
      )}

      {analysis.imagery.length > 0 && (
        <Section title="Imagery">
          <Points points={analysis.imagery} />
        </Section>
      )}
      {analysis.sound.length > 0 && (
        <Section title="Sound">
          <Points points={analysis.sound} />
        </Section>
      )}
      {analysis.form && (
        <Section title="Form">
          <p dir="auto">{analysis.form}</p>
        </Section>
      )}
      {analysis.tone && (
        <Section title="Tone">
          <p dir="auto">{analysis.tone}</p>
        </Section>
      )}

      {analysis.toWorkOn.length > 0 && (
        <Section title="To work on">
          <ul className="space-y-2">
            {analysis.toWorkOn.map((w, i) => (
              <li key={i}>
                <Quote text={w.quote} />
                <p className="mt-0.5" dir="auto">
                  {w.suggestion}
                </p>
              </li>
            ))}
          </ul>
        </Section>
      )}

      {analysis.titles.length > 0 && (
        <Section title="Title ideas">
          <ul className="space-y-1">
            {analysis.titles.map((title) => (
              <li key={title} className="flex items-baseline justify-between gap-3">
                <span className="font-serif" dir="auto">
                  {title}
                </span>
                {onUseTitle && (
                  <button
                    type="button"
                    onClick={() => onUseTitle(title)}
                    aria-label={`Use “${title}” as the title`}
                    className="shrink-0 text-xs text-muted underline-offset-2 hover:text-foreground hover:underline"
                  >
                    Use
                  </button>
                )}
              </li>
            ))}
          </ul>
        </Section>
      )}
    </div>
  );
}

function Points({ points }: { points: { quote: string; note: string }[] }) {
  return (
    <ul className="space-y-2">
      {points.map((p, i) => (
        <li key={i}>
          <Quote text={p.quote} />
          <p className="mt-0.5" dir="auto">
            {p.note}
          </p>
        </li>
      ))}
    </ul>
  );
}
