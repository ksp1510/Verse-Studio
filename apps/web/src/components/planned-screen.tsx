import { findNavItem } from "@/lib/navigation";

/** Placeholder for screens that later roadmap phases deliver. */
export function PlannedScreen({ href }: { href: string }) {
  const item = findNavItem(href);
  if (!item) return null;
  return (
    <section className="max-w-2xl">
      <h1 className="font-serif text-3xl">{item.label}</h1>
      <p className="mt-2 text-muted">{item.description}</p>
      <p className="mt-6 inline-block rounded-full border border-border px-3 py-1 text-xs text-muted">
        Arrives in phase {item.phase}
      </p>
    </section>
  );
}
