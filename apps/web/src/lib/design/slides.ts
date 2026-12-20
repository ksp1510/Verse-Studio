import { layoutDesign, type Measure } from "./layout";
import type { DesignStyle } from "./model";

/** Instagram takes up to 20 images in one carousel post. */
export const MAX_SLIDES = 20;
/**
 * A slide's text may shrink to this share of the format's size before more goes on the next
 * slide. The layout already takes wide lines down to 70 % before wrapping them; below that,
 * text is shrinking to fit the height, which is when a new slide reads better.
 */
export const MIN_SLIDE_SIZE = 0.66;

export interface SlideInput {
  width: number;
  height: number;
  style: DesignStyle;
  /** Shown on the first slide only; null when the title isn't shown. */
  title: string | null;
  lines: string[];
  signature: string | null;
  fontStack: string;
  measure: Measure;
  /** Prose: each line is a paragraph, split by sentences when one won't fit. Poems split by stanza, then line. */
  prose: boolean;
}

export interface Slides {
  /** Each slide's lines, as a design shows them (a blank line is a stanza or paragraph break). */
  slides: string[][];
  /** Everything didn't fit in {@link MAX_SLIDES}; the rest was left off. */
  truncated: boolean;
}

/** The page mark added to a slide's signature line, e.g. "— Kishan · 2/5". */
export function slideSignature(signature: string | null, index: number, total: number): string | null {
  if (total < 2) return signature;
  const mark = `${index + 1}/${total}`;
  return signature ? `${signature} · ${mark}` : mark;
}

/** Stanzas (or paragraphs): runs of lines between blank lines. */
function blocks(lines: string[]): string[][] {
  const out: string[][] = [];
  let current: string[] = [];
  for (const line of lines) {
    if (line.trim() === "") {
      if (current.length) out.push(current);
      current = [];
    } else {
      current.push(line);
    }
  }
  if (current.length) out.push(current);
  return out;
}

/** Sentences, keeping their punctuation; Gujarati and Hindi end sentences with । as well. */
export function sentences(paragraph: string): string[] {
  return paragraph.split(/(?<=[.!?…।]["'”’)]?)\s+/u).filter((s) => s.trim() !== "");
}

/**
 * Splits a design's text across carousel slides (PRD: carousel). Greedy: whole stanzas or
 * paragraphs go on a slide while the text still fits at a readable size; one that is too
 * big alone is split into lines (poems) or sentences (prose). The first slide has the title.
 */
export function splitSlides(input: SlideInput): Slides {
  const base = Math.min(input.width, input.height) * 0.045 * input.style.textScale;
  // Room for the longest page mark, so adding it later can't push a slide over.
  const signature = slideSignature(input.signature, MAX_SLIDES - 1, MAX_SLIDES);
  const fits = (lines: string[], first: boolean) => {
    const layout = layoutDesign({
      width: input.width,
      height: input.height,
      style: input.style,
      title: first ? input.title : null,
      lines,
      signature,
      fontStack: input.fontStack,
      measure: input.measure,
    });
    return !layout.overflow && layout.fontSize >= base * MIN_SLIDE_SIZE - 0.01;
  };

  const slides: string[][] = [];
  let current: string[] = [];
  const first = () => slides.length === 0;
  const flush = () => {
    if (current.length) slides.push(current);
    current = [];
  };
  /** Adds a unit to the current slide if it fits there, else starts a new slide; false if it fits nowhere. */
  const place = (unit: string[], joinWithBreak: boolean): boolean => {
    const candidate = current.length ? [...current, ...(joinWithBreak ? [""] : []), ...unit] : unit;
    if (fits(candidate, first())) {
      current = candidate;
      return true;
    }
    if (current.length) {
      flush();
      if (fits(unit, first())) {
        current = unit;
        return true;
      }
    }
    return false;
  };

  for (const block of blocks(input.lines)) {
    if (place(block, true)) continue;
    // Too big for one slide: place its lines or paragraphs one by one.
    flush();
    for (const piece of block) {
      if (place([piece], input.prose)) continue;
      flush();
      if (!input.prose) {
        current = [piece]; // a line too long for any slide still gets one (the editor warns)
        continue;
      }
      // A paragraph too big for a slide: as many sentences per slide as fit.
      let text = "";
      for (const sentence of sentences(piece)) {
        const joined = text ? `${text} ${sentence}` : sentence;
        if (!text || fits([joined], first())) {
          text = joined;
        } else {
          slides.push([text]);
          text = sentence;
        }
      }
      current = text ? [text] : [];
    }
  }
  flush();
  return { slides: slides.slice(0, MAX_SLIDES), truncated: slides.length > MAX_SLIDES };
}
