"use client";

import { useState, type FormEvent, type KeyboardEvent } from "react";

interface Props {
  onSend: (message: string, thinkHarder: boolean) => void;
  /** Why it can't be used right now; shown instead of sending. */
  disabledReason?: string;
  busy?: boolean;
  placeholder?: string;
  autoFocus?: boolean;
}

export const MAX_MESSAGE = 8000;

/** The companion's message box: Enter sends, Shift+Enter starts a new line. */
export function MessageBox({ onSend, disabledReason, busy = false, placeholder, autoFocus }: Props) {
  const [text, setText] = useState("");
  const [thinkHarder, setThinkHarder] = useState(false);
  const disabled = Boolean(disabledReason);
  const canSend = !disabled && !busy && text.trim().length > 0;

  function submit(event?: FormEvent) {
    event?.preventDefault();
    if (!canSend) return;
    onSend(text.trim(), thinkHarder);
    setText("");
    setThinkHarder(false);
  }

  function onKeyDown(event: KeyboardEvent<HTMLTextAreaElement>) {
    if (event.key === "Enter" && !event.shiftKey && !event.nativeEvent.isComposing) {
      event.preventDefault();
      submit();
    }
  }

  return (
    <form onSubmit={submit} className="rounded-lg border border-border bg-surface p-3 focus-within:border-accent focus-within:ring-2 focus-within:ring-accent/30">
      <label htmlFor="companion-message" className="sr-only">
        Message the companion
      </label>
      <textarea
        id="companion-message"
        value={text}
        onChange={(e) => setText(e.target.value.slice(0, MAX_MESSAGE))}
        onKeyDown={onKeyDown}
        rows={2}
        disabled={disabled}
        autoFocus={autoFocus}
        placeholder={disabled ? disabledReason : (placeholder ?? "Ask about your poems and collections…")}
        // The whole box shows focus (focus-within above); inline so the global :focus-visible rule doesn't draw a second ring.
        style={{ outline: "none" }}
        className="block max-h-60 min-h-12 w-full resize-y bg-transparent placeholder:text-muted disabled:cursor-not-allowed"
      />
      <div className="mt-2 flex flex-wrap items-center justify-between gap-2 text-sm">
        <label className="flex items-center gap-2 text-muted" title="Uses a stronger model: slower, and costs a little more">
          <input
            type="checkbox"
            checked={thinkHarder}
            disabled={disabled}
            onChange={(e) => setThinkHarder(e.target.checked)}
          />
          Think harder
        </label>
        <button
          type="submit"
          disabled={!canSend}
          className="rounded-md bg-accent px-3 py-1.5 font-medium text-accent-foreground disabled:opacity-50"
        >
          {busy ? "Answering…" : "Send"}
        </button>
      </div>
      {disabled && <p className="mt-2 text-sm text-muted">{disabledReason}</p>}
    </form>
  );
}
