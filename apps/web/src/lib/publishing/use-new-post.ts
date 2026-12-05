"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useRouter } from "next/navigation";
import type { Studio } from "@/lib/offline/studio";
import { createPost, publishingKeys } from "./api";

/** Starts a post of a poem (optionally with a design and a date) and opens it (PRD PUB-01). */
export function useNewPost() {
  const router = useRouter();
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({ studio, poemId, designId, scheduledAt }: { studio: Studio; poemId: string; designId?: string; scheduledAt?: string }) => {
      const serverId = await studio.onServer(poemId);
      return createPost({ poemId: serverId, designId: designId ?? null, kind: "FEED", scheduledAt: scheduledAt ?? null });
    },
    onSuccess: (post) => {
      void queryClient.invalidateQueries({ queryKey: publishingKeys.lists() });
      router.push(`/publishing/${post.id}`);
    },
  });
}
