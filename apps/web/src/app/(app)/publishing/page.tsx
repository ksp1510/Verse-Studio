import type { Metadata } from "next";
import { PlannedScreen } from "@/components/planned-screen";

export const metadata: Metadata = { title: "Publishing Manager" };

export default function Page() {
  return <PlannedScreen href="/publishing" />;
}
