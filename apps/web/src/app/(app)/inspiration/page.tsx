import type { Metadata } from "next";
import { InspirationPage } from "@/components/literary/inspiration-page";

export const metadata: Metadata = { title: "Inspiration" };

export default function Page() {
  return <InspirationPage />;
}
