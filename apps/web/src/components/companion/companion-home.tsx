"use client";

import { useMutation, useQuery } from "@tanstack/react-query";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useSyncExternalStore } from "react";
import { authKeys, type CurrentUser } from "@/lib/auth/api";
import { collectionKeys, displayCollectionTitle } from "@/lib/collections/api";
import {
  companionFailureMessage,
  companionKeys,
  createConversation,
  listConversations,
} from "@/lib/companion/api";
import { setPendingMessage } from "@/lib/companion/pending";
import { useCompanionStatus } from "@/lib/companion/use-companion-status";
import { useOnline, useSyncOnOpen } from "@/lib/offline/provider";
import { useStudio } from "@/lib/offline/studio";
import { poemKeys } from "@/lib/poems/api";
import { displayTitle, relativeTime } from "@/lib/poems/format";
import { MessageBox } from "./message-box";

export const STARTERS = [
  "What have I been writing about lately?",
  "Review my latest collection",
  "Find my poems about rain",
  "Which drafts have I left unfinished?",
];

const RECENT_POEMS = { sort: "updated", size: 4 } as const;

const noChanges = () => () => undefined;

function greeting(hour: number) {
  if (hour < 5) return "Writing late";
  if (hour < 12) return "Good morning";
  if (hour < 18) return "Good afternoon";
  return "Good evening";
}

/** Companion Home (ADR 0005 §9, TDD §9.2): talk, pick up recent work, revisit conversations. */
export function CompanionHome() {
  const router = useRouter();
  const status = useCompanionStatus();
  // Filled in by the app shell; read from its cache.
  const me = useQuery<CurrentUser>({ queryKey: authKeys.me, enabled: false });
  // The browser's hour, not the server's; "Welcome" while prerendering.
  const hello = useSyncExternalStore(noChanges, () => greeting(new Date().getHours()), () => "Welcome");

  const start = useMutation({
    mutationFn: async (input: { message: string; thinkHarder: boolean }) => {
      const conversation = await createConversation();
      setPendingMessage(conversation.id, input);
      return conversation;
    },
    onSuccess: (conversation) => router.push(`/companion/${conversation.id}`),
  });

  const name = me.data?.displayName?.split(" ")[0];

  return (
    <section className="mx-auto max-w-3xl space-y-10">
      <div className="space-y-4">
        <h1 className="font-serif text-3xl">
          {hello}
          {name ? `, ${name}` : ""}.
        </h1>
        <MessageBox
          onSend={(message, thinkHarder) => start.mutate({ message, thinkHarder })}
          busy={start.isPending}
          disabledReason={status.reason}
          placeholder="Ask about your poems, your collections, what you've been writing…"
        />
        {start.isError && <p className="text-sm text-danger">{companionFailureMessage(start.error)}</p>}
        <div className="flex flex-wrap gap-2" aria-label="Suggestions">
          {STARTERS.map((starter) => (
            <button
              key={starter}
              type="button"
              disabled={!status.ready || start.isPending}
              onClick={() => start.mutate({ message: starter, thinkHarder: false })}
              className="rounded-full border border-border px-3 py-1 text-sm text-muted enabled:hover:border-accent enabled:hover:text-foreground disabled:opacity-50"
            >
              {starter}
            </button>
          ))}
        </div>
      </div>

      <RecentWork />
      <RecentConversations />
    </section>
  );
}

/** From this browser's copy, so it shows offline too; fetches changes from other devices on open. */
function RecentWork() {
  useSyncOnOpen("home");
  const studio = useStudio();
  const poems = useQuery({
    queryKey: poemKeys.list(RECENT_POEMS),
    queryFn: () => studio!.listPoems(RECENT_POEMS),
    enabled: Boolean(studio),
  });
  const collections = useQuery({
    queryKey: collectionKeys.list(),
    queryFn: () => studio!.listCollections(),
    enabled: Boolean(studio),
  });
  const project = collections.data?.items[0];
  const recent = poems.data?.items ?? [];
  if (!project && recent.length === 0) return null;

  return (
    <div className="space-y-3">
      <h2 className="text-sm font-semibold uppercase tracking-wide text-muted">Recent work</h2>
      <div className="grid gap-3 sm:grid-cols-2">
        {project && (
          <Link
            href={`/collections/${project.id}`}
            className="rounded-lg border border-border bg-surface p-4 hover:border-accent sm:col-span-2"
          >
            <span className="text-xs uppercase tracking-wide text-muted">Current collection</span>
            <span className="mt-1 block font-serif text-xl">{displayCollectionTitle(project.title)}</span>
            <span className="text-sm text-muted">
              {project.poemCount} {project.poemCount === 1 ? "poem" : "poems"} · edited {relativeTime(project.updatedAt)}
            </span>
          </Link>
        )}
        {recent.map((poem) => (
          <Link key={poem.id} href={`/write/${poem.id}`} className="rounded-lg border border-border bg-surface p-4 hover:border-accent">
            <span className="block font-serif text-lg">{displayTitle(poem.title)}</span>
            <span className="line-clamp-2 text-sm text-muted">{poem.excerpt}</span>
            <span className="mt-1 block text-xs text-muted">Edited {relativeTime(poem.updatedAt)}</span>
          </Link>
        ))}
      </div>
    </div>
  );
}

function RecentConversations() {
  const online = useOnline();
  const conversations = useQuery({
    queryKey: companionKeys.list(5),
    queryFn: () => listConversations(5),
    enabled: online,
  });
  const items = conversations.data?.items ?? [];

  return (
    <div className="space-y-3">
      <div className="flex items-baseline justify-between">
        <h2 className="text-sm font-semibold uppercase tracking-wide text-muted">Recent conversations</h2>
        {items.length > 0 && (
          <Link href="/companion" className="text-sm text-muted hover:underline">
            All conversations →
          </Link>
        )}
      </div>
      {!online && !conversations.data && <p className="text-sm text-muted">Conversations show when you&apos;re online.</p>}
      {conversations.isError && <p className="text-sm text-muted">Couldn&apos;t load conversations.</p>}
      {conversations.data && items.length === 0 && (
        <p className="text-sm text-muted">None yet. Ask something above to start one.</p>
      )}
      <ConversationLinks items={items} />
    </div>
  );
}

export function ConversationLinks({ items }: { items: { id: string; title: string | null; updatedAt: string; messageCount: number }[] }) {
  if (items.length === 0) return null;
  return (
    <ul className="divide-y divide-border rounded-lg border border-border bg-surface">
      {items.map((c) => (
        <li key={c.id}>
          <Link href={`/companion/${c.id}`} className="flex items-baseline justify-between gap-3 px-4 py-3 hover:bg-background">
            <span className="truncate">{c.title ?? "New conversation"}</span>
            <span className="shrink-0 text-xs text-muted">{relativeTime(c.updatedAt)}</span>
          </Link>
        </li>
      ))}
    </ul>
  );
}
