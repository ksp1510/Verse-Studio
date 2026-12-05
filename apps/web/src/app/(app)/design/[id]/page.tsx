import type { Metadata } from "next";
import { Suspense } from "react";
import { DesignEditorRoute } from "@/components/design/design-editor";

export const metadata: Metadata = { title: "Design Studio" };

export default function Page() {
  return (
    <Suspense fallback={<p className="text-muted">Opening design…</p>}>
      <DesignEditorRoute />
    </Suspense>
  );
}
