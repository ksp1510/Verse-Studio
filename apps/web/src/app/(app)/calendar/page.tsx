import type { Metadata } from "next";
import { PlannedScreen } from "@/components/planned-screen";

export const metadata: Metadata = { title: "Content Calendar" };

export default function Page() {
  return <PlannedScreen href="/calendar" />;
}
