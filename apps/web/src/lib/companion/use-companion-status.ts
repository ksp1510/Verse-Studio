"use client";

import { useQuery } from "@tanstack/react-query";
import { NEEDS_CONNECTION, useOnline } from "@/lib/offline/provider";
import { companionKeys, getCompanionSettings } from "./api";

/** Whether the companion can take a message now, and if not, why (for the message box). */
export function useCompanionStatus(): { ready: boolean; reason?: string } {
  const online = useOnline();
  const settings = useQuery({
    queryKey: companionKeys.settings(),
    queryFn: getCompanionSettings,
    enabled: online,
    staleTime: 60_000,
  });
  if (!online) return { ready: false, reason: `${NEEDS_CONNECTION}: the companion works online only.` };
  if (settings.data && !settings.data.available) {
    return { ready: false, reason: "The companion isn't set up on this server yet (it needs an OpenAI key)." };
  }
  if (settings.data && !settings.data.enabled) {
    return { ready: false, reason: "The companion is switched off." };
  }
  return { ready: true };
}
