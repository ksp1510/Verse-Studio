import type { Metadata } from "next";
import { Suspense } from "react";
import { PrintManuscript } from "@/components/collections/print-manuscript";

export const metadata: Metadata = { title: "Manuscript" };

/** Outside the (app) group on purpose: no sidebar on paper. */
export default function Page() {
  return (
    <Suspense fallback={<p className="p-8 text-muted">Opening manuscript…</p>}>
      <PrintManuscript />
    </Suspense>
  );
}
