"use client";

import { useQueryClient } from "@tanstack/react-query";
import { useCallback, useRef, useState } from "react";
import { ApiError } from "@/lib/api/client";
import { literaryKeys, PROPOSAL_TOOLS } from "@/lib/literary/api";
import { memoryKeys } from "@/lib/memory/api";
import {
  companionKeys,
  sendMessage,
  STREAM_INTERRUPTED,
  type ConversationDetail,
  type TurnDone,
} from "./api";

/** The turn in progress: what the writer sent and the reply so far. */
export interface Turn {
  message: string;
  clientMessageId: string;
  thinkHarder: boolean;
  reply: string;
  looking?: string;
  error?: unknown;
}

/**
 * Sends a message and follows the streamed reply. When it's done, the saved messages
 * replace the in-progress ones in the conversation's cached detail. A failed turn
 * can be retried: the same clientMessageId means the server won't answer twice.
 */
export function useTurn(conversationId: string, beforeSend?: () => Promise<void>) {
  const queryClient = useQueryClient();
  const [turn, setTurn] = useState<Turn | null>(null);
  const busy = useRef(false);
  // Read when sending, so a new function each render doesn't matter.
  const prepare = useRef(beforeSend);
  prepare.current = beforeSend;

  const run = useCallback(
    async (next: Turn) => {
      if (busy.current) return;
      busy.current = true;
      setTurn(next);
      try {
        // e.g. the editor saves and syncs, so the companion reads the latest text.
        await prepare.current?.();
        const done = await sendMessage(
          conversationId,
          { message: next.message, clientMessageId: next.clientMessageId, thinkHarder: next.thinkHarder },
          {
            onDelta: (text) => setTurn((t) => t && { ...t, looking: undefined, reply: t.reply + text }),
            onTool: (label) => setTurn((t) => t && { ...t, looking: label }),
          },
        );
        record(done);
        setTurn(null);
      } catch (error) {
        setTurn((t) => t && { ...t, looking: undefined, error });
        if (error instanceof ApiError && error.code === STREAM_INTERRUPTED) {
          // The server finishes and saves the reply anyway; pick it up.
          setTimeout(() => {
            void queryClient.invalidateQueries({ queryKey: companionKeys.detail(conversationId) });
          }, 3000);
        }
      } finally {
        busy.current = false;
      }
    },
    // eslint-disable-next-line react-hooks/exhaustive-deps -- record is stable for a conversation
    [conversationId, queryClient],
  );

  function record(done: TurnDone) {
    queryClient.setQueryData<ConversationDetail>(companionKeys.detail(conversationId), (detail) => {
      if (!detail) return detail;
      const known = new Set(detail.messages.map((m) => m.id));
      const added = [done.userMessage, done.reply].filter((m) => !known.has(m.id));
      return { conversation: done.conversation, messages: [...detail.messages, ...added] };
    });
    void queryClient.invalidateQueries({ queryKey: [...companionKeys.conversations(), "list"] });
    if (done.reply.toolUses.some((use) => use.name === "suggest_memory")) {
      void queryClient.invalidateQueries({ queryKey: memoryKeys.all });
    }
    if (done.reply.toolUses.some((use) => PROPOSAL_TOOLS.includes(use.name))) {
      void queryClient.invalidateQueries({ queryKey: literaryKeys.proposals(conversationId) });
    }
  }

  const send = useCallback(
    (message: string, thinkHarder: boolean) =>
      run({ message, thinkHarder, clientMessageId: crypto.randomUUID(), reply: "" }),
    [run],
  );

  const retry = useCallback(() => {
    if (turn) void run({ ...turn, reply: "", error: undefined });
  }, [run, turn]);

  /** Forget a failed turn whose message the server already holds (after reloading). */
  const dismiss = useCallback(() => setTurn(null), []);

  return { turn, busy: Boolean(turn && !turn.error), send, retry, dismiss };
}
