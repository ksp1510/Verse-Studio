"use client";

import { useEffect, useRef } from "react";
import { ensureFonts, fontStack } from "@/lib/design/fonts";
import { type Layout, layoutDesign } from "@/lib/design/layout";
import { type DesignStyle, FORMATS, type Format } from "@/lib/design/model";
import { drawDesign } from "@/lib/design/render";

export interface DesignContent {
  format: Format;
  style: DesignStyle;
  /** Null when the title isn't shown. */
  title: string | null;
  lines: string[];
  /** Null when the signature isn't shown. */
  signature: string | null;
}

/** Lays out and draws a design on a canvas at full size (after its fonts have loaded). */
export async function paint(
  canvas: HTMLCanvasElement,
  content: DesignContent,
  stillWanted: () => boolean = () => true,
  scale = 1,
): Promise<Layout | null> {
  const { width, height } = FORMATS[content.format];
  const ctx = canvas.getContext("2d");
  if (!ctx) return null;
  const texts = [content.title ?? "", ...content.lines, content.signature ?? ""];
  await ensureFonts(content.style.font, texts);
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
  drawDesign(ctx, width, height, content.style, layout);
  return layout;
}

/** The design as a full-size PNG (PRD DES-07): the same drawing as the preview. */
export async function designPng(content: DesignContent): Promise<Blob> {
  const canvas = document.createElement("canvas");
  await paint(canvas, content);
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
