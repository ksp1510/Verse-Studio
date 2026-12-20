"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { useParams, useRouter } from "next/navigation";
import { type ReactNode, useEffect, useRef, useState } from "react";
import { ApiError } from "@/lib/api/client";
import {
  deleteDesign,
  type DesignChanges,
  designFailureMessage,
  designKeys,
  duplicateDesign,
  getBrand,
  getDesign,
  updateDesign,
} from "@/lib/design/api";
import { designContent, pngName } from "@/lib/design/content";
import type { Layout } from "@/lib/design/layout";
import {
  type BackgroundImage,
  type Brand,
  type Design,
  type DesignStyle,
  FONTS,
  type FontFamily,
  FORMATS,
  type Format,
  isColor,
  MIN_CONTRAST,
  pictureContrast,
  TEMPLATE_IDS,
  TEMPLATES,
  templateStyle,
  textContrast,
} from "@/lib/design/model";
import { NEEDS_CONNECTION, useOnline } from "@/lib/offline/provider";
import { useStudio } from "@/lib/offline/studio";
import { poemKeys } from "@/lib/poems/api";
import { displayTitle } from "@/lib/poems/format";
import { useNewPost } from "@/lib/publishing/use-new-post";
import { useDocumentTitle } from "@/lib/use-document-title";
import { designPngs } from "./design-canvas";
import { DesignSlides } from "./design-slides";
import { BackgroundPicture } from "./background-picture";
import { SuggestDesign } from "./suggest-design";

const SAVE_DELAY = 700;

export function DesignEditorRoute() {
  const params = useParams<{ id: string }>();
  const id = decodeURIComponent(params.id);
  const online = useOnline();
  const [generation, setGeneration] = useState(0);
  const [notice, setNotice] = useState<string | null>(null);
  const design = useQuery({ queryKey: designKeys.detail(id), queryFn: () => getDesign(id), enabled: online, staleTime: Infinity });

  if (!online && !design.data) {
    return <p className="text-muted">{NEEDS_CONNECTION}: designs are kept on the server.</p>;
  }
  if (design.isPending) return <p className="text-muted" role="status">Opening design…</p>;
  if (design.isError) {
    return (
      <div role="alert" className="space-y-3">
        <p>{designFailureMessage(design.error)}</p>
        <Link href="/design" className="text-sm underline-offset-2 hover:underline">
          Back to the Design Studio
        </Link>
      </div>
    );
  }
  return (
    <>
      {notice && (
        <p role="status" className="mb-4 rounded-lg border border-border bg-surface p-3 text-sm">
          {notice}
        </p>
      )}
      <DesignEditor
        key={`${design.data.id}-${generation}`}
        initial={design.data}
        onReload={async (message) => {
          await design.refetch();
          setNotice(message);
          setGeneration((g) => g + 1);
        }}
      />
    </>
  );
}

function changesOf(design: Design): DesignChanges {
  return {
    name: design.name,
    format: design.format,
    template: design.template,
    style: design.style,
    lines: design.lines,
    carousel: design.carousel ?? false,
  };
}

function DesignEditor({ initial, onReload }: { initial: Design; onReload: (notice: string) => Promise<void> }) {
  const router = useRouter();
  const online = useOnline();
  const studio = useStudio();
  const queryClient = useQueryClient();
  const [draft, setDraft] = useState<DesignChanges>(() => changesOf(initial));
  const [picture, setPicture] = useState<BackgroundImage | null>(initial.backgroundImage ?? null);
  const [status, setStatus] = useState<"saved" | "pending" | "saving" | "error">("saved");
  const [layout, setLayout] = useState<Layout | null>(null);
  const [actionError, setActionError] = useState<unknown>(null);
  const revision = useRef(initial.revision);
  const latest = useRef(draft);
  const dirty = useRef(false);
  useDocumentTitle(draft.name);
  const newPost = useNewPost();

  const poem = useQuery({
    queryKey: poemKeys.detail(initial.poemId),
    queryFn: () => studio!.getPoem(initial.poemId),
    enabled: Boolean(studio),
  });
  const brand = useQuery({ queryKey: designKeys.brand(), queryFn: getBrand, enabled: online });

  async function save() {
    if (!dirty.current) return;
    dirty.current = false;
    setStatus("saving");
    try {
      const saved = await updateDesign(initial.id, latest.current, revision.current);
      revision.current = saved.revision;
      queryClient.setQueryData(designKeys.detail(initial.id), saved);
      void queryClient.invalidateQueries({ queryKey: [...designKeys.all, "list"] });
      setStatus(dirty.current ? "pending" : "saved");
    } catch (error) {
      if (error instanceof ApiError && error.code === "REVISION_CONFLICT") {
        await onReload("This design was changed in another tab or on another device. This is the latest version.");
        return;
      }
      dirty.current = true;
      setStatus("error");
    }
  }

  // Autosave a moment after the last change; and on leaving the page.
  useEffect(() => {
    if (!dirty.current) return;
    const timer = setTimeout(() => void save(), SAVE_DELAY);
    return () => clearTimeout(timer);
    // save reads refs only
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [draft]);
  useEffect(
    () => () => {
      if (dirty.current) void updateDesign(initial.id, latest.current, revision.current).catch(() => {});
    },
    [initial.id],
  );

  function change(patch: Partial<DesignChanges>) {
    setDraft((current) => {
      const next = { ...current, ...patch };
      latest.current = next;
      return next;
    });
    dirty.current = true;
    setStatus("pending");
  }
  const changeStyle = (patch: Partial<DesignStyle>) => change({ style: { ...draft.style, ...patch } });

  const content = designContent({ ...draft, backgroundImage: picture }, poem.data, brand.data);
  const lineList = (poem.data?.body ?? "").replace(/\r\n?/g, "\n").split("\n");
  const contrastRatio = picture ? pictureContrast(draft.style.textColor, picture) : textContrast(draft.style);

  /** A background change made on the server: take its revision, picture and readable colours. */
  function backgroundChanged(saved: Design) {
    revision.current = saved.revision;
    setPicture(saved.backgroundImage ?? null);
    setDraft((current) => {
      const next = { ...current, style: { ...current.style, textColor: saved.style.textColor, accentColor: saved.style.accentColor } };
      latest.current = next;
      return next;
    });
    queryClient.setQueryData(designKeys.detail(initial.id), saved);
    void queryClient.invalidateQueries({ queryKey: [...designKeys.all, "list"] });
  }

  const remove = useMutation({
    mutationFn: () => deleteDesign(initial.id),
    onSuccess: () => {
      dirty.current = false;
      void queryClient.invalidateQueries({ queryKey: [...designKeys.all, "list"] });
      router.push("/design");
    },
    onError: setActionError,
  });
  const duplicate = useMutation({
    mutationFn: async () => {
      await save();
      return duplicateDesign(initial.id);
    },
    onSuccess: (copy) => {
      void queryClient.invalidateQueries({ queryKey: [...designKeys.all, "list"] });
      router.push(`/design/${copy.id}`);
    },
    onError: setActionError,
  });
  const download = useMutation({
    mutationFn: () => designPngs(content),
    onSuccess: (blobs) => {
      blobs.forEach((blob, i) => {
        const url = URL.createObjectURL(blob);
        const a = document.createElement("a");
        a.href = url;
        a.download = pngName(draft.name, blobs.length > 1 ? i : undefined);
        document.body.append(a);
        a.click();
        a.remove();
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
      });
    },
    onError: setActionError,
  });
  const shownError = actionError ?? (newPost.isError ? newPost.error : null);

  const statusText = { saved: "Saved", pending: "Unsaved changes", saving: "Saving…", error: "Couldn't save. Retrying when you change something." }[status];

  return (
    <div className="grid gap-8 lg:grid-cols-[minmax(0,1fr)_22rem]">
      <div className="min-w-0">
        <div className="mb-4 flex flex-wrap items-center justify-between gap-3 text-sm">
          <Link href="/design" className="text-muted hover:underline">
            ← Design Studio
          </Link>
          <span role="status" aria-live="polite" className={status === "error" ? "text-danger" : "text-muted"}>
            {statusText}
          </span>
        </div>
        <div className="mx-auto max-w-xl lg:sticky lg:top-8">
          {poem.data ? (
            <DesignSlides
              content={content}
              label={`${draft.name}: ${content.lines.join(" / ")}`}
              onLayout={setLayout}
            />
          ) : (
            <p className="text-muted" role={poem.isError ? "alert" : "status"}>
              {poem.isError
                ? "This design's poem isn't on this device, or was deleted. Open it from the library when you're online."
                : "Opening the poem…"}
            </p>
          )}
          {layout?.overflow && (
            <p role="alert" className="mt-3 text-sm text-danger">
              The text doesn&apos;t fit, even at the smallest size: choose fewer lines, a smaller text size or a taller format
              {draft.carousel ? "" : ", or make it a carousel"}.
            </p>
          )}
          {layout && !layout.overflow && layout.wrapped && (
            <p className="mt-3 text-sm text-muted">Some long lines wrap. Make the text smaller to keep them whole.</p>
          )}
          <div className="mt-4 flex flex-wrap items-start gap-2">
            <button
              type="button"
              disabled={!poem.data || download.isPending}
              onClick={() => download.mutate()}
              className="rounded-md bg-accent px-4 py-2 font-medium text-accent-foreground disabled:opacity-50"
            >
              {download.isPending ? "Preparing…" : draft.carousel ? "Download slides" : "Download PNG"}
            </button>
            <button
              type="button"
              disabled={!online || !studio || newPost.isPending}
              onClick={async () => {
                await save();
                if (studio) newPost.mutate({ studio, poemId: initial.poemId, designId: initial.id });
              }}
              className="rounded-md border border-border px-4 py-2 hover:bg-border/40 disabled:opacity-50"
            >
              {newPost.isPending ? "Starting a post…" : "Plan a post"}
            </button>
            {poem.data && (
              <SuggestDesign
                poemId={initial.poemId}
                aiExcluded={Boolean(poem.data.aiExcluded)}
                onSuggestion={(s) =>
                  change({
                    template: s.template,
                    lines: s.lines,
                    style: { ...templateStyle(s.template, s.font), background: s.background, textColor: s.textColor, accentColor: s.accentColor },
                  })
                }
              />
            )}
          </div>
          {shownError !== null && (
            <p role="alert" className="mt-2 text-sm text-danger">
              {designFailureMessage(shownError)}
            </p>
          )}
          <p className="mt-3 text-xs text-muted">
            {FORMATS[draft.format].hint}. Poem:{" "}
            <Link href={`/write/${initial.poemId}`} className="underline-offset-2 hover:underline">
              {displayTitle(poem.data?.title ?? "")}
            </Link>
          </p>
        </div>
      </div>

      <form className="space-y-6 text-sm" onSubmit={(e) => e.preventDefault()} aria-label="Design controls">
        <Field label="Name">
          <input
            aria-label="Name"
            value={draft.name}
            maxLength={100}
            onChange={(e) => change({ name: e.target.value })}
            onBlur={() => !draft.name.trim() && change({ name: "Untitled design" })}
            className="w-full rounded-md border border-border bg-background px-2 py-1.5"
          />
        </Field>

        <Field label="Format">
          <div role="radiogroup" aria-label="Format" className="grid grid-cols-2 gap-2">
            {(Object.keys(FORMATS) as Format[]).map((f) => (
              <Choice key={f} checked={draft.format === f} onClick={() => change({ format: f })} title={FORMATS[f].hint}>
                {FORMATS[f].label}
              </Choice>
            ))}
          </div>
          <label className="flex items-start gap-2" title="Instagram shows up to 20 images in one post, swiped through">
            <input
              type="checkbox"
              checked={Boolean(draft.carousel)}
              onChange={(e) => change({ carousel: e.target.checked })}
              className="mt-1"
            />
            <span>
              Carousel: spread the text over several slides
              <span className="block text-xs text-muted">
                For long poems and prose. Stanzas and paragraphs stay together where they fit; the title is on the first slide
                and each slide is numbered.
              </span>
            </span>
          </label>
        </Field>

        <Field label="Template">
          <div className="grid grid-cols-3 gap-2" aria-label="Templates" role="group">
            {TEMPLATE_IDS.map((t) => (
              <button
                key={t}
                type="button"
                aria-pressed={draft.template === t}
                onClick={() => change({ template: t, style: templateStyle(t) })}
                className="overflow-hidden rounded-md border border-border text-xs aria-pressed:border-accent aria-pressed:ring-2 aria-pressed:ring-accent/40"
              >
                <span
                  aria-hidden
                  className="block h-8"
                  style={{
                    background:
                      TEMPLATES[t].style.background.length > 1
                        ? `linear-gradient(${TEMPLATES[t].style.background.join(", ")})`
                        : TEMPLATES[t].style.background[0],
                    borderBottom: `3px solid ${TEMPLATES[t].style.accentColor}`,
                  }}
                />
                <span className="block py-1">{TEMPLATES[t].label}</span>
              </button>
            ))}
          </div>
        </Field>

        <Field label="Text">
          <div className="grid grid-cols-2 gap-2">
            <select
              aria-label="Font"
              value={draft.style.font}
              onChange={(e) => changeStyle({ font: e.target.value as FontFamily })}
              className="rounded-md border border-border bg-background px-2 py-1.5"
            >
              {(Object.keys(FONTS) as FontFamily[]).map((f) => (
                <option key={f} value={f}>
                  {FONTS[f]}
                </option>
              ))}
            </select>
            <div role="radiogroup" aria-label="Alignment" className="grid grid-cols-2 gap-1">
              <Choice checked={draft.style.align === "LEFT"} onClick={() => changeStyle({ align: "LEFT" })}>
                Left
              </Choice>
              <Choice checked={draft.style.align === "CENTER"} onClick={() => changeStyle({ align: "CENTER" })}>
                Centre
              </Choice>
            </div>
          </div>
          <Slider label="Text size" min={0.6} max={1.6} value={draft.style.textScale} onChange={(v) => changeStyle({ textScale: v })} />
          <Slider label="Line spacing" min={1.1} max={2.2} value={draft.style.lineHeight} onChange={(v) => changeStyle({ lineHeight: v })} />
        </Field>

        <Field label="Background picture">
          <BackgroundPicture
            designId={initial.id}
            image={picture}
            aiExcluded={Boolean(poem.data?.aiExcluded)}
            prepare={save}
            onChanged={backgroundChanged}
          />
        </Field>

        <Field label="Colours">
          <ColorRow
            label="Background"
            value={draft.style.background[0]}
            palette={brand.data?.palette}
            onChange={(c) => changeStyle({ background: [c, ...draft.style.background.slice(1)] })}
          />
          <label className="flex items-center gap-2">
            <input
              type="checkbox"
              checked={draft.style.background.length > 1}
              onChange={(e) =>
                changeStyle({ background: e.target.checked ? [draft.style.background[0], draft.style.accentColor] : [draft.style.background[0]] })
              }
            />
            Gradient
          </label>
          {draft.style.background.length > 1 && (
            <ColorRow
              label="Gradient end"
              value={draft.style.background[1]}
              palette={brand.data?.palette}
              onChange={(c) => changeStyle({ background: [draft.style.background[0], c] })}
            />
          )}
          <ColorRow label="Text colour" value={draft.style.textColor} palette={brand.data?.palette} onChange={(c) => changeStyle({ textColor: c })} />
          <ColorRow label="Accent colour" value={draft.style.accentColor} palette={brand.data?.palette} onChange={(c) => changeStyle({ accentColor: c })} />
          {contrastRatio < MIN_CONTRAST && (
            <p role="alert" className="text-warning">
              The text may be hard to read on this background (contrast {contrastRatio.toFixed(1)} : 1; aim for {MIN_CONTRAST} : 1 or
              more{picture ? "; raise the shade over the picture or change the text colour" : ""}).
            </p>
          )}
        </Field>

        <Field label="Extras">
          <select
            aria-label="Frame"
            value={draft.style.frame}
            onChange={(e) => changeStyle({ frame: e.target.value as DesignStyle["frame"] })}
            className="rounded-md border border-border bg-background px-2 py-1.5"
          >
            <option value="NONE">No frame</option>
            <option value="LINE">Line frame</option>
            <option value="DOUBLE">Double frame</option>
          </select>
          <label className="flex items-center gap-2">
            <input type="checkbox" checked={draft.style.showTitle} onChange={(e) => changeStyle({ showTitle: e.target.checked })} />
            Show the title
          </label>
          <label className="flex items-center gap-2">
            <input
              type="checkbox"
              checked={draft.style.showSignature}
              onChange={(e) => changeStyle({ showSignature: e.target.checked })}
            />
            Show the signature
          </label>
          {draft.style.showSignature && brand.data && !brand.data.signature.trim() && (
            <p className="text-muted">
              Add a signature in the <Link href="/design#brand" className="underline-offset-2 hover:underline">brand kit</Link>.
            </p>
          )}
        </Field>

        <Field label="Lines">
          <div role="radiogroup" aria-label="Which lines" className="grid grid-cols-2 gap-2">
            <Choice checked={draft.lines === null} onClick={() => change({ lines: null })}>
              Whole poem
            </Choice>
            <Choice
              checked={draft.lines !== null}
              onClick={() => draft.lines === null && change({ lines: lineList.flatMap((l, i) => (l.trim() ? [i] : [])) })}
            >
              Chosen lines
            </Choice>
          </div>
          {draft.lines !== null && (
            <ul className="max-h-72 space-y-1 overflow-y-auto rounded-md border border-border bg-surface p-2" aria-label="Poem lines">
              {lineList.map((line, i) =>
                line.trim() ? (
                  <li key={i}>
                    <label className="flex items-start gap-2">
                      <input
                        type="checkbox"
                        className="mt-1"
                        checked={draft.lines!.includes(i)}
                        onChange={(e) =>
                          change({ lines: e.target.checked ? [...draft.lines!, i].sort((a, b) => a - b) : draft.lines!.filter((n) => n !== i) })
                        }
                      />
                      <span dir="auto" className="font-serif">
                        {line}
                      </span>
                    </label>
                  </li>
                ) : (
                  <li key={i} aria-hidden className="h-2" />
                ),
              )}
            </ul>
          )}
        </Field>

        <div className="flex flex-wrap gap-3 border-t border-border pt-4">
          <button
            type="button"
            disabled={!online || duplicate.isPending}
            onClick={() => duplicate.mutate()}
            className="rounded-md border border-border px-3 py-1.5 hover:bg-border/40 disabled:opacity-50"
          >
            Duplicate
          </button>
          <button
            type="button"
            disabled={!online || remove.isPending}
            onClick={() => window.confirm(`Delete the design “${draft.name}”? The poem isn't affected.`) && remove.mutate()}
            className="rounded-md px-3 py-1.5 text-danger hover:underline disabled:opacity-50"
          >
            Delete design
          </button>
        </div>
      </form>
    </div>
  );
}

function Field({ label, children }: { label: string; children: ReactNode }) {
  return (
    <fieldset className="space-y-2">
      <legend className="mb-2 text-xs font-semibold uppercase tracking-wide text-muted">{label}</legend>
      {children}
    </fieldset>
  );
}

function Choice({ checked, onClick, title, children }: { checked: boolean; onClick: () => void; title?: string; children: ReactNode }) {
  return (
    <button
      type="button"
      role="radio"
      aria-checked={checked}
      title={title}
      onClick={onClick}
      className="rounded-md border border-border px-2 py-1.5 aria-checked:border-accent aria-checked:bg-accent/10"
    >
      {children}
    </button>
  );
}

function Slider({ label, min, max, value, onChange }: { label: string; min: number; max: number; value: number; onChange: (v: number) => void }) {
  return (
    <label className="block">
      <span className="flex justify-between">
        {label}
        <span className="text-muted">{Math.round(value * 100)}%</span>
      </span>
      <input
        type="range"
        min={min}
        max={max}
        step={0.05}
        value={value}
        onChange={(e) => onChange(Math.round(Number(e.target.value) * 100) / 100)}
        className="w-full accent-[var(--accent)]"
      />
    </label>
  );
}

function ColorRow({ label, value, palette, onChange }: { label: string; value: string; palette?: Brand["palette"]; onChange: (c: string) => void }) {
  return (
    <div className="flex flex-wrap items-center gap-2">
      <label className="flex items-center gap-2">
        <input type="color" aria-label={label} value={value} onChange={(e) => isColor(e.target.value) && onChange(e.target.value.toLowerCase())} className="h-8 w-10 cursor-pointer rounded border border-border bg-transparent" />
        <span className="w-28">{label}</span>
      </label>
      {palette?.map((c) => (
        <button
          key={c}
          type="button"
          aria-label={`Use ${c} for ${label.toLowerCase()}`}
          onClick={() => onChange(c)}
          className="h-6 w-6 rounded-full border border-border"
          style={{ background: c }}
        />
      ))}
    </div>
  );
}
