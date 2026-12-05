import type { Metadata } from "next";
import { Suspense } from "react";
import { ConversationRoute } from "@/components/companion/conversation-view";

export const metadata: Metadata = { title: "Conversation" };

export default function Page() {
  return (
    <Suspense fallback={<p className="text-muted">Opening conversation…</p>}>
      <ConversationRoute />
    </Suspense>
  );
}
