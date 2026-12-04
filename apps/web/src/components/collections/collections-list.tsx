"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { useRouter } from "next/navigation";
import {
  collectionKeys,
  createCollection,
  displayCollectionTitle,
  listCollections,
} from "@/lib/collections/api";
import { formatDateTime, relativeTime } from "@/lib/poems/format";

const plural = (n: number, word: string) => `${n} ${word}${n === 1 ? "" : "s"}`;

export function CollectionsList() {
  const router = useRouter();
  const queryClient = useQueryClient();
  const collections = useQuery({ queryKey: collectionKeys.list(), queryFn: listCollections });
  const create = useMutation({
    mutationFn: () => createCollection(),
    onSuccess: (collection) => {
      void queryClient.invalidateQueries({ queryKey: collectionKeys.list() });
      router.push(`/collections/${collection.id}`);
    },
  });

  return (
    <div className="mx-auto max-w-4xl">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="font-serif text-3xl">Collections</h1>
          <p className="mt-1 text-sm text-muted">Chapbooks and manuscripts: poems in sections, in the order you choose.</p>
        </div>
        <button
          type="button"
          disabled={create.isPending}
          onClick={() => create.mutate()}
          className="rounded-md bg-accent px-3 py-1.5 text-sm font-medium text-accent-foreground disabled:opacity-60"
        >
          New collection
        </button>
      </div>
      {create.isError && <p className="mt-2 text-sm text-danger">Couldn&apos;t create a collection. Try again.</p>}

      <div className="mt-6">
        {collections.isPending && <p className="text-muted" role="status">Loading collections…</p>}
        {collections.isError && (
          <div role="alert" className="space-y-2">
            <p>Couldn&apos;t load your collections.</p>
            <button className="rounded-md border border-border px-3 py-1.5 text-sm" onClick={() => collections.refetch()}>
              Try again
            </button>
          </div>
        )}
        {collections.data?.items.length === 0 && (
          <div className="rounded-lg border border-dashed border-border p-8 text-center text-muted">
            <p>No collections yet.</p>
            <p className="mt-1 text-sm">Start one to gather poems into a chapbook or manuscript.</p>
          </div>
        )}
        <ul className="grid gap-3 sm:grid-cols-2">
          {collections.data?.items.map((collection) => (
            <li key={collection.id}>
              <Link
                href={`/collections/${collection.id}`}
                className="block h-full rounded-lg border border-border bg-surface p-4 hover:border-accent"
              >
                <div className="flex items-baseline justify-between gap-3">
                  <h2 className="truncate font-serif text-xl" dir="auto">
                    {displayCollectionTitle(collection.title)}
                  </h2>
                  <time
                    dateTime={collection.updatedAt}
                    title={formatDateTime(collection.updatedAt)}
                    className="shrink-0 text-xs text-muted"
                  >
                    {relativeTime(collection.updatedAt)}
                  </time>
                </div>
                {collection.description && (
                  <p className="mt-2 line-clamp-2 text-sm text-muted" dir="auto">
                    {collection.description}
                  </p>
                )}
                <p className="mt-3 text-xs text-muted">
                  {plural(collection.poemCount, "poem")} · {plural(collection.sectionCount, "section")}
                </p>
              </Link>
            </li>
          ))}
        </ul>
      </div>
    </div>
  );
}
