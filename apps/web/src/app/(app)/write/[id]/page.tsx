import type { Metadata } from "next";
import { Suspense } from "react";
import { PoemEditorRoute } from "@/components/poems/poem-editor";

export const metadata: Metadata = { title: "Writing Studio" };

export default function Page() {
  return (
    <Suspense fallback={<p className="text-muted">Opening poem…</p>}>
      <PoemEditorRoute />
    </Suspense>
  );
}
