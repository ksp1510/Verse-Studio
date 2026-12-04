"use client";

import { useQuery } from "@tanstack/react-query";
import { useParams, useRouter } from "next/navigation";
import { Fragment, useEffect } from "react";
import { ApiError } from "@/lib/api/client";
import { collectionKeys, displayCollectionTitle, getManuscript } from "@/lib/collections/api";

/**
 * The manuscript as a book: a title page, contents, then every poem on its
 * own page when printed. "Save as PDF" in the print dialog makes the PDF.
 * Render inside <Suspense>: it reads the collection id from the URL.
 */
export function PrintManuscript() {
  const { id } = useParams<{ id: string }>();
  const router = useRouter();
  const manuscript = useQuery({
    queryKey: [...collectionKeys.detail(id), "manuscript"],
    queryFn: () => getManuscript(id),
    refetchOnWindowFocus: false,
  });
  const unauthorized = manuscript.error instanceof ApiError && manuscript.error.isUnauthorized;

  useEffect(() => {
    if (unauthorized) router.replace(`/login?next=${encodeURIComponent(window.location.pathname)}`);
  }, [unauthorized, router]);

  useEffect(() => {
    if (manuscript.data) document.title = displayCollectionTitle(manuscript.data.title);
  }, [manuscript.data]);

  if (manuscript.isPending || unauthorized) return <p className="p-8 text-muted">Opening manuscript…</p>;
  if (manuscript.isError) {
    return (
      <p role="alert" className="p-8">
        {manuscript.error instanceof ApiError && manuscript.error.status === 404
          ? "This collection doesn't exist or was deleted."
          : "Couldn't open this manuscript."}
      </p>
    );
  }

  const { title, description, sections } = manuscript.data;
  const poems = sections.flatMap((section) => section.poems);
  const showContents = poems.length > 1;

  return (
    <div className="min-h-screen bg-background print:bg-white print:text-black">
      <div className="sticky top-0 flex items-center justify-between gap-3 border-b border-border bg-background px-6 py-3 text-sm print:hidden">
        <span className="text-muted">
          Preview · {poems.length} {poems.length === 1 ? "poem" : "poems"}. Choose &ldquo;Save as PDF&rdquo; as the
          printer to get a PDF.
        </span>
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

      <div className="mx-auto max-w-xl px-8 font-serif print:max-w-none print:px-0">
        <header className="flex min-h-[60vh] flex-col justify-center py-16 text-center print:min-h-[85vh]">
          <h1 className="text-4xl leading-tight" dir="auto">
            {displayCollectionTitle(title)}
          </h1>
          {description && (
            <p className="mt-6 whitespace-pre-wrap text-lg text-muted print:text-neutral-600" dir="auto">
              {description}
            </p>
          )}
        </header>

        {poems.length === 0 && (
          <p className="pb-16 text-center font-sans text-muted print:hidden">
            This collection has no poems yet (poems in the trash are left out).
          </p>
        )}

        {showContents && (
          <nav aria-label="Contents" className="border-t border-border py-12 print:break-before-page print:border-0">
            <h2 className="mb-6 text-2xl">Contents</h2>
            <ol className="space-y-1">
              {sections.map((section) => (
                <Fragment key={section.id}>
                  {section.title && (
                    <li className="pt-4 text-sm uppercase tracking-wide text-muted print:text-neutral-600" dir="auto">
                      {section.title}
                    </li>
                  )}
                  {section.poems.map((poem) => (
                    <li key={poem.id} lang={poem.language ?? undefined} dir="auto">
                      <a href={`#poem-${poem.id}`} className="hover:underline print:no-underline">
                        {poem.title.trim() || "* * *"}
                      </a>
                    </li>
                  ))}
                </Fragment>
              ))}
            </ol>
          </nav>
        )}

        {sections.map((section) => (
          <section key={section.id} aria-label={section.title || undefined}>
            {section.title && (
              <h2
                className="border-t border-border py-24 text-center text-3xl print:flex print:min-h-[85vh] print:break-before-page print:items-center print:justify-center print:border-0 print:py-0"
                dir="auto"
              >
                {section.title}
              </h2>
            )}
            {section.poems.map((poem) => (
              <article
                key={poem.id}
                id={`poem-${poem.id}`}
                lang={poem.language ?? undefined}
                dir="auto"
                className="border-t border-border py-16 print:break-before-page print:border-0 print:py-0"
              >
                <h3 className="mb-8 text-2xl leading-tight">{poem.title.trim() || "* * *"}</h3>
                <p className="whitespace-pre-wrap text-lg leading-8 [orphans:3] [widows:3]">{poem.body}</p>
              </article>
            ))}
          </section>
        ))}
      </div>
    </div>
  );
}
