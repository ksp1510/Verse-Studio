import {
  Kalam,
  Noto_Sans,
  Noto_Sans_Devanagari,
  Noto_Sans_Gujarati,
  Noto_Serif,
  Noto_Serif_Devanagari,
  Noto_Serif_Gujarati,
  Playfair_Display,
} from "next/font/google";
import type { FontFamily } from "./model";

/*
 * The Design Studio's fonts (ADR 0008 §2). next/font downloads them at build time and
 * the app serves them itself: designing sends nothing to Google. Imported only by the
 * Design Studio, so other pages don't load them. No adjusted fallback fonts: a missing
 * glyph should fall through to the next family in the stack, which has it.
 */
const notoSerif = Noto_Serif({ display: "block", preload: false, adjustFontFallback: false, subsets: ["latin", "latin-ext"], weight: ["400", "600"] });
const notoSerifGujarati = Noto_Serif_Gujarati({ display: "block", preload: false, adjustFontFallback: false, subsets: ["gujarati"], weight: ["400", "600"] });
const notoSerifDevanagari = Noto_Serif_Devanagari({ display: "block", preload: false, adjustFontFallback: false, subsets: ["devanagari"], weight: ["400", "600"] });
const notoSans = Noto_Sans({ display: "block", preload: false, adjustFontFallback: false, subsets: ["latin", "latin-ext"], weight: ["400", "600"] });
const notoSansGujarati = Noto_Sans_Gujarati({ display: "block", preload: false, adjustFontFallback: false, subsets: ["gujarati"], weight: ["400", "600"] });
const notoSansDevanagari = Noto_Sans_Devanagari({ display: "block", preload: false, adjustFontFallback: false, subsets: ["devanagari"], weight: ["400", "600"] });
const playfair = Playfair_Display({ display: "block", preload: false, adjustFontFallback: false, subsets: ["latin", "latin-ext"], weight: ["400", "600"] });
const kalam = Kalam({ display: "block", preload: false, adjustFontFallback: false, subsets: ["latin", "latin-ext", "devanagari"], weight: ["400", "700"] });

const families: Record<FontFamily, string[]> = {
  SERIF: [notoSerif, notoSerifGujarati, notoSerifDevanagari].map((f) => f.style.fontFamily),
  SANS: [notoSans, notoSansGujarati, notoSansDevanagari].map((f) => f.style.fontFamily),
  DISPLAY: [playfair, notoSerifGujarati, notoSerifDevanagari].map((f) => f.style.fontFamily),
  HAND: [kalam, notoSansGujarati, kalam].map((f) => f.style.fontFamily),
};

const generic: Record<FontFamily, string> = { SERIF: "serif", SANS: "sans-serif", DISPLAY: "serif", HAND: "cursive" };

/** The CSS font-family list for a design font: Latin, Gujarati and Devanagari faces in turn. */
export function fontStack(family: FontFamily): string {
  return [...new Set(families[family])].join(", ") + `, ${generic[family]}`;
}

/** Waits until every face the text needs is loaded, so a canvas draws it right the first time. */
export async function ensureFonts(family: FontFamily, texts: string[]): Promise<void> {
  if (typeof document === "undefined" || !document.fonts) return;
  const sample = texts.join(" ") || "A";
  const loads = [...new Set(families[family])].flatMap((name) =>
    ["400", "600"].map((weight) => document.fonts.load(`${weight} 40px ${name}`, sample).catch(() => [])),
  );
  await Promise.all(loads);
}
