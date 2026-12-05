"use client";

import { useEffect } from "react";

/** Names the browser tab after what's open ("Monsoon · Verse Studio"), as it's renamed too. */
export function useDocumentTitle(title: string) {
  useEffect(() => {
    document.title = `${title} · Verse Studio`;
  }, [title]);
}
