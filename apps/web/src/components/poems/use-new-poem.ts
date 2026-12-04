"use client";

import { useMutation } from "@tanstack/react-query";
import { useRouter } from "next/navigation";
import { useStudio } from "@/lib/offline/studio";

/** Creates an empty poem (in this browser first, so it works offline) and opens it. */
export function useNewPoem() {
  const router = useRouter();
  const studio = useStudio();
  return useMutation({
    mutationFn: async () => {
      if (!studio) throw new Error("Still opening");
      return studio.createPoem();
    },
    onSuccess: (poem) => router.push(`/write/${poem.id}`),
  });
}
