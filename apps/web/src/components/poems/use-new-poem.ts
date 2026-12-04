"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useRouter } from "next/navigation";
import { createPoem, poemKeys } from "@/lib/poems/api";

/** Creates an empty poem and opens it in the Writing Studio. */
export function useNewPoem() {
  const router = useRouter();
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: () => createPoem(),
    onSuccess: (poem) => {
      queryClient.setQueryData(poemKeys.detail(poem.id), poem);
      void queryClient.invalidateQueries({ queryKey: poemKeys.lists() });
      router.push(`/write/${poem.id}`);
    },
  });
}
