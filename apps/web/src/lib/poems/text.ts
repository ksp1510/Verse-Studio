/** Same rules as com.versestudio.poems.domain.PoemText, so the editor's counts match the library's. */
export function countWords(body: string): number {
  const trimmed = body.trim();
  return trimmed ? trimmed.split(/\s+/).length : 0;
}

/** Non-blank lines; stanza breaks are not lines. */
export function countLines(body: string): number {
  return body.split(/\r\n|\r|\n/).filter((line) => line.trim() !== "").length;
}
