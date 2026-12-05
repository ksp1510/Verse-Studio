"use client";

import { useQuery } from "@tanstack/react-query";
import { listMemories, memoryKeys } from "@/lib/memory/api";
import { useOnline } from "@/lib/offline/provider";
import { SuggestionCard } from "./suggestion-card";

/** Under a conversation: what the companion suggested remembering here, waiting for the writer (MEM-03). */
export function MemorySuggestions({ conversationId }: { conversationId: string }) {
  const online = useOnline();
  const suggestions = useQuery({
    queryKey: memoryKeys.suggestions(conversationId),
    queryFn: () => listMemories("SUGGESTED", conversationId),
    enabled: online,
  });
  const waiting = suggestions.data ?? [];
  if (waiting.length === 0) return null;
  return (
    <section aria-label="Suggested memories" className="space-y-2">
      <p className="text-sm text-muted">
        The companion suggests remembering {waiting.length === 1 ? "this" : "these"}. Nothing is kept unless you choose
        Remember; you can see everything it remembers in Settings → Memory.
      </p>
      <ul className="space-y-2">
        {waiting.map((memory) => (
          <SuggestionCard key={memory.id} memory={memory} />
        ))}
      </ul>
    </section>
  );
}
