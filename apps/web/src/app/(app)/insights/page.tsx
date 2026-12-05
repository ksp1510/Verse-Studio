import type { Metadata } from "next";
import { InsightsPage } from "@/components/insights/insights-page";

export const metadata: Metadata = { title: "Creative Insights" };

export default function Page() {
  return <InsightsPage />;
}
