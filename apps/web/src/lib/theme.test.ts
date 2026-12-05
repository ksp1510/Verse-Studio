import { readFileSync } from "node:fs";
import { join } from "node:path";
import { afterEach, describe, expect, it, vi } from "vitest";
import { chooseTheme, readTheme, subscribeTheme, THEME_SCRIPT, THEME_STORAGE_KEY, THEMES } from "./theme";

afterEach(() => {
  localStorage.clear();
  delete document.documentElement.dataset.theme;
});

describe("themes", () => {
  it("saves a choice and shows it", () => {
    chooseTheme("sage");
    expect(localStorage.getItem(THEME_STORAGE_KEY)).toBe("sage");
    expect(document.documentElement.dataset.theme).toBe("sage");
    expect(readTheme()).toBe("sage");
  });

  it("matching the device removes the override", () => {
    chooseTheme("midnight");
    chooseTheme("system");
    expect(localStorage.getItem(THEME_STORAGE_KEY)).toBeNull();
    expect(document.documentElement.dataset.theme).toBeUndefined();
    expect(readTheme()).toBe("system");
  });

  it("ignores an unknown saved value", () => {
    localStorage.setItem(THEME_STORAGE_KEY, "neon");
    expect(readTheme()).toBe("system");
  });

  it("the head script applies a saved theme before React loads, and ignores junk", () => {
    localStorage.setItem(THEME_STORAGE_KEY, "sepia");
    new Function(THEME_SCRIPT)();
    expect(document.documentElement.dataset.theme).toBe("sepia");

    delete document.documentElement.dataset.theme;
    localStorage.setItem(THEME_STORAGE_KEY, "x\"onload");
    new Function(THEME_SCRIPT)();
    expect(document.documentElement.dataset.theme).toBeUndefined();
  });

  it("follows a theme chosen in another tab", () => {
    const changed = vi.fn();
    const stop = subscribeTheme(changed);
    localStorage.setItem(THEME_STORAGE_KEY, "ink"); // as the other tab wrote it
    window.dispatchEvent(new StorageEvent("storage", { key: THEME_STORAGE_KEY }));
    expect(document.documentElement.dataset.theme).toBe("ink");
    expect(changed).toHaveBeenCalled();
    stop();
  });

  it("every theme has its colours in the stylesheet", () => {
    const css = readFileSync(join(process.cwd(), "src/app/globals.css"), "utf8");
    for (const theme of THEMES.filter((t) => t.id !== "system")) {
      expect(css, theme.id).toContain(`:root[data-theme="${theme.id}"]`);
    }
  });
});
