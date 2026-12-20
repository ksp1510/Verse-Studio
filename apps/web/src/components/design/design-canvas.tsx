"use client";

import { useEffect, useRef } from "react";
import { ensureFonts, fontStack } from "@/lib/design/fonts";
import { type Layout, layoutDesign } from "@/lib/design/layout";
import { type DesignStyle, FORMATS, type Format, PictureUnavailableError } from "@/lib/design/model";
import { backgroundUrl } from "@/lib/design/api";
import { drawDesign, type Picture } from "@/lib/design/render";
import { slideSignature, splitSlides } from "@/lib/design/slides";

export interface DesignContent {
  format: Format;
  style: DesignStyle;
  /** Null when the title isn't shown. */
  title: string | null;
  lines: string[];
  /** Null when the signature isn't shown. */
  signature: string | null;
  /** A generated picture behind the text; null or missing for colours only. */
  picture?: { imageId: string; scrimColor: string; scrimOpacity: number } | null;
  /** Split the lines across carousel slides (see designSlides); each slide is drawn as one image. */
  carousel?: boolean;
  /** Prose (each line a paragraph): slides split by sentences rather than lines. */
  prose?: boolean;
}

export interface SlideSet {
  slides: DesignContent[];
  /** More text than Instagram's 20 images hold: the rest is left off. */
  truncated: boolean;
  /** Slides (0-based) whose text doesn't fit even at the smallest size. */
  overflowing: number[];
}

/** A design's images: itself, or for a carousel one image per slide, each with its page mark. */
export async function designSlides(content: DesignContent): Promise<SlideSet> {
  const single = { slides: [{ ...content, carousel: false }], truncated: false, overflowing: [] };
  if (!content.carousel) return single;
  const ctx = document.createElement("canvas").getContext("2d");
  if (!ctx) return single;
  await ensureFonts(content.style.font, [content.title ?? "", ...content.lines, content.signature ?? "", "0123456789/·"]);
  const { width, height } = FORMATS[content.format];
  const measure = (text: string, font: string) => {
    ctx.font = font;
    return ctx.measureText(text).width;
  };
  const stack = fontStack(content.style.font);
  const { slides, truncated } = splitSlides({
    width,
    height,
    style: content.style,
    title: content.title,
    lines: content.lines,
    signature: content.signature,
    fontStack: stack,
    measure,
    prose: Boolean(content.prose),
  });
  if (slides.length === 0) return single; // no text yet: one (empty) image
  const made = slides.map((lines, i) => ({
    ...content,
    carousel: false,
    title: i === 0 ? content.title : null,
    lines,
    signature: slideSignature(content.signature, i, slides.length),
  }));
  const overflowing = made.flatMap((slide, i) =>
    layoutDesign({ width, height, style: slide.style, title: slide.title, lines: slide.lines, signature: slide.signature, fontStack: stack, measure })
      .overflow
      ? [i]
      : [],
  );
  return { slides: made, truncated, overflowing };
}

/** Every image of the design as a full-size PNG, in order. */
export async function designPngs(content: DesignContent): Promise<Blob[]> {
  const { slides } = await designSlides(content);
  const blobs: Blob[] = [];
  for (const slide of slides) blobs.push(await designPng(slide));
  return blobs;
}

const pictures = new Map<string, Promise<ImageBitmap | null>>();

/**
 * A background picture as a bitmap, fetched once per id. Fetched with the session cookie
 * and decoded from a blob, so drawing it doesn't taint the canvas and the PNG download works.
 */
function loadPicture(imageId: string): Promise<ImageBitmap | null> {
  let found = pictures.get(imageId);
  if (!found) {
    found = (async () => {
      if (typeof createImageBitmap !== "function") return null;
      const response = await fetch(backgroundUrl(imageId), { credentials: "same-origin" });
      if (!response.ok) throw new Error(`picture ${response.status}`);
      return createImageBitmap(await response.blob());
    })().catch(() => {
      pictures.delete(imageId); // try again next time
      return null;
    });
    pictures.set(imageId, found);
  }
  return found;
}

/** Lays out and draws a design on a canvas at full size (after its fonts have loaded). */
export async function paint(
  canvas: HTMLCanvasElement,
  content: DesignContent,
  stillWanted: () => boolean = () => true,
  scale = 1,
  /** For downloads: fail rather than draw without the picture (its text colour suits the picture only). */
  requirePicture = false,
): Promise<Layout | null> {
  const { width, height } = FORMATS[content.format];
  const ctx = canvas.getContext("2d");
  if (!ctx) return null;
  const texts = [content.title ?? "", ...content.lines, content.signature ?? ""];
  const [, bitmap] = await Promise.all([
    ensureFonts(content.style.font, texts),
    content.picture ? loadPicture(content.picture.imageId) : Promise.resolve(null),
  ]);
  if (requirePicture && content.picture && !bitmap) {
    throw new PictureUnavailableError();
  }
  // A newer drawing was asked for while the fonts loaded: leave the canvas to it.
  if (!stillWanted()) return null;
  canvas.width = Math.round(width * scale);
  canvas.height = Math.round(height * scale);
  ctx.setTransform(scale, 0, 0, scale, 0, 0);
  const measure = (text: string, font: string) => {
    ctx.font = font;
    return ctx.measureText(text).width;
  };
  const layout = layoutDesign({
    width,
    height,
    style: content.style,
    title: content.title,
    lines: content.lines,
    signature: content.signature,
    fontStack: fontStack(content.style.font),
    measure,
  });
  const picture: Picture | null =
    bitmap && content.picture
      ? { image: bitmap, scrimColor: content.picture.scrimColor, scrimOpacity: content.picture.scrimOpacity }
      : null;
  drawDesign(ctx, width, height, content.style, layout, picture);
  return layout;
}

/** The design as a full-size PNG (PRD DES-07): the same drawing as the preview. */
export async function designPng(content: DesignContent): Promise<Blob> {
  const canvas = document.createElement("canvas");
  await paint(canvas, content, () => true, 1, true);
  return new Promise((resolve, reject) =>
    canvas.toBlob((blob) => (blob ? resolve(blob) : reject(new Error("Couldn't make the image"))), "image/png"),
  );
}

/** A live preview, drawn at full size and shown scaled to fit its box. */
export function DesignCanvas({
  content,
  label,
  onLayout,
  className,
  scale = 1,
}: {
  content: DesignContent;
  /** Below 1 for small previews: fewer pixels to hold and draw. */
  scale?: number;
  /** What the image shows, for screen readers. */
  label: string;
  onLayout?: (layout: Layout) => void;
  className?: string;
}) {
  const ref = useRef<HTMLCanvasElement>(null);
  const report = useRef(onLayout);
  useEffect(() => {
    report.current = onLayout;
  });
  const key = JSON.stringify(content);

  useEffect(() => {
    let cancelled = false;
    const canvas = ref.current;
    if (!canvas) return;
    void paint(canvas, JSON.parse(key) as DesignContent, () => !cancelled, scale).then((layout) => {
      if (!cancelled && layout) report.current?.(layout);
    });
    return () => {
      cancelled = true;
    };
  }, [key, scale]);

  const { width, height } = FORMATS[content.format];
  return (
    <canvas
      ref={ref}
      role="img"
      aria-label={label}
      width={Math.round(width * scale)}
      height={Math.round(height * scale)}
      style={{ aspectRatio: `${width} / ${height}` }}
      className={`h-auto w-full rounded-md shadow-sm ${className ?? ""}`}
    />
  );
}
