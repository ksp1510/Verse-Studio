"use client";

import { keepPreviousData, useMutation, useQuery } from "@tanstack/react-query";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { companionFailureMessage, companionKeys, createConversation, listConversations } from "@/lib/companion/api";
import { useCompanionStatus } from "@/lib/companion/use-companion-status";
import { useOnline } from "@/lib/offline/provider";
import { ConversationLinks } from "./companion-home";

const STEP = 30;

/** Every conversation, newest first (/companion). */
export function ConversationsList() {
  const router = useRouter();
  const online = useOnline();
  const status = useCompanionStatus();
  const [size, setSize] = useState(STEP);
  const conversations = useQuery({
    queryKey: companionKeys.list(size),
    queryFn: () => listConversations(size),
    enabled: online,
    placeholderData: keepPreviousData,
  });
  const create = useMutation({
    mutationFn: () => createConversation(),
    onSuccess: (c) => router.push(`/companion/${c.id}`),
  });
  const data = conversations.data;

  return (
    <section className="mx-auto max-w-3xl space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="font-serif text-3xl">Conversations</h1>
          <p className="mt-1 text-sm text-muted">Everything you&apos;ve talked about with the companion.</p>
        </div>
        <button
          type="button"
          disabled={!status.ready || create.isPending}
          title={status.reason}
          onClick={() => create.mutate()}
          className="rounded-md bg-accent px-3 py-1.5 text-sm font-medium text-accent-foreground disabled:opacity-50"
        >
          New conversation
        </button>
      </div>
      {create.isError && <p className="text-sm text-danger">{companionFailureMessage(create.error)}</p>}
      {!online && !data && <p className="text-muted">Conversations need a connection.</p>}
      {conversations.isPending && online && <p className="text-muted" role="status">Loading conversations…</p>}
      {conversations.isError && <p className="text-muted" role="alert">Couldn&apos;t load conversations.</p>}
      {data && data.items.length === 0 && (
        <div className="rounded-lg border border-dashed border-border p-8 text-center text-muted">
          No conversations yet. Start one from Companion Home or with New conversation.
        </div>
      )}
      {data && <ConversationLinks items={data.items} />}
      {data && data.totalItems > data.items.length && (
        <button
          type="button"
          onClick={() => setSize((s) => s + STEP)}
          disabled={conversations.isFetching}
          className="rounded-md border border-border px-3 py-1.5 text-sm"
        >
          Show more
        </button>
      )}
    </section>
  );
}
