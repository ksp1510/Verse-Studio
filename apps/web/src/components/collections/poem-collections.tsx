"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import {
  addPoemToCollection,
  collectionKeys,
  collectionsContaining,
  displayCollectionTitle,
  listCollections,
} from "@/lib/collections/api";

/** In the poem editor: the collections this poem is in, and adding it to another. */
export function PoemCollections({ poemId }: { poemId: string }) {
  const queryClient = useQueryClient();
  const containing = useQuery({
    queryKey: collectionKeys.containing(poemId),
    queryFn: () => collectionsContaining(poemId),
  });
  const all = useQuery({ queryKey: collectionKeys.list(), queryFn: listCollections });
  const add = useMutation({
    mutationFn: (collectionId: string) => addPoemToCollection(collectionId, poemId),
    onSuccess: (collection) => {
      queryClient.setQueryData(collectionKeys.detail(collection.id), collection);
      void queryClient.invalidateQueries({ queryKey: collectionKeys.containing(poemId) });
      void queryClient.invalidateQueries({ queryKey: collectionKeys.list() });
    },
  });

  if (!containing.data) return null;
  const inIds = new Set(containing.data.map((c) => c.id));
  const others = all.data?.items.filter((c) => !inIds.has(c.id)) ?? [];

  return (
    <div className="flex flex-wrap items-center gap-2 text-sm text-muted">
      <span>{containing.data.length === 0 ? "Not in a collection" : "In"}</span>
      {containing.data.map((collection) => (
        <Link
          key={collection.id}
          href={`/collections/${collection.id}`}
          className="rounded-full border border-border px-2 py-0.5 text-xs text-foreground hover:border-accent"
          dir="auto"
        >
          {displayCollectionTitle(collection.title)}
        </Link>
      ))}
      {others.length > 0 && (
        <select
          aria-label="Add to collection"
          value=""
          disabled={add.isPending}
          onChange={(e) => e.target.value && add.mutate(e.target.value)}
          className="rounded border border-border bg-surface px-1 py-0.5 text-xs"
        >
          <option value="">Add to collection…</option>
          {others.map((collection) => (
            <option key={collection.id} value={collection.id}>
              {displayCollectionTitle(collection.title)}
            </option>
          ))}
        </select>
      )}
      {add.isError && <span className="text-danger">Couldn&apos;t add it. Try again.</span>}
    </div>
  );
}
