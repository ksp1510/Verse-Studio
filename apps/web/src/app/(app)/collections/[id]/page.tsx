import type { Metadata } from "next";
import { Suspense } from "react";
import { CollectionEditorRoute } from "@/components/collections/collection-editor";

export const metadata: Metadata = { title: "Collection" };

export default function Page() {
  return (
    <Suspense fallback={<p className="text-muted">Opening collection…</p>}>
      <CollectionEditorRoute />
    </Suspense>
  );
}
