import type { Metadata } from "next";
import { DesignHome } from "@/components/design/design-home";

export const metadata: Metadata = { title: "Design Studio" };

export default function Page() {
  return <DesignHome />;
}
