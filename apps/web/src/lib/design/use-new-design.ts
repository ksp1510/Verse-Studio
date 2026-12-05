"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useRouter } from "next/navigation";
import type { Studio } from "@/lib/offline/studio";
import { createDesign, designKeys, getBrand } from "./api";
import { templateStyle } from "./model";

/** Starts a design of a poem, styled from the brand kit, and opens it (PRD DES-01). */
export function useNewDesign() {
  const router = useRouter();
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({ studio, poemId }: { studio: Studio; poemId: string }) => {
      const serverId = await studio.onServer(poemId);
      const brand = await queryClient.fetchQuery({ queryKey: designKeys.brand(), queryFn: getBrand });
      return createDesign({ poemId: serverId, template: brand.template, style: templateStyle(brand.template, brand.font) });
    },
    onSuccess: (design) => {
      void queryClient.invalidateQueries({ queryKey: [...designKeys.all, "list"] });
      router.push(`/design/${design.id}`);
    },
  });
}
