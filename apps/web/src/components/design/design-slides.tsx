"use client";

import { useEffect, useState } from "react";
import type { Layout } from "@/lib/design/layout";
import { MAX_SLIDES } from "@/lib/design/slides";

const SETTLE = 150;
import { DesignCanvas, type DesignContent, designSlides, type SlideSet } from "./design-canvas";

/**
 * A design's slides, worked out once the content settles (null until then, and for a design
 * that isn't a carousel).
 */
export function useDesignSlides(content: DesignContent | null): SlideSet | null {
  const key = content?.carousel ? JSON.stringify(content) : null;
  const [set, setSet] = useState<{ key: string; value: SlideSet } | null>(null);
  const hasSet = set !== null;
  useEffect(() => {
    if (key === null) return;
    let cancelled = false;
    // Sliders change the content many times a second: work the slides out once it settles.
    const timer = setTimeout(
      () => {
        void designSlides(JSON.parse(key) as DesignContent).then((value) => {
          if (!cancelled) setSet({ key, value });
        });
      },
      hasSet ? SETTLE : 0,
    );
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [key, hasSet]);
  return key === null ? null : (set?.value ?? null);
}

/**
 * A design's preview: one image, or for a carousel the slide being looked at with
 * buttons to step through them. Shows the same images the download makes.
 */
export function DesignSlides({
  content,
  label,
  scale,
  onLayout,
  firstOnly = false,
  className,
}: {
  content: DesignContent;
  label: string;
  scale?: number;
  onLayout?: (layout: Layout) => void;
  /** A thumbnail: the first slide only, without the buttons. */
  firstOnly?: boolean;
  className?: string;
}) {
  const slideSet = useDesignSlides(content);
  const [index, setIndex] = useState(0);

  if (!content.carousel) {
    return <DesignCanvas content={content} label={label} scale={scale} onLayout={onLayout} className={className} />;
  }
  // Until the slides are worked out (fonts loading), the last set or nothing.
  const slides = slideSet?.slides ?? [];
  if (slides.length === 0) {
    return <p className="text-sm text-muted" role="status">Laying out the slides…</p>;
  }
  const shown = firstOnly ? 0 : Math.min(index, slides.length - 1);
  if (firstOnly) {
    return (
      <DesignCanvas content={slides[0]} label={`${label}, first of ${slides.length} slides`} scale={scale} className={className} />
    );
  }
  const overflowing = slideSet?.overflowing ?? [];
  return (
    <div>
      <DesignCanvas
        content={slides[shown]}
        label={`${label}, slide ${shown + 1} of ${slides.length}`}
        scale={scale}
        onLayout={onLayout}
      />
      <div className="mt-2 flex items-center justify-center gap-3 text-sm">
        <button
          type="button"
          aria-label="Previous slide"
          disabled={shown === 0}
          onClick={() => setIndex(shown - 1)}
          className="rounded-md border border-border px-2 py-0.5 disabled:opacity-40"
        >
          ‹
        </button>
        <span aria-live="polite" className="tabular-nums text-muted">
          Slide {shown + 1} of {slides.length}
        </span>
        <button
          type="button"
          aria-label="Next slide"
          disabled={shown === slides.length - 1}
          onClick={() => setIndex(shown + 1)}
          className="rounded-md border border-border px-2 py-0.5 disabled:opacity-40"
        >
          ›
        </button>
      </div>
      {overflowing.length > 0 && (
        <p role="alert" className="mt-2 text-sm text-danger">
          {overflowing.length === 1 ? `Slide ${overflowing[0] + 1} doesn't` : `Slides ${overflowing.map((i) => i + 1).join(", ")} don't`}{" "}
          fit, even at the smallest size: a line or sentence there is too long. Make the text smaller or break it up.
        </p>
      )}
      {slideSet?.truncated && (
        <p role="alert" className="mt-2 text-sm text-warning">
          The text needs more than {MAX_SLIDES} slides, Instagram&apos;s limit: the rest is left off. Choose fewer lines or
          smaller text.
        </p>
      )}
    </div>
  );
}
