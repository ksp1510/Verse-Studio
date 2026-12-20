import type { BackgroundImage, Brand, DesignStyle, Format } from "./model";
import { designLines } from "./model";

/** What a design shows for a poem as it is now (PRD DES-05): title, lines and signature, as chosen. */
export function designContent(
  design: {
    format: Format;
    style: DesignStyle;
    lines: number[] | null;
    backgroundImage?: BackgroundImage | null;
    carousel?: boolean;
  },
  poem: { title: string; body: string; kind?: string | null } | undefined,
  brand: Pick<Brand, "signature"> | undefined,
) {
  const title = poem?.title.trim() ?? "";
  const signature = brand?.signature.trim() ?? "";
  return {
    format: design.format,
    style: design.style,
    title: design.style.showTitle && title ? title : null,
    lines: poem ? designLines(poem.body, design.lines) : [],
    signature: design.style.showSignature && signature ? signature : null,
    carousel: Boolean(design.carousel),
    prose: Boolean(poem?.kind && poem.kind !== "POEM"),
    picture: design.backgroundImage
      ? {
          imageId: design.backgroundImage.imageId,
          scrimColor: design.backgroundImage.scrimColor,
          scrimOpacity: design.backgroundImage.scrimOpacity,
        }
      : null,
  };
}

/** A file name for a download: the design's name in plain letters. */
export function pngName(name: string, slide?: number): string {
  const slug = name
    .normalize("NFC")
    // Marks (\p{M}) are Gujarati and Devanagari vowel signs and viramas: keep them.
    .replace(/[^\p{L}\p{M}\p{N}]+/gu, "-")
    .replace(/^-+|-+$/g, "")
    .toLowerCase()
    .slice(0, 60);
  return `${slug || "design"}${slide === undefined ? "" : `-${slide + 1}`}.png`;
}
