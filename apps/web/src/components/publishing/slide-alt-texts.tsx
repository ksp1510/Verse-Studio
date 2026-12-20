"use client";

import { useState } from "react";

/**
 * Alt text for each slide of a carousel: Instagram takes one per image (Advanced settings →
 * Accessibility, or Edit → Alt text on each image). Slide 1's is the post's alt text.
 */
export function SlideAltTexts({
  count,
  first,
  rest,
  onChange,
  onFill,
}: {
  count: number;
  first: string;
  rest: string[];
  onChange: (first: string, rest: string[]) => void;
  onFill: () => void;
}) {
  const [copied, setCopied] = useState<number | null>(null);
  const value = (i: number) => (i === 0 ? first : (rest[i - 1] ?? ""));
  const set = (i: number, text: string) => {
    if (i === 0) return onChange(text, rest);
    const next = Array.from({ length: Math.max(rest.length, i) }, (_, j) => rest[j] ?? "");
    next[i - 1] = text;
    onChange(first, next);
  };
  async function copy(i: number) {
    try {
      await navigator.clipboard.writeText(value(i));
      setCopied(i);
    } catch {
      setCopied(null);
    }
  }
  const extra = rest.slice(count - 1).filter((t) => t.trim()).length;

  return (
    <div className="space-y-3">
      {Array.from({ length: count }, (_, i) => (
        <div key={i}>
          <div className="flex items-center justify-between text-xs text-muted">
            <span aria-hidden>Slide {i + 1}</span>
            <button
              type="button"
              disabled={!value(i).trim()}
              aria-label={`Copy slide ${i + 1}'s alt text`}
              onClick={() => void copy(i)}
              className="underline-offset-2 hover:underline disabled:opacity-40"
            >
              {copied === i ? "Copied" : "Copy"}
            </button>
          </div>
          <textarea
            aria-label={`Alt text for slide ${i + 1}`}
            dir="auto"
            rows={2}
            maxLength={1000}
            value={value(i)}
            onChange={(e) => set(i, e.target.value)}
            className="mt-1 w-full rounded-md border border-border bg-background px-2 py-1.5"
          />
        </div>
      ))}
      {extra > 0 && (
        <p className="text-xs text-warning">
          The design has fewer slides than before: alt text for {extra} more {extra === 1 ? "slide" : "slides"} is kept but
          won&apos;t be used.
        </p>
      )}
      <button type="button" onClick={onFill} className="underline-offset-2 hover:underline">
        Fill in from the slides
      </button>
    </div>
  );
}
