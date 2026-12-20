/** Designs as the API stores them (ADR 0008 §3), and the presets the web offers. */

export type Format = "SQUARE" | "PORTRAIT" | "STORY" | "LANDSCAPE";
export type FontFamily = "SERIF" | "SANS" | "DISPLAY" | "HAND";
export type Align = "LEFT" | "CENTER";
export type Frame = "NONE" | "LINE" | "DOUBLE";
export type TemplateId = "PAPER" | "MINIMAL" | "NIGHT" | "BOLD" | "FRAME" | "DUSK";

export interface DesignStyle {
  font: FontFamily;
  /** 0.6–1.6: multiplies the format's base text size. */
  textScale: number;
  /** 1.1–2.2, in multiples of the text size. */
  lineHeight: number;
  align: Align;
  /** One colour, or two for a gradient from top to bottom. */
  background: string[];
  textColor: string;
  accentColor: string;
  frame: Frame;
  showTitle: boolean;
  showSignature: boolean;
}

/** A generated picture behind the text (Gemini), kept on the server. */
export interface BackgroundImage {
  imageId: string;
  /** The picture's average colour in the middle, for contrast checks. */
  averageColor: string;
  /** Laid over the picture at `scrimOpacity` so the text reads. */
  scrimColor: string;
  scrimOpacity: number;
  idea: string | null;
  reason: string;
  style?: BackgroundStyle | null;
  /** The writer's own photo rather than a painted picture. */
  photo?: boolean | null;
}

/** One-tap looks for a painted background (mirrors com.versestudio.design.domain.BackgroundStyle). */
export type BackgroundStyle = "WATERCOLOUR" | "FILM_PHOTO" | "INK_WASH" | "RISOGRAPH" | "PAPER_CUT" | "OIL";

export const BACKGROUND_STYLES: Record<BackgroundStyle, string> = {
  WATERCOLOUR: "Watercolour",
  FILM_PHOTO: "Film photo",
  INK_WASH: "Ink wash",
  RISOGRAPH: "Risograph",
  PAPER_CUT: "Paper cut",
  OIL: "Oil paint",
};

export const MAX_SCRIM = 0.9;

/** A download was asked for while the design's picture couldn't be fetched. */
export class PictureUnavailableError extends Error {
  constructor(message = "The background picture couldn't be loaded. Check your connection and try again.") {
    super(message);
  }
}

export interface Design {
  id: string;
  poemId: string;
  name: string;
  format: Format;
  template: string;
  style: DesignStyle;
  /** 0-based line numbers of the poem to show; null for the whole poem. */
  lines: number[] | null;
  /** Null (or missing) for a plain or gradient background. */
  backgroundImage?: BackgroundImage | null;
  /** The text is split across several images for an Instagram carousel. */
  carousel?: boolean;
  revision: number;
  createdAt: string;
  updatedAt: string;
}

export interface Brand {
  signature: string;
  palette: string[];
  font: FontFamily;
  template: string;
}

export const FORMATS: Record<Format, { label: string; width: number; height: number; hint: string }> = {
  SQUARE: { label: "Square", width: 1080, height: 1080, hint: "1080 × 1080, for a feed" },
  PORTRAIT: { label: "Portrait", width: 1080, height: 1350, hint: "1080 × 1350, tallest for a feed" },
  STORY: { label: "Story", width: 1080, height: 1920, hint: "1080 × 1920, for stories and reels" },
  LANDSCAPE: { label: "Landscape", width: 1600, height: 900, hint: "1600 × 900, for links and posts" },
};

export const FONTS: Record<FontFamily, string> = {
  SERIF: "Serif",
  SANS: "Sans",
  DISPLAY: "Display",
  HAND: "Hand",
};

export const TEMPLATES: Record<TemplateId, { label: string; style: DesignStyle }> = {
  PAPER: {
    label: "Paper",
    style: { font: "SERIF", textScale: 1, lineHeight: 1.5, align: "CENTER", background: ["#f7f3ec"], textColor: "#2b2622", accentColor: "#7a3e2b", frame: "NONE", showTitle: true, showSignature: true },
  },
  MINIMAL: {
    label: "Minimal",
    style: { font: "SANS", textScale: 0.95, lineHeight: 1.6, align: "LEFT", background: ["#ffffff"], textColor: "#1a1a1a", accentColor: "#6b6b6b", frame: "NONE", showTitle: false, showSignature: true },
  },
  NIGHT: {
    label: "Night",
    style: { font: "SERIF", textScale: 1, lineHeight: 1.6, align: "CENTER", background: ["#0f1724", "#1e2a3d"], textColor: "#f1ece2", accentColor: "#c9a66b", frame: "NONE", showTitle: true, showSignature: true },
  },
  BOLD: {
    label: "Bold",
    style: { font: "SANS", textScale: 1.35, lineHeight: 1.3, align: "LEFT", background: ["#b8401f"], textColor: "#fffaf0", accentColor: "#ffd8a8", frame: "NONE", showTitle: false, showSignature: true },
  },
  FRAME: {
    label: "Frame",
    style: { font: "DISPLAY", textScale: 1, lineHeight: 1.55, align: "CENTER", background: ["#f3efe6"], textColor: "#2a2a2a", accentColor: "#8a6d3b", frame: "DOUBLE", showTitle: true, showSignature: true },
  },
  DUSK: {
    label: "Dusk",
    style: { font: "DISPLAY", textScale: 1.05, lineHeight: 1.5, align: "CENTER", background: ["#f6d5b8", "#e8a0a8"], textColor: "#2b1b2b", accentColor: "#6d2e46", frame: "LINE", showTitle: true, showSignature: true },
  },
};

export const TEMPLATE_IDS = Object.keys(TEMPLATES) as TemplateId[];

/** A template's style; an unknown name falls back to Paper. */
export function templateStyle(id: string, font?: FontFamily): DesignStyle {
  const style = (TEMPLATES[id as TemplateId] ?? TEMPLATES.PAPER).style;
  return { ...style, background: [...style.background], font: font ?? style.font };
}

/**
 * The lines a design shows: the whole poem, or the chosen line numbers in order. A gap
 * between chosen lines becomes one stanza break; blank lines at either end are dropped.
 */
export function designLines(body: string, chosen: number[] | null): string[] {
  const all = body.replace(/\r\n?/g, "\n").split("\n").map((l) => l.replace(/\s+$/, ""));
  let picked: string[];
  if (chosen === null) {
    picked = all;
  } else {
    picked = [];
    let previous = -2;
    for (const n of [...new Set(chosen)].sort((a, b) => a - b)) {
      if (n < 0 || n >= all.length) continue;
      if (previous >= 0 && n !== previous + 1 && picked[picked.length - 1] !== "") picked.push("");
      picked.push(all[n]);
      previous = n;
    }
  }
  // One blank line at most between stanzas, none at the ends.
  const out: string[] = [];
  for (const line of picked) {
    if (line.trim() === "" && (out.length === 0 || out[out.length - 1] === "")) continue;
    out.push(line.trim() === "" ? "" : line);
  }
  while (out.length && out[out.length - 1] === "") out.pop();
  return out;
}

// ---- contrast (WCAG 2) ----

function channel(v: number) {
  const s = v / 255;
  return s <= 0.03928 ? s / 12.92 : ((s + 0.055) / 1.055) ** 2.4;
}

export function luminance(hex: string): number {
  const n = parseInt(hex.slice(1), 16);
  return 0.2126 * channel((n >> 16) & 255) + 0.7152 * channel((n >> 8) & 255) + 0.0722 * channel(n & 255);
}

export function contrast(a: string, b: string): number {
  const [hi, lo] = [luminance(a), luminance(b)].sort((x, y) => y - x);
  return (hi + 0.05) / (lo + 0.05);
}

/** The worst contrast between the text and any background colour (both ends of a gradient). */
export function textContrast(style: Pick<DesignStyle, "textColor" | "background">): number {
  return Math.min(...style.background.map((bg) => contrast(style.textColor, bg)));
}

export const MIN_CONTRAST = 4.5;

/** The colour seen when `over` is laid on `under` at `opacity`. */
export function blend(under: string, over: string, opacity: number): string {
  const a = parseInt(under.slice(1), 16);
  const b = parseInt(over.slice(1), 16);
  let out = "#";
  for (const shift of [16, 8, 0]) {
    const mixed = Math.round(((a >> shift) & 255) * (1 - opacity) + ((b >> shift) & 255) * opacity);
    out += mixed.toString(16).padStart(2, "0");
  }
  return out;
}

/** Contrast of the text against a picture under its scrim, judged by the picture's average colour. */
export function pictureContrast(textColor: string, image: Pick<BackgroundImage, "averageColor" | "scrimColor" | "scrimOpacity">) {
  return contrast(textColor, blend(image.averageColor, image.scrimColor, image.scrimOpacity));
}

export const isColor = (value: string) => /^#[0-9a-f]{6}$/i.test(value);
