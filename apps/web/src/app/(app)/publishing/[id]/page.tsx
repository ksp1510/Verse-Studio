import type { Metadata } from "next";
import { Suspense } from "react";
import { PostEditorRoute } from "@/components/publishing/post-editor";

export const metadata: Metadata = { title: "Publishing Manager" };

export default function Page() {
  return (
    <Suspense fallback={<p className="text-muted">Opening post…</p>}>
      <PostEditorRoute />
    </Suspense>
  );
}
