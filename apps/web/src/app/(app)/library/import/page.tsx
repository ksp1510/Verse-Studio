import type { Metadata } from "next";
import { DiaroImport } from "@/components/imports/diaro-import";

export const metadata: Metadata = { title: "Import from Diaro" };

export default function Page() {
  return <DiaroImport />;
}
