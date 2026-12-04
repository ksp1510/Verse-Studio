import type { Metadata } from "next";
import { PlannedScreen } from "@/components/planned-screen";

export const metadata: Metadata = { title: "Creative Insights" };

export default function Page() {
  return <PlannedScreen href="/insights" />;
}
