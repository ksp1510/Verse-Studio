"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { type FormEvent, useState } from "react";
import { designFailureMessage, designKeys, getBrand, listDesigns, saveBrand } from "@/lib/design/api";
import { designContent } from "@/lib/design/content";
import {
  type Brand,
  type Design,
  FONTS,
  type FontFamily,
  FORMATS,
  isColor,
  TEMPLATE_IDS,
  TEMPLATES,
} from "@/lib/design/model";
import { NEEDS_CONNECTION, useOnline } from "@/lib/offline/provider";
import { useStudio } from "@/lib/offline/studio";
import { poemKeys } from "@/lib/poems/api";
import { displayTitle } from "@/lib/poems/format";
import { useNewDesign } from "@/lib/design/use-new-design";
import { DesignCanvas } from "./design-canvas";

/** The Design Studio: designs, a new one from a poem, and the brand kit. */
export function DesignHome() {
  const online = useOnline();
  const designs = useQuery({ queryKey: designKeys.list(), queryFn: () => listDesigns(), enabled: online });
  const brand = useQuery({ queryKey: designKeys.brand(), queryFn: getBrand, enabled: online });

  return (
    <section className="mx-auto max-w-5xl">
      <h1 className="font-serif text-3xl">Design Studio</h1>
      <p className="mt-2 text-muted">
        Turn a poem into an image to share: set in fonts that have English, Gujarati and Hindi, in your own colours and
        signature.
      </p>
      {!online && <p className="mt-6 text-sm text-muted">{NEEDS_CONNECTION}: designs are kept on the server.</p>}

      {online && (
        <>
          <NewDesign />
          <section aria-labelledby="designs-heading" className="mt-10">
            <h2 id="designs-heading" className="font-serif text-xl">
              Your designs
            </h2>
            {designs.isError && <p className="mt-2 text-sm text-danger">{designFailureMessage(designs.error)}</p>}
            {designs.data?.length === 0 && (
              <p className="mt-2 text-sm text-muted">None yet. Start one above, or from a poem&apos;s editor with &ldquo;Design an image&rdquo;.</p>
            )}
            {designs.data && designs.data.length > 0 && (
              <ul className="mt-4 grid grid-cols-2 gap-4 sm:grid-cols-3 lg:grid-cols-4">
                {designs.data.map((d) => (
                  <DesignCard key={d.id} design={d} brand={brand.data} />
                ))}
              </ul>
            )}
          </section>
          {brand.data && <BrandKit key={JSON.stringify(brand.data)} brand={brand.data} />}
        </>
      )}
    </section>
  );
}

function DesignCard({ design, brand }: { design: Design; brand?: Brand }) {
  const studio = useStudio();
  const poem = useQuery({
    queryKey: poemKeys.detail(design.poemId),
    queryFn: () => studio!.getPoem(design.poemId),
    enabled: Boolean(studio),
  });
  return (
    <li>
      <Link href={`/design/${design.id}`} className="group block">
        <div className="flex aspect-square items-center justify-center rounded-md bg-border/30 p-2">
          {poem.data ? (
            <DesignCanvas
              content={designContent(design, poem.data, brand)}
              label={`Preview of ${design.name}`}
              scale={0.3}
              className="max-h-full max-w-full w-auto!"
            />
          ) : (
            <span className="text-xs text-muted">{poem.isError ? "Poem not on this device" : "…"}</span>
          )}
        </div>
        <p className="mt-2 truncate text-sm font-medium group-hover:underline">{design.name}</p>
        <p className="truncate text-xs text-muted">
          {FORMATS[design.format].label} · {displayTitle(poem.data?.title ?? "")}
        </p>
      </Link>
    </li>
  );
}

function NewDesign() {
  const studio = useStudio();
  const [open, setOpen] = useState(false);
  const [q, setQ] = useState("");
  const newDesign = useNewDesign();
  const params = { q, sort: "updated", size: 8 } as const;
  const poems = useQuery({
    queryKey: poemKeys.list(params),
    queryFn: () => studio!.listPoems(params),
    enabled: Boolean(studio) && open,
  });

  if (!open) {
    return (
      <button
        type="button"
        onClick={() => setOpen(true)}
        className="mt-6 rounded-md bg-accent px-4 py-2 font-medium text-accent-foreground"
      >
        New design
      </button>
    );
  }
  return (
    <div className="mt-6 max-w-xl rounded-lg border border-border bg-surface p-4">
      <div className="flex items-center justify-between">
        <h2 className="font-medium">Choose a poem</h2>
        <button type="button" onClick={() => setOpen(false)} className="text-sm text-muted hover:underline">
          Cancel
        </button>
      </div>
      <input
        aria-label="Find a poem"
        placeholder="Find a poem…"
        value={q}
        autoFocus
        onChange={(e) => setQ(e.target.value)}
        className="mt-3 w-full rounded-md border border-border bg-background px-2 py-1.5 text-sm"
      />
      <ul className="mt-3 divide-y divide-border" aria-label="Poems">
        {poems.data?.items.map((p) => (
          <li key={p.id}>
            <button
              type="button"
              disabled={newDesign.isPending || !studio}
              onClick={() => studio && newDesign.mutate({ studio, poemId: p.id })}
              className="w-full py-2 text-left text-sm hover:underline disabled:opacity-50"
            >
              <span className="font-serif" dir="auto">
                {displayTitle(p.title)}
              </span>
              <span className="ml-2 text-xs text-muted" dir="auto">
                {p.excerpt.split("\n")[0]}
              </span>
            </button>
          </li>
        ))}
      </ul>
      {poems.data?.items.length === 0 && <p className="mt-2 text-sm text-muted">No poems match.</p>}
      {newDesign.isError && <p className="mt-2 text-sm text-danger">{designFailureMessage(newDesign.error)}</p>}
    </div>
  );
}

/** Signature, colours, default font and template (PRD DES-08). */
function BrandKit({ brand }: { brand: Brand }) {
  const queryClient = useQueryClient();
  const [draft, setDraft] = useState<Brand>(brand);
  const [color, setColor] = useState("#7a3e2b");
  const save = useMutation({
    mutationFn: () => saveBrand({ ...draft, signature: draft.signature.trim() }),
    onSuccess: (saved) => queryClient.setQueryData(designKeys.brand(), saved),
  });
  const changed = JSON.stringify(draft) !== JSON.stringify(brand);

  function submit(event: FormEvent) {
    event.preventDefault();
    save.mutate();
  }

  return (
    <section id="brand" aria-labelledby="brand-heading" className="mt-12 max-w-xl border-t border-border pt-6">
      <h2 id="brand-heading" className="font-serif text-xl">
        Brand kit
      </h2>
      <p className="mt-1 text-sm text-muted">Your signature and colours, offered in every design.</p>
      <form onSubmit={submit} className="mt-4 space-y-4 text-sm">
        <label className="block">
          <span className="block font-medium">Signature</span>
          <input
            value={draft.signature}
            maxLength={60}
            placeholder="— your name or @handle"
            dir="auto"
            onChange={(e) => setDraft({ ...draft, signature: e.target.value })}
            className="mt-1 w-full rounded-md border border-border bg-background px-2 py-1.5"
          />
        </label>
        <div>
          <span className="block font-medium">Colours</span>
          <ul className="mt-2 flex flex-wrap items-center gap-2" aria-label="Brand colours">
            {draft.palette.map((c) => (
              <li key={c} className="flex items-center gap-1 rounded-full border border-border py-0.5 pl-0.5 pr-2">
                <span className="h-5 w-5 rounded-full border border-border" style={{ background: c }} aria-hidden />
                <span className="font-mono text-xs">{c}</span>
                <button
                  type="button"
                  aria-label={`Remove ${c}`}
                  onClick={() => setDraft({ ...draft, palette: draft.palette.filter((x) => x !== c) })}
                  className="text-muted hover:text-foreground"
                >
                  ×
                </button>
              </li>
            ))}
            {draft.palette.length < 6 && (
              <li className="flex items-center gap-2">
                <input
                  type="color"
                  aria-label="New colour"
                  value={color}
                  onChange={(e) => setColor(e.target.value.toLowerCase())}
                  className="h-7 w-9 cursor-pointer rounded border border-border bg-transparent"
                />
                <button
                  type="button"
                  disabled={!isColor(color) || draft.palette.includes(color)}
                  onClick={() => setDraft({ ...draft, palette: [...draft.palette, color] })}
                  className="rounded-md border border-border px-2 py-1 disabled:opacity-50"
                >
                  Add colour
                </button>
              </li>
            )}
          </ul>
        </div>
        <div className="grid grid-cols-2 gap-3">
          <label className="block">
            <span className="block font-medium">Font for new designs</span>
            <select
              value={draft.font}
              onChange={(e) => setDraft({ ...draft, font: e.target.value as FontFamily })}
              className="mt-1 w-full rounded-md border border-border bg-background px-2 py-1.5"
            >
              {(Object.keys(FONTS) as FontFamily[]).map((f) => (
                <option key={f} value={f}>
                  {FONTS[f]}
                </option>
              ))}
            </select>
          </label>
          <label className="block">
            <span className="block font-medium">Template for new designs</span>
            <select
              value={draft.template}
              onChange={(e) => setDraft({ ...draft, template: e.target.value })}
              className="mt-1 w-full rounded-md border border-border bg-background px-2 py-1.5"
            >
              {TEMPLATE_IDS.map((t) => (
                <option key={t} value={t}>
                  {TEMPLATES[t].label}
                </option>
              ))}
            </select>
          </label>
        </div>
        <div className="flex items-center gap-3">
          <button
            type="submit"
            disabled={!changed || save.isPending}
            className="rounded-md bg-accent px-3 py-1.5 font-medium text-accent-foreground disabled:opacity-50"
          >
            Save brand kit
          </button>
          {save.isSuccess && !changed && <span className="text-muted">Saved.</span>}
          {save.isError && <span className="text-danger">{designFailureMessage(save.error)}</span>}
        </div>
      </form>
    </section>
  );
}
