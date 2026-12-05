"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { ApiError } from "@/lib/api/client";
import { collectionKeys, displayCollectionTitle } from "@/lib/collections/api";
import {
  companionFailureMessage,
  companionKeys,
  deleteConversation,
  getConversation,
  updateConversation,
  type Conversation,
  type Message,
  type Reference,
} from "@/lib/companion/api";
import { takePendingMessage } from "@/lib/companion/pending";
import { Proposals, type ProposalsProps } from "@/components/literary/proposals";
import { MemorySuggestions } from "@/components/memory/memory-suggestions";
import { useCompanionStatus } from "@/lib/companion/use-companion-status";
import { useTurn, type Turn } from "@/lib/companion/use-turn";
import { useOnline } from "@/lib/offline/provider";
import { useStudio } from "@/lib/offline/studio";
import { poemKeys } from "@/lib/poems/api";
import { displayTitle } from "@/lib/poems/format";
import { useRouteId } from "@/lib/route-id";
import { CompanionText } from "./companion-text";
import { MessageBox } from "./message-box";

/** /companion/<id>. Render inside <Suspense>: it reads the address. */
export function ConversationRoute() {
  return <ConversationView id={useRouteId()} />;
}

export function ConversationView({ id }: { id: string }) {
  const online = useOnline();
  const detail = useConversation(id);

  if (!online && !detail.data) {
    return (
      <section className="mx-auto max-w-3xl">
        <h1 className="font-serif text-3xl">Conversation</h1>
        <p className="mt-4 text-muted">Conversations need a connection. Your poems and collections are still here to write in.</p>
      </section>
    );
  }

  return (
    <section className="mx-auto flex max-w-3xl flex-col gap-6">
      {detail.data && <Header conversation={detail.data.conversation} />}
      <ConversationThread id={id} autoFocus stickyBox />
    </section>
  );
}

function useConversation(id: string) {
  const online = useOnline();
  return useQuery({
    queryKey: companionKeys.detail(id),
    queryFn: () => getConversation(id),
    enabled: online,
    retry: (count, error) => !(error instanceof ApiError && error.status === 404) && count < 2,
  });
}

interface ThreadProps extends Pick<ProposalsProps, "beforeApply" | "onApplied"> {
  id: string;
  /** Runs before each message is sent (the editor saves and syncs first). */
  beforeSend?: () => Promise<void>;
  autoFocus?: boolean;
  /** Keep the message box in view at the bottom of the page. */
  stickyBox?: boolean;
  compact?: boolean;
}

/** The messages, the reply being written, and the message box: the full page and the editors' panel. */
export function ConversationThread({ id, beforeSend, autoFocus, stickyBox, compact, beforeApply, onApplied }: ThreadProps) {
  const detail = useConversation(id);
  const status = useCompanionStatus();
  const { turn, busy, send, retry, dismiss } = useTurn(id, beforeSend);

  // A first message (typed on Companion Home or in a new panel) is sent as soon as the thread opens.
  useEffect(() => {
    const pending = takePendingMessage(id);
    if (pending) void send(pending.message, pending.thinkHarder);
  }, [id, send]);

  // After a dropped connection the reply is saved anyway: once a reload shows it, drop the error.
  const saved = detail.data?.messages ?? [];
  const sentAt = turn ? saved.findIndex((m) => m.role === "USER" && m.clientMessageId === turn.clientMessageId) : -1;
  const answered = turn?.error !== undefined && sentAt >= 0 && saved[sentAt + 1]?.role === "ASSISTANT";
  useEffect(() => {
    if (answered) dismiss();
  }, [answered, dismiss]);

  const bottom = useRef<HTMLDivElement>(null);
  const replyLength = turn?.reply.length ?? 0;
  useEffect(() => {
    bottom.current?.scrollIntoView?.({ block: "end" });
  }, [replyLength, saved.length, turn?.looking]);

  if (detail.isPending && detail.fetchStatus !== "idle" && !turn) {
    return <p className="text-muted" role="status">Opening conversation…</p>;
  }
  if (detail.isError && !turn) {
    return (
      <div className="space-y-3" role="alert">
        <p>{companionFailureMessage(detail.error)}</p>
        {!compact && (
          <Link href="/companion" className="text-sm underline-offset-2 hover:underline">
            ← All conversations
          </Link>
        )}
      </div>
    );
  }

  return (
    <>
      <ol className={compact ? "space-y-4 text-sm" : "space-y-6"} aria-label="Messages" aria-live="polite">
        {saved.map((message) => (
          <li key={message.id}>
            <MessageItem message={message} />
          </li>
        ))}
        {turn && !answered && <TurnItems turn={turn} alreadySaved={sentAt >= 0} onRetry={retry} />}
      </ol>
      {saved.length === 0 && !turn && !compact && (
        <p className="text-muted">Ask anything about your poems and collections. The companion looks things up before it answers.</p>
      )}
      <Proposals conversationId={id} beforeApply={beforeApply} onApplied={onApplied} />
      <MemorySuggestions conversationId={id} />
      <div ref={bottom} />
      <div className={stickyBox ? "sticky bottom-4" : undefined}>
        <MessageBox onSend={(m, deep) => void send(m, deep)} busy={busy} disabledReason={status.reason} autoFocus={autoFocus} />
      </div>
    </>
  );
}

function Header({ conversation }: { conversation: Conversation }) {
  const router = useRouter();
  const queryClient = useQueryClient();
  const [editing, setEditing] = useState(false);
  const [title, setTitle] = useState("");
  const update = useMutation({
    mutationFn: (patch: Parameters<typeof updateConversation>[1]) => updateConversation(conversation.id, patch),
    onSuccess: (updated) => {
      queryClient.setQueryData(companionKeys.detail(conversation.id), (d: { messages: Message[] } | undefined) =>
        d ? { ...d, conversation: updated } : d,
      );
      void queryClient.invalidateQueries({ queryKey: [...companionKeys.conversations(), "list"] });
      setEditing(false);
    },
  });
  const remove = useMutation({
    mutationFn: () => deleteConversation(conversation.id),
    onSuccess: () => {
      queryClient.removeQueries({ queryKey: companionKeys.detail(conversation.id) });
      void queryClient.invalidateQueries({ queryKey: [...companionKeys.conversations(), "list"] });
      router.push("/companion");
    },
  });

  return (
    <header className="space-y-2">
      <Link href="/companion" className="text-sm text-muted underline-offset-2 hover:underline">
        ← Conversations
      </Link>
      {editing ? (
        <form
          className="flex flex-wrap gap-2"
          onSubmit={(e) => {
            e.preventDefault();
            update.mutate({ title });
          }}
        >
          <label htmlFor="conversation-title" className="sr-only">
            Conversation title
          </label>
          <input
            id="conversation-title"
            value={title}
            maxLength={120}
            autoFocus
            onChange={(e) => setTitle(e.target.value)}
            className="min-w-60 flex-1 rounded-md border border-border bg-surface px-3 py-1.5 font-serif text-2xl"
          />
          <button type="submit" disabled={update.isPending} className="rounded-md bg-accent px-3 py-1.5 text-sm text-accent-foreground">
            Save
          </button>
          <button type="button" onClick={() => setEditing(false)} className="rounded-md border border-border px-3 py-1.5 text-sm">
            Cancel
          </button>
        </form>
      ) : (
        <div className="flex flex-wrap items-baseline justify-between gap-3">
          <h1 className="font-serif text-3xl">{conversation.title ?? "New conversation"}</h1>
          <div className="flex gap-3 text-sm text-muted">
            <button
              type="button"
              className="hover:underline"
              onClick={() => {
                setTitle(conversation.title ?? "");
                setEditing(true);
              }}
            >
              Rename
            </button>
            <button
              type="button"
              disabled={remove.isPending}
              className="text-danger hover:underline"
              onClick={() => {
                if (window.confirm("Delete this conversation and all its messages? This can't be undone.")) remove.mutate();
              }}
            >
              Delete
            </button>
          </div>
        </div>
      )}
      <ContextChip conversation={conversation} onClear={() => update.mutate({ context: { type: "NONE" } })} />
      {(update.isError || remove.isError) && (
        <p className="text-sm text-danger">{companionFailureMessage(update.error ?? remove.error)}</p>
      )}
    </header>
  );
}

/** "About: Monsoon" for a conversation opened from a poem or collection. */
function ContextChip({ conversation, onClear }: { conversation: Conversation; onClear: () => void }) {
  const studio = useStudio();
  const { type, referenceId } = conversation.context;
  const poem = useQuery({
    queryKey: poemKeys.detail(referenceId ?? ""),
    queryFn: () => studio!.getPoem(referenceId!),
    enabled: Boolean(studio && type === "POEM" && referenceId),
  });
  const collection = useQuery({
    queryKey: collectionKeys.detail(referenceId ?? ""),
    queryFn: () => studio!.getCollection(referenceId!),
    enabled: Boolean(studio && type === "COLLECTION" && referenceId),
  });
  if (type === "NONE" || !referenceId) return null;
  const isPoem = type === "POEM";
  const name = isPoem
    ? poem.data ? displayTitle(poem.data.title) : "a poem"
    : collection.data ? displayCollectionTitle(collection.data.title) : "a collection";
  return (
    <p className="inline-flex items-center gap-2 rounded-full border border-border px-3 py-1 text-sm">
      <span className="text-muted">About:</span>
      <Link href={isPoem ? `/write/${referenceId}` : `/collections/${referenceId}`} className="hover:underline">
        {name}
      </Link>
      <button type="button" onClick={onClear} aria-label="Stop focusing on this" title="Talk about everything instead" className="text-muted hover:text-foreground">
        ×
      </button>
    </p>
  );
}

function MessageItem({ message }: { message: Message }) {
  if (message.role === "USER") return <UserBubble text={message.content} />;
  return <Reply text={message.content} references={message.references} />;
}

function UserBubble({ text }: { text: string }) {
  return (
    <div className="ml-auto w-fit max-w-[85%] whitespace-pre-wrap rounded-lg bg-accent/10 px-4 py-2">
      <span className="sr-only">You: </span>
      {text}
    </div>
  );
}

function Reply({ text, references, looking }: { text: string; references?: Reference[]; looking?: string }) {
  const unique = [...new Map((references ?? []).map((r) => [`${r.type}:${r.id}`, r])).values()];
  return (
    <div className="space-y-2">
      <span className="sr-only">Companion: </span>
      {text && <CompanionText text={text} />}
      {looking && (
        <p className="text-sm text-muted" role="status">
          <span className="animate-pulse">●</span> {looking}…
        </p>
      )}
      {unique.length > 0 && (
        <p className="text-sm text-muted">
          Looked at:{" "}
          {unique.map((r, i) => (
            <span key={`${r.type}:${r.id}`}>
              {i > 0 && ", "}
              <Link
                href={r.type === "POEM" ? `/write/${r.id}` : `/collections/${r.id}`}
                className="italic underline-offset-2 hover:underline"
              >
                {r.type === "POEM" ? displayTitle(r.title) : displayCollectionTitle(r.title)}
              </Link>
            </span>
          ))}
        </p>
      )}
    </div>
  );
}

function TurnItems({ turn, alreadySaved, onRetry }: { turn: Turn; alreadySaved: boolean; onRetry: () => void }) {
  return (
    <>
      {!alreadySaved && (
        <li>
          <UserBubble text={turn.message} />
        </li>
      )}
      <li>
        {turn.error ? (
          <div role="alert" className="space-y-2 text-sm">
            {turn.reply && <CompanionText text={turn.reply} />}
            <p className="text-danger">{companionFailureMessage(turn.error)}</p>
            <button type="button" onClick={onRetry} className="rounded-md border border-border px-3 py-1.5">
              Try again
            </button>
          </div>
        ) : (
          <Reply text={turn.reply} looking={turn.looking ?? (turn.reply ? undefined : "Thinking")} />
        )}
      </li>
    </>
  );
}
