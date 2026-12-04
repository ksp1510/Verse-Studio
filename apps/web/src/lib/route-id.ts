"use client";

import { usePathname } from "next/navigation";

/**
 * The item id in the address (/write/<id>, /collections/<id>). Read from the
 * address rather than the route params: offline, the service worker answers
 * every poem with the same saved page, whose params may name another poem.
 */
export function useRouteId(): string {
  const last = usePathname().split("/").filter(Boolean).pop() ?? "";
  return decodeURIComponent(last);
}
