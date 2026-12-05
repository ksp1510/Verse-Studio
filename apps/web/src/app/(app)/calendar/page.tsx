import type { Metadata } from "next";
import { ContentCalendar } from "@/components/publishing/content-calendar";

export const metadata: Metadata = { title: "Content Calendar" };

export default function Page() {
  return <ContentCalendar />;
}
