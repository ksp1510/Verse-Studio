export type WordPart = { type: "same" | "removed" | "added"; text: string };

export type DiffLine =
  | { type: "same" | "removed" | "added"; text: string }
  /** A line rewritten in place: the words removed and added within it. */
  | { type: "changed"; before: string; after: string; parts: WordPart[] };

/** The longest-common-subsequence walk shared by lines and words. */
function lcsDiff<T>(a: T[], b: T[]): { type: "same" | "removed" | "added"; item: T }[] {
  const lcs: number[][] = Array.from({ length: a.length + 1 }, () => new Array<number>(b.length + 1).fill(0));
  for (let i = a.length - 1; i >= 0; i--) {
    for (let j = b.length - 1; j >= 0; j--) {
      lcs[i][j] = a[i] === b[j] ? lcs[i + 1][j + 1] + 1 : Math.max(lcs[i + 1][j], lcs[i][j + 1]);
    }
  }
  const out: { type: "same" | "removed" | "added"; item: T }[] = [];
  let i = 0;
  let j = 0;
  while (i < a.length && j < b.length) {
    if (a[i] === b[j]) {
      out.push({ type: "same", item: a[i] });
      i++;
      j++;
    } else if (lcs[i + 1][j] >= lcs[i][j + 1]) {
      out.push({ type: "removed", item: a[i++] });
    } else {
      out.push({ type: "added", item: b[j++] });
    }
  }
  while (i < a.length) out.push({ type: "removed", item: a[i++] });
  while (j < b.length) out.push({ type: "added", item: b[j++] });
  return out;
}

/** Words and the spaces after them, so joining the parts gives the line back. */
function words(line: string): string[] {
  return line.match(/\S+\s*|\s+/g) ?? [];
}

/** Word-level changes within one line; neighbouring parts of the same kind are merged. */
export function diffWords(before: string, after: string): WordPart[] {
  const parts: WordPart[] = [];
  for (const { type, item } of lcsDiff(words(before), words(after))) {
    const last = parts[parts.length - 1];
    if (last && last.type === type) last.text += item;
    else parts.push({ type, text: item });
  }
  return parts;
}

/**
 * What a proposed revision changes, line by line (PRD LIT-04). Where lines were removed
 * and others added in their place, they're paired as changed lines with their words
 * marked, which reads better for a poem than a block of old lines then new ones.
 * Beyond MAX lines it falls back to "all removed, all added".
 */
export function diffLines(before: string, after: string): DiffLine[] {
  const a = before.split("\n");
  const b = after.split("\n");
  if (a.length * b.length > MAX * MAX) {
    return [...a.map((text) => ({ type: "removed" as const, text })), ...b.map((text) => ({ type: "added" as const, text }))];
  }
  const raw = lcsDiff(a, b);
  const out: DiffLine[] = [];
  let k = 0;
  while (k < raw.length) {
    if (raw[k].type === "same") {
      out.push({ type: "same", text: raw[k++].item });
      continue;
    }
    const removed: string[] = [];
    const added: string[] = [];
    while (k < raw.length && raw[k].type !== "same") {
      (raw[k].type === "removed" ? removed : added).push(raw[k].item);
      k++;
    }
    const paired = Math.min(removed.length, added.length);
    for (let p = 0; p < paired; p++) {
      const parts = diffWords(removed[p], added[p]);
      // Mostly different: show it as a removed line and an added one.
      const kept = parts.filter((x) => x.type === "same").reduce((n, x) => n + x.text.trim().length, 0);
      if (kept * 3 < Math.max(removed[p].length, added[p].length)) {
        out.push({ type: "removed", text: removed[p] }, { type: "added", text: added[p] });
      } else {
        out.push({ type: "changed", before: removed[p], after: added[p], parts });
      }
    }
    removed.slice(paired).forEach((text) => out.push({ type: "removed", text }));
    added.slice(paired).forEach((text) => out.push({ type: "added", text }));
  }
  return out;
}

const MAX = 600;

export function hasChanges(diff: DiffLine[]): boolean {
  return diff.some((line) => line.type !== "same");
}
