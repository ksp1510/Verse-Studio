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
import type { ProposalsProps } from "@/components/literary/proposals";
import { POEM_KINDS, type PoemKind } from "@/lib/poems/api";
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
  /** The poem's language, so Translate offers only the others. */
  language?: string | null;
  /** For a poem: what kind of writing it is, so the one-click requests fit it. */
  kind?: PoemKind;
  /** After the writer applies one of the companion's proposals here. */
  onApplied?: ProposalsProps["onApplied"];
  onClose: () => void;
}

const TRANSLATE_INTO = [
  { code: "en", name: "English" },
  { code: "gu", name: "Gujarati" },
  { code: "hi", name: "Hindi" },
];

/** Translate buttons for a poem (PRD LIT-08): a translation is proposed as a new poem. */
export function translateSuggestions(language: string | null | undefined, kind: PoemKind = "POEM"): Suggestion[] {
  const noun = POEM_KINDS[kind].noun;
  const keep = kind === "POEM" ? "meaning, images and line structure" : "meaning, voice and paragraphs";
  return TRANSLATE_INTO.filter((l) => l.code !== language).map((l) => ({
    label: `Translate into ${l.name}`,
    message:
      `Translate this ${noun} into ${l.name} and propose it as a new ${noun}. Keep its ${keep} ` +
      "as closely as the language allows, and tell me briefly about any choices you had to make.",
  }));
}

const rate = (noun: string, improvements: string) => ({
  label: `Rate this ${noun}`,
  message:
    `Rate this ${noun} for originality and uniqueness: first say what's fresh and what's familiar, then give the score ` +
    `out of 10 that this supports, using the whole scale. Then suggest improvements that keep the ${noun} ` +
    `almost as it is: small changes only (${improvements}), each shown as before → after. ` +
    "Finally, suggest three titles.",
});

const tighter = (noun: string) => ({
  label: "Propose a tighter version",
  message:
    `Propose a tighter revision of this ${noun} that I can apply: cut what isn't needed and sharpen weak words, ` +
    "but keep my voice, images and paragraphs wherever you can.",
});

/** One-click requests for a story, letter or essay: the poem's, adapted to prose. */
export const PROSE_SUGGESTIONS: Record<Exclude<PoemKind, "POEM">, Suggestion[]> = {
  STORY: [
    rate("story", "a word, a sentence cut or moved, a line of dialogue"),
    { label: "What's working in this story?" },
    {
      label: "Does the opening pull me in?",
      message: "Read the opening paragraph as a stranger. Does it make you want to read on? Say why, and suggest one change if it doesn't.",
    },
    {
      label: "Check the pacing",
      message: "Where does this story move too fast or drag? Point to the passages, and suggest what to cut or expand.",
    },
    {
      label: "Are the characters alive?",
      message: "Do the characters feel real? Point to what brings each to life and where they go flat, quoting the text.",
    },
    {
      label: "Does the ending land?",
      message: "Does the ending land? Tell me what it does, and whether what comes before earns it.",
    },
    { label: "Suggest a few titles", message: "Suggest five titles for this story in different styles, each with a line on why." },
    tighter("story"),
  ],
  LETTER: [
    rate("letter", "a word, a sentence cut or moved, the opening or closing line"),
    { label: "What's working in this letter?" },
    {
      label: "How will it be received?",
      message: "Read this letter as the person it's addressed to. What will they feel, and is anything likely to land differently from how it's meant?",
    },
    {
      label: "Strengthen the opening and close",
      message: "Look at how this letter opens and how it closes. Suggest one small change to each, shown as before → after, if it would help.",
    },
    {
      label: "Is the tone right?",
      message: "Is the tone consistent and right for what this letter is trying to do? Point to any sentence where it slips.",
    },
    tighter("letter"),
  ],
  ESSAY: [
    rate("essay", "a word, a sentence cut or moved, a clearer transition"),
    { label: "What's working in this essay?" },
    {
      label: "What's the central idea?",
      message: "In one or two sentences, what is this essay's central idea? Then tell me where it's clearest and where it wanders.",
    },
    {
      label: "Check the structure",
      message: "Does each paragraph lead to the next? Point to weak transitions and suggest an order or a linking sentence if it helps.",
    },
    {
      label: "Does the ending earn it?",
      message: "Does the conclusion follow from what comes before, or does it claim more than the essay has shown?",
    },
    { label: "Suggest a few titles", message: "Suggest five titles for this essay in different styles, each with a line on why." },
    tighter("essay"),
  ],
};

/** One-click requests: a short label, and the fuller message it sends (the label itself when it's enough). */
interface Suggestion {
  label: string;
  message?: string;
}

export const SUGGESTIONS: Record<Props["type"], Suggestion[]> = {
  POEM: [
    {
      label: "Rate this poem",
      message:
        "Rate this poem for originality and uniqueness: first say what's fresh and what's familiar, then give the score " +
        "out of 10 that this supports, using the whole scale. Then suggest improvements that keep the poem " +
        "almost as it is: small changes only (a word, a line break, punctuation), each shown as before → after. " +
        "Finally, suggest three titles.",
    },
    { label: "What's working in this poem?" },
    {
      label: "Light edits only",
      message:
        "Suggest the smallest edits that would make this poem stronger: at most five, each a word, a line break or " +
        "punctuation, shown as before → after with a short reason. Keep my voice and meaning.",
    },
    {
      label: "Strongest and weakest lines",
      message:
        "Which is the strongest line in this poem and which is the weakest, and why? Suggest one way to lift the " +
        "weakest without changing what it means.",
    },
    {
      label: "Check my line breaks",
      message:
        "Look at my line breaks. Which ones work, and which would be stronger somewhere else? Show any change as " +
        "before → after.",
    },
    {
      label: "Does the ending land?",
      message: "Does the ending land? Tell me what it does, and whether what comes before earns it.",
    },
    {
      label: "Read it as a stranger",
      message:
        "Read this poem as someone seeing it for the first time. What did you feel, which image stayed with you, and " +
        "where did you lose the thread?",
    },
    {
      label: "Suggest a few titles",
      message:
        "Suggest five titles for this poem in different styles (plain, an image, a phrase from the poem, a question, " +
        "a single word), each with a line on why.",
    },
    { label: "Which of my other poems is it closest to?" },
    {
      label: "Propose a tighter version",
      message:
        "Propose a tighter revision of this poem that I can apply: cut what isn't needed and sharpen weak words, " +
        "but keep my voice, images and line breaks wherever you can.",
    },
  ],
  COLLECTION: [
    { label: "Review this collection" },
    { label: "Is the order working?" },
    { label: "Which poem feels out of place?" },
    { label: "What ties these poems together?" },
    {
      label: "Suggest a title",
      message: "Suggest five titles for this collection, each with a line on why it fits these poems.",
    },
    {
      label: "Strongest opening and closing",
      message:
        "Which of these poems would make the strongest opening, and which the strongest close? Say why, quoting a line " +
        "from each.",
    },
  ],
};

/**
 * "Ask the companion" beside the poem or collection editor (ADR 0005 §9): the latest
 * conversation about this item, or a new one started with the first message.
 */
export function CompanionPanel({ type, kind = "POEM", name, prepare, serverId, language, onApplied, onClose }: Props) {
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
      className="fixed top-14 bottom-0 right-0 z-10 lg:bottom-auto flex w-full max-w-md flex-col border-l border-border bg-surface shadow-lg lg:sticky lg:top-8 lg:h-[calc(100vh-4rem)] lg:rounded-lg lg:border lg:shadow-none"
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
          <ConversationThread
            key={conversationId}
            id={conversationId}
            beforeSend={async () => void (await prepare())}
            beforeApply={async () => void (await prepare())}
            onApplied={onApplied}
            compact
          />
        ) : (
          <>
            <p className="text-sm text-muted">
              Ask about {label}. The companion reads it as it is now, and can look at the rest of your library too.
            </p>
            <div className="flex flex-wrap gap-2" aria-label="Suggestions">
              {[
                ...(type === "POEM" && kind !== "POEM" ? PROSE_SUGGESTIONS[kind] : SUGGESTIONS[type]),
                ...(type === "POEM" ? translateSuggestions(language, kind) : []),
              ].map((s) => (
                <button
                  key={s.label}
                  type="button"
                  disabled={!status.ready || starting}
                  onClick={() => void start(s.message ?? s.label, false)}
                  className="rounded-full border border-border px-3 py-1 text-xs text-muted enabled:hover:border-accent enabled:hover:text-foreground disabled:opacity-50"
                >
                  {s.label}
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
