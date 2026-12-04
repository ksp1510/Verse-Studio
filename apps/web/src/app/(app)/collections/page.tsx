import type { Metadata } from "next";
import { PlannedScreen } from "@/components/planned-screen";

export const metadata: Metadata = { title: "Collections" };

export default function Page() {
  return <PlannedScreen href="/collections" />;
}
