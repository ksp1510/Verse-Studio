import type { Metadata } from "next";
import { Suspense } from "react";
import { LibraryView } from "@/components/poems/library-view";

export const metadata: Metadata = { title: "Poetry Library" };

export default function Page() {
  return (
    <Suspense fallback={<p className="text-muted">Loading poems…</p>}>
      <LibraryView />
    </Suspense>
  );
}
