import type { Metadata } from "next";
import { PublishingHome } from "@/components/publishing/publishing-home";

export const metadata: Metadata = { title: "Publishing Manager" };

export default function Page() {
  return <PublishingHome />;
}
