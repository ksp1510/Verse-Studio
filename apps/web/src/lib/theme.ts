/**
 * Appearance themes. The choice is kept per device (localStorage), so it works
 * offline and before sign-in; the root layout applies it before the first paint
 * (THEME_SCRIPT) to avoid a flash of the wrong colours.
 */
export type ThemeId = "system" | "paper" | "linen" | "sage" | "sepia" | "ink" | "midnight";

export interface Theme {
  id: ThemeId;
  label: string;
  description: string;
  /** Background, text and accent, for the preview swatch. "system" shows Paper and Ink. */
  swatch: [string, string, string];
}

export const THEMES: Theme[] = [
  { id: "system", label: "Match my device", description: "Paper by day, Ink when your device is in dark mode.", swatch: ["#faf8f4", "#151412", "#7a3e2b"] },
  { id: "paper", label: "Paper", description: "Warm white, the original look.", swatch: ["#faf8f4", "#1f1d1a", "#7a3e2b"] },
  { id: "linen", label: "Linen", description: "Soft cream with dusty rose, an editorial feel.", swatch: ["#f5f0e8", "#292725", "#8a5654"] },
  { id: "sage", label: "Sage", description: "Quiet green-grey, calm for long sessions.", swatch: ["#f1f3ee", "#1f2420", "#4a6650"] },
  { id: "sepia", label: "Sepia", description: "Old-page amber, gentle on the eyes.", swatch: ["#f3e9d7", "#3b2f22", "#86481d"] },
  { id: "ink", label: "Ink", description: "Dark and warm, for writing at night.", swatch: ["#151412", "#ece8e1", "#d98c6e"] },
  { id: "midnight", label: "Midnight", description: "Deep blue-black with moonlit blue.", swatch: ["#0f1420", "#e3e7ef", "#8fb3ff"] },
];

export const THEME_STORAGE_KEY = "verse-theme";
const IDS = new Set<string>(THEMES.map((t) => t.id));

export function isThemeId(value: unknown): value is ThemeId {
  return typeof value === "string" && IDS.has(value);
}

/** The saved choice, or "system". */
export function readTheme(): ThemeId {
  try {
    const saved = window.localStorage.getItem(THEME_STORAGE_KEY);
    return isThemeId(saved) ? saved : "system";
  } catch {
    return "system";
  }
}

/** Shows a theme now; "system" removes the override so the device setting decides. */
export function applyTheme(theme: ThemeId): void {
  const root = document.documentElement;
  if (theme === "system") delete root.dataset.theme;
  else root.dataset.theme = theme;
}

/** Saves and shows a theme, and tells other open tabs (via the storage event). */
export function chooseTheme(theme: ThemeId): void {
  try {
    if (theme === "system") window.localStorage.removeItem(THEME_STORAGE_KEY);
    else window.localStorage.setItem(THEME_STORAGE_KEY, theme);
  } catch {
    // Private browsing without storage: still show it for this visit.
  }
  applyTheme(theme);
  window.dispatchEvent(new Event(CHANGED));
}

const CHANGED = "verse-theme-changed";

/**
 * Calls back when the theme changes here or in another tab. Another tab's change is
 * also applied to this page, so every open tab shows the same theme.
 */
export function subscribeTheme(onChange: () => void): () => void {
  const fromOtherTab = (event: StorageEvent) => {
    if (event.key !== THEME_STORAGE_KEY && event.key !== null) return;
    applyTheme(readTheme());
    onChange();
  };
  window.addEventListener("storage", fromOtherTab);
  window.addEventListener(CHANGED, onChange);
  return () => {
    window.removeEventListener("storage", fromOtherTab);
    window.removeEventListener(CHANGED, onChange);
  };
}

/** Runs in <head> before the page paints. Keep it tiny and dependency-free. */
export const THEME_SCRIPT = `try{var t=localStorage.getItem(${JSON.stringify(THEME_STORAGE_KEY)});if(t&&${JSON.stringify(
  THEMES.filter((t) => t.id !== "system").map((t) => t.id),
)}.indexOf(t)>=0)document.documentElement.dataset.theme=t}catch(e){}`;
