"use client";

import { useSyncExternalStore } from "react";
import { chooseTheme, readTheme, subscribeTheme, THEMES, type Theme } from "@/lib/theme";

/** Theme picker. The choice is kept on this device only. */
export function AppearanceSettings() {
  const current = useSyncExternalStore(subscribeTheme, readTheme, () => "system");

  return (
    <fieldset>
      <legend className="font-serif text-xl">Appearance</legend>
      <p className="mt-1 text-sm text-muted">Applies on this device; each device keeps its own choice.</p>
      <div className="mt-4 grid gap-3 sm:grid-cols-2">
        {THEMES.map((theme) => (
          <ThemeOption key={theme.id} theme={theme} selected={current === theme.id} />
        ))}
      </div>
    </fieldset>
  );
}

function ThemeOption({ theme, selected }: { theme: Theme; selected: boolean }) {
  const [background, text, accent] = theme.swatch;
  return (
    <label
      className={`flex cursor-pointer items-start gap-3 rounded-lg border p-3 has-[:focus-visible]:outline has-[:focus-visible]:outline-2 has-[:focus-visible]:outline-accent ${
        selected ? "border-accent" : "border-border hover:border-muted"
      }`}
    >
      <input
        type="radio"
        name="theme"
        value={theme.id}
        checked={selected}
        onChange={() => chooseTheme(theme.id)}
        className="sr-only"
      />
      <span
        aria-hidden="true"
        className="flex h-12 w-16 shrink-0 flex-col justify-center gap-1 rounded-md border border-border px-2"
        style={{ background: theme.id === "system" ? `linear-gradient(135deg, ${background} 50%, ${text} 50%)` : background }}
      >
        {theme.id !== "system" && (
          <>
            <span className="block h-1 w-9 rounded-full" style={{ background: text }} />
            <span className="block h-1 w-6 rounded-full" style={{ background: text, opacity: 0.6 }} />
            <span className="block h-1.5 w-4 rounded-full" style={{ background: accent }} />
          </>
        )}
      </span>
      <span className="min-w-0">
        <span className="flex items-center gap-2 font-medium">
          {theme.label}
          {selected && <span className="text-xs font-normal text-accent">Selected</span>}
        </span>
        <span className="mt-0.5 block text-sm text-muted">{theme.description}</span>
      </span>
    </label>
  );
}
