"use client";

import { useState, type KeyboardEvent } from "react";

const MAX_TAGS = 20;
const MAX_TAG_LENGTH = 40;

export function normalizeTag(raw: string): string {
  return raw.trim().replace(/\s+/g, " ").toLowerCase().slice(0, MAX_TAG_LENGTH);
}

/** Tags as removable chips; Enter or comma adds what was typed. */
export function TagInput({
  tags,
  onChange,
  disabled,
}: {
  tags: string[];
  onChange: (tags: string[]) => void;
  disabled?: boolean;
}) {
  const [text, setText] = useState("");

  function add(raw: string) {
    const tag = normalizeTag(raw);
    setText("");
    if (!tag || tags.includes(tag) || tags.length >= MAX_TAGS) return;
    onChange([...tags, tag]);
  }

  function onKeyDown(event: KeyboardEvent<HTMLInputElement>) {
    if (event.key === "Enter" || event.key === ",") {
      event.preventDefault();
      add(text);
    } else if (event.key === "Backspace" && text === "" && tags.length > 0) {
      onChange(tags.slice(0, -1));
    }
  }

  return (
    <div className="flex flex-wrap items-center gap-1.5">
      {tags.map((tag) => (
        <span key={tag} className="inline-flex items-center gap-1 rounded-full bg-border/60 px-2 py-0.5 text-xs">
          {tag}
          {!disabled && (
            <button
              type="button"
              aria-label={`Remove tag ${tag}`}
              className="text-muted hover:text-foreground"
              onClick={() => onChange(tags.filter((t) => t !== tag))}
            >
              ×
            </button>
          )}
        </span>
      ))}
      {!disabled && tags.length < MAX_TAGS && (
        <input
          aria-label="Add a tag"
          placeholder={tags.length ? "Add tag" : "Add tags"}
          value={text}
          maxLength={MAX_TAG_LENGTH}
          onChange={(e) => setText(e.target.value)}
          onKeyDown={onKeyDown}
          onBlur={() => text && add(text)}
          className="min-w-20 flex-1 rounded bg-transparent px-1 py-0.5 text-xs outline-none placeholder:text-muted focus:bg-border/50"
        />
      )}
    </div>
  );
}
