"use client";

import { useQuery } from "@tanstack/react-query";
import { useParams, useRouter } from "next/navigation";
import { useEffect } from "react";
import { ApiError } from "@/lib/api/client";
import { getPoem, poemKeys } from "@/lib/poems/api";
import { formatDate } from "@/lib/poems/format";

/**
 * A poem laid out for paper. "Save as PDF" uses the browser's print dialog,
 * which shapes Gujarati and Devanagari correctly with the system's fonts.
 * Render inside <Suspense>: it reads the poem id from the URL.
 */
export function PrintPoem() {
  const { id } = useParams<{ id: string }>();
  const router = useRouter();
  const poem = useQuery({ queryKey: poemKeys.detail(id), queryFn: () => getPoem(id), refetchOnWindowFocus: false });
  const unauthorized = poem.error instanceof ApiError && poem.error.isUnauthorized;

  useEffect(() => {
    if (unauthorized) router.replace(`/login?next=${encodeURIComponent(window.location.pathname)}`);
  }, [unauthorized, router]);

  useEffect(() => {
    if (poem.data) document.title = poem.data.title.trim() || "Untitled";
  }, [poem.data]);

  if (poem.isPending || unauthorized) return <p className="p-8 text-muted">Opening poem…</p>;
  if (poem.isError) {
    return (
      <p role="alert" className="p-8">
        {poem.error instanceof ApiError && poem.error.status === 404
          ? "This poem doesn't exist or was deleted."
          : "Couldn't open this poem."}
      </p>
    );
  }

  const { title, body, language, writtenAt } = poem.data;
  return (
    <div className="min-h-screen bg-background print:bg-white print:text-black">
      <div className="flex items-center justify-between gap-3 border-b border-border px-6 py-3 text-sm print:hidden">
        <span className="text-muted">Choose &ldquo;Save as PDF&rdquo; as the printer to get a PDF.</span>
        <div className="flex gap-2">
          <button type="button" className="rounded-md border border-border px-3 py-1.5" onClick={() => window.close()}>
            Close
          </button>
          <button
            type="button"
            className="rounded-md bg-accent px-3 py-1.5 font-medium text-accent-foreground"
            onClick={() => window.print()}
          >
            Print or save as PDF
          </button>
        </div>
      </div>
      <article
        lang={language ?? undefined}
        dir="auto"
        className="mx-auto max-w-xl px-8 py-16 font-serif print:max-w-none print:px-0 print:py-0"
      >
        {title.trim() && <h1 className="mb-10 text-3xl leading-tight">{title}</h1>}
        <p className="whitespace-pre-wrap text-lg leading-8 [orphans:3] [widows:3]">{body}</p>
        <p className="mt-12 text-sm text-muted print:text-neutral-500">{formatDate(writtenAt)}</p>
      </article>
    </div>
  );
}
