import type { Metadata } from "next";
import { Suspense } from "react";
import { PrintPoem } from "@/components/poems/print-poem";

export const metadata: Metadata = { title: "Print" };

/** Outside the (app) group on purpose: no sidebar on paper. */
export default function Page() {
  return (
    <Suspense fallback={<p className="p-8 text-muted">Opening poem…</p>}>
      <PrintPoem />
    </Suspense>
  );
}
