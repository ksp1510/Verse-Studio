"use client";

import { useQuery, useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { useState } from "react";
import {
  companionFailureMessage,
  companionKeys,
  createConversation,
  listConversations,
  type ContextType,
} from "@/lib/companion/api";
import { setPendingMessage } from "@/lib/companion/pending";
import { useCompanionStatus } from "@/lib/companion/use-companion-status";
import { useOnline } from "@/lib/offline/provider";
import { ConversationThread } from "./conversation-view";
import { MessageBox } from "./message-box";

interface Props {
  type: Exclude<ContextType, "NONE">;
  /** "Monsoon": what the conversation is about, for the panel's heading. */
  name: string;
  /**
   * Saves the editor's changes and syncs them, then gives the server id: the
   * companion reads from the server, so it should see the text as it is now.
   */
  prepare: () => Promise<string>;
  /** The server id, when already known (to find earlier conversations). */
  serverId?: string;
  onClose: () => void;
}

const SUGGESTIONS: Record<Props["type"], string[]> = {
  POEM: ["What's working in this poem?", "Which of my other poems is it closest to?", "Suggest a few titles"],
  COLLECTION: ["Review this collection", "Is the order working?", "Which poem feels out of place?"],
};

/**
 * "Ask the companion" beside the poem or collection editor (ADR 0005 §9): the latest
 * conversation about this item, or a new one started with the first message.
 */
export function CompanionPanel({ type, name, prepare, serverId, onClose }: Props) {
  const online = useOnline();
  const status = useCompanionStatus();
  const queryClient = useQueryClient();
  const [chosen, setChosen] = useState<string | null | undefined>(undefined); // undefined: the latest
  const [starting, setStarting] = useState(false);
  const [error, setError] = useState<unknown>(null);
  const earlier = useQuery({
    queryKey: companionKeys.list(1, serverId),
    queryFn: () => listConversations(1, 0, serverId),
    enabled: online && Boolean(serverId),
  });
  const latest = earlier.data?.items[0]?.id ?? null;
  const conversationId = chosen === undefined ? latest : chosen;
  const loadingLatest = chosen === undefined && Boolean(serverId) && online && earlier.isPending;

  async function start(message: string, thinkHarder: boolean) {
    setStarting(true);
    setError(null);
    try {
      const referenceId = await prepare();
      const conversation = await createConversation({ type, referenceId });
      setPendingMessage(conversation.id, { message, thinkHarder });
      void queryClient.invalidateQueries({ queryKey: [...companionKeys.conversations(), "list"] });
      setChosen(conversation.id);
    } catch (e) {
      setError(e);
    } finally {
      setStarting(false);
    }
  }

  const label = type === "POEM" ? "this poem" : "this collection";

  return (
    <aside
      aria-label="Companion"
      className="fixed inset-y-0 right-0 z-10 flex w-full max-w-md flex-col border-l border-border bg-surface shadow-lg lg:sticky lg:top-8 lg:h-[calc(100vh-4rem)] lg:rounded-lg lg:border lg:shadow-none"
    >
      <div className="flex items-center justify-between gap-2 border-b border-border px-4 py-3">
        <div className="min-w-0">
          <h2 className="font-medium">Ask the companion</h2>
          <p className="truncate text-xs text-muted">About {name}</p>
        </div>
        <div className="flex shrink-0 items-center gap-3 text-sm">
          {conversationId && (
            <>
              <Link href={`/companion/${conversationId}`} className="text-muted hover:underline">
                Full view
              </Link>
              <button type="button" className="text-muted hover:underline" onClick={() => setChosen(null)}>
                New
              </button>
            </>
          )}
          <button type="button" aria-label="Close companion" className="text-muted hover:text-foreground" onClick={onClose}>
            ✕
          </button>
        </div>
      </div>

      <div className="flex min-h-0 flex-1 flex-col gap-4 overflow-y-auto p-4">
        {loadingLatest ? (
          <p className="text-sm text-muted" role="status">Opening…</p>
        ) : conversationId ? (
          // Each send first saves and syncs the editor, so the companion reads the latest text.
          <ConversationThread key={conversationId} id={conversationId} beforeSend={async () => void (await prepare())} compact />
        ) : (
          <>
            <p className="text-sm text-muted">
              Ask about {label}. The companion reads it as it is now, and can look at the rest of your library too.
            </p>
            <div className="flex flex-wrap gap-2" aria-label="Suggestions">
              {SUGGESTIONS[type].map((s) => (
                <button
                  key={s}
                  type="button"
                  disabled={!status.ready || starting}
                  onClick={() => void start(s, false)}
                  className="rounded-full border border-border px-3 py-1 text-xs text-muted enabled:hover:border-accent enabled:hover:text-foreground disabled:opacity-50"
                >
                  {s}
                </button>
              ))}
            </div>
            <div className="mt-auto">
              <MessageBox
                onSend={(m, deep) => void start(m, deep)}
                busy={starting}
                disabledReason={status.reason}
                placeholder={`Ask about ${label}…`}
                autoFocus
              />
            </div>
            {error !== null && <p className="text-sm text-danger" role="alert">{companionFailureMessage(error)}</p>}
          </>
        )}
      </div>
    </aside>
  );
}
