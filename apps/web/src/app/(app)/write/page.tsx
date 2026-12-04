import type { Metadata } from "next";
import { WriteHome } from "@/components/poems/write-home";

export const metadata: Metadata = { title: "Writing Studio" };

export default function Page() {
  return <WriteHome />;
}
