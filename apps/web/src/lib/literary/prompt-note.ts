/**
 * The prompt a poem was started from (PRD LIT-09), shown above the editor until the writer
 * dismisses it. Kept in this tab's session storage, never in the poem.
 */
export interface PromptNote {
  title: string;
  prompt: string;
}

const key = (poemId: string) => `verse:prompt:${poemId}`;

export function savePromptNote(poemId: string, note: PromptNote) {
  try {
    sessionStorage.setItem(key(poemId), JSON.stringify(note));
  } catch {
    // Storage full or blocked: the poem still opens, just without the prompt.
  }
}

export function readPromptNote(poemId: string): PromptNote | null {
  try {
    const raw = sessionStorage.getItem(key(poemId));
    return raw ? (JSON.parse(raw) as PromptNote) : null;
  } catch {
    return null;
  }
}

export function clearPromptNote(poemId: string) {
  try {
    sessionStorage.removeItem(key(poemId));
  } catch {
    // Nothing to clear.
  }
}
