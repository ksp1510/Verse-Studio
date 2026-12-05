import type { DesignStyle } from "./model";

/** Measures a string's width in pixels in a CSS font (e.g. `400 48px "Noto Serif"`). */
export type Measure = (text: string, font: string) => number;

export interface LayoutInput {
  width: number;
  height: number;
  style: DesignStyle;
  /** Null when the title isn't shown. */
  title: string | null;
  lines: string[];
  /** Null when the signature isn't shown. */
  signature: string | null;
  /** The CSS font-family list for the design's font. */
  fontStack: string;
  measure: Measure;
}

export interface Placed {
  kind: "title" | "line" | "signature";
  text: string;
  x: number;
  /** The middle of the line. */
  y: number;
  font: string;
  color: string;
  align: "left" | "center" | "right";
}

export interface Layout {
  items: Placed[];
  /** The poem's text size in pixels. */
  fontSize: number;
  /** Some poem lines were too wide even when smaller, and wrap. */
  wrapped: boolean;
  /** The text doesn't fit even at the smallest size: some of it is cut off. */
  overflow: boolean;
  frames: { x: number; y: number; w: number; h: number; lineWidth: number }[];
}

const font = (weight: number, size: number, stack: string) => `${weight} ${Math.round(size * 10) / 10}px ${stack}`;

/**
 * Lays out a design (PRD DES-06). The text starts at the format's base size times the
 * style's scale; lines too wide make it smaller (down to 70 % of that), then wrap with
 * an indent; if it's still too tall it shrinks further (down to 45 %), and past that it
 * overflows. The block is centred vertically; left-aligned lines are left-aligned within
 * a block that is itself centred.
 */
export function layoutDesign(input: LayoutInput): Layout {
  const { width, height, style, measure, fontStack } = input;
  const short = Math.min(width, height);
  const pad = short * 0.1;
  const frames: Layout["frames"] = [];
  const stroke = Math.max(2, short * 0.003);
  if (style.frame !== "NONE") {
    const inset = pad * 0.45;
    frames.push({ x: inset, y: inset, w: width - 2 * inset, h: height - 2 * inset, lineWidth: stroke });
    if (style.frame === "DOUBLE") {
      const inner = inset + stroke * 4;
      frames.push({ x: inner, y: inner, w: width - 2 * inner, h: height - 2 * inner, lineWidth: stroke / 2 });
    }
  }
  const boxLeft = pad;
  const boxWidth = width - 2 * pad;
  const base = short * 0.045 * style.textScale;
  const min = base * 0.45;

  const signatureSize = Math.max(16, short * 0.024);
  const signatureSpace = input.signature ? signatureSize * 2.6 : 0;
  const top = pad;
  const bottom = height - pad - signatureSpace;
  const available = bottom - top;

  const widest = (size: number) =>
    Math.max(0, ...input.lines.map((l) => (l ? measure(l, font(400, size, fontStack)) : 0)));

  // 1. Smaller until every line fits, down to 70 %.
  let size = base;
  while (size > base * 0.7 && widest(size) > boxWidth) size *= 0.97;

  // 2. Wrap what's still too wide; shrink for height down to the minimum.
  let built = build(size);
  while (built.height > available && size > min) {
    size = Math.max(min, size * 0.97);
    built = build(size);
    if (size === min) break;
  }

  function build(s: number) {
    const lineFont = font(400, s, fontStack);
    const step = s * style.lineHeight;
    const indent = style.align === "LEFT" ? s * 1.5 : 0;
    const rows: { text: string; indent: number; gap: boolean }[] = [];
    let wrappedAny = false;
    for (const line of input.lines) {
      if (!line) {
        rows.push({ text: "", indent: 0, gap: true });
        continue;
      }
      if (measure(line, lineFont) <= boxWidth) {
        rows.push({ text: line, indent: 0, gap: false });
        continue;
      }
      wrappedAny = true;
      let current = "";
      let first = true;
      for (const word of line.split(/\s+/)) {
        const limit = boxWidth - (first ? 0 : indent);
        const candidate = current ? `${current} ${word}` : word;
        if (current && measure(candidate, lineFont) > limit) {
          rows.push({ text: current, indent: first ? 0 : indent, gap: false });
          first = false;
          current = word;
        } else {
          current = candidate;
        }
      }
      if (current) rows.push({ text: current, indent: first ? 0 : indent, gap: false });
    }
    const titleSize = s * 1.15;
    const titleHeight = input.title ? titleSize * 1.3 + s * 1.2 : 0;
    const gapStep = step * 0.6;
    const textHeight = rows.reduce((h, r) => h + (r.gap ? gapStep : step), 0);
    const blockWidth = Math.max(
      0,
      ...rows.map((r) => (r.text ? measure(r.text, lineFont) + r.indent : 0)),
      input.title ? measure(input.title, font(600, titleSize, fontStack)) : 0,
    );
    return { rows, step, gapStep, titleSize, titleHeight, height: titleHeight + textHeight, blockWidth: Math.min(blockWidth, boxWidth), wrappedAny, lineFont };
  }

  const items: Placed[] = [];
  const center = style.align === "CENTER";
  const blockLeft = boxLeft + (boxWidth - built.blockWidth) / 2;
  const x = center ? width / 2 : blockLeft;
  let y = top + Math.max(0, (available - built.height) / 2);
  if (input.title) {
    items.push({ kind: "title", text: input.title, x, y: y + (built.titleSize * 1.3) / 2, font: font(600, built.titleSize, fontStack), color: style.accentColor, align: center ? "center" : "left" });
    y += built.titleHeight;
  }
  for (const row of built.rows) {
    if (row.gap) {
      y += built.gapStep;
      continue;
    }
    items.push({ kind: "line", text: row.text, x: x + row.indent, y: y + built.step / 2, font: built.lineFont, color: style.textColor, align: center ? "center" : "left" });
    y += built.step;
  }
  if (input.signature) {
    items.push({
      kind: "signature",
      text: input.signature,
      x: center ? width / 2 : boxLeft + boxWidth,
      y: height - pad - signatureSize * 0.8,
      font: font(400, signatureSize, fontStack),
      color: style.accentColor,
      align: center ? "center" : "right",
    });
  }
  return { items, fontSize: size, wrapped: built.wrappedAny, overflow: built.height > available + 0.5, frames };
}
