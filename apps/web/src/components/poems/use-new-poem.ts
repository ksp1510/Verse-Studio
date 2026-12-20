"use client";

import { useMutation } from "@tanstack/react-query";
import { useRouter } from "next/navigation";
import { useStudio } from "@/lib/offline/studio";
import type { PoemKind } from "@/lib/poems/api";

/** Creates an empty poem, or story, letter or essay (in this browser first, so it works offline) and opens it. */
export function useNewPoem() {
  const router = useRouter();
  const studio = useStudio();
  return useMutation({
    mutationFn: async (kind: PoemKind | void) => {
      if (!studio) throw new Error("Still opening");
      return studio.createPoem(kind && kind !== "POEM" ? { kind } : {});
    },
    onSuccess: (poem) => router.push(`/write/${poem.id}`),
  });
}
