import type { Metadata } from "next";
import { ConversationsList } from "@/components/companion/conversations-list";

export const metadata: Metadata = { title: "Conversations" };

export default function Page() {
  return <ConversationsList />;
}
