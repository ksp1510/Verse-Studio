import type { Metadata } from "next";
import { AppearanceSettings } from "@/components/settings/appearance-settings";
import { CompanionSettings } from "@/components/settings/companion-settings";

export const metadata: Metadata = { title: "Preferences" };

export default function Page() {
  return (
    <section className="mx-auto max-w-3xl">
      <h1 className="font-serif text-3xl">Preferences</h1>
      <div className="mt-8 space-y-12">
        <CompanionSettings />
        <AppearanceSettings />
      </div>
    </section>
  );
}
