"use client";

import { useEffect, useRef, useState, type MouseEvent, type ReactNode } from "react";

/**
 * Below the md breakpoint the sidebar is hidden: this top bar shows the app's name,
 * the sync light and a Menu button that opens the same navigation and account
 * controls full-screen. Choosing a page, pressing Escape or Close shuts it.
 */
export function MobileBar({ status, children }: { status?: ReactNode; children: ReactNode }) {
  const [open, setOpen] = useState(false);
  const button = useRef<HTMLButtonElement>(null);

  useEffect(() => {
    if (!open) return;
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === "Escape") {
        setOpen(false);
        button.current?.focus();
      }
    };
    window.addEventListener("keydown", onKeyDown);
    // The page underneath shouldn't scroll while the menu covers it.
    const overflow = document.body.style.overflow;
    document.body.style.overflow = "hidden";
    return () => {
      window.removeEventListener("keydown", onKeyDown);
      document.body.style.overflow = overflow;
    };
  }, [open]);

  function closeOnLink(event: MouseEvent<HTMLDivElement>) {
    if ((event.target as HTMLElement).closest("a")) setOpen(false);
  }

  return (
    <div className="md:hidden">
      <header className="sticky top-0 z-30 flex h-14 items-center justify-between border-b border-border bg-surface px-4">
        <span className="font-serif text-lg">Verse Studio</span>
        <div className="flex items-center gap-4">
          {status}
          <button
            ref={button}
            type="button"
            aria-expanded={open}
            aria-controls="mobile-menu"
            onClick={() => setOpen((o) => !o)}
            className="rounded-md border border-border px-3 py-1 text-sm"
          >
            {open ? "Close" : "Menu"}
          </button>
        </div>
      </header>
      {open && (
        <div
          id="mobile-menu"
          className="fixed inset-x-0 bottom-0 top-14 z-30 flex flex-col overflow-y-auto bg-surface pt-4"
          onClick={closeOnLink}
        >
          {children}
        </div>
      )}
    </div>
  );
}
