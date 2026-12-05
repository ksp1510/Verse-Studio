import type { Metadata } from "next";
import { CompanionHome } from "@/components/companion/companion-home";

export const metadata: Metadata = { title: "Companion" };

export default function Page() {
  return <CompanionHome />;
}
