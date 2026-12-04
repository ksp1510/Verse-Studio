/**
 * Returns a same-origin path to continue to after login, or "/".
 * Rejects absolute and protocol-relative URLs to prevent open redirects.
 */
export function safeRedirectPath(next: string | null | undefined): string {
  if (!next || !next.startsWith("/") || next.startsWith("//") || next.startsWith("/\\")) return "/";
  if (next === "/login" || next.startsWith("/login?") || next.startsWith("/api/")) return "/";
  return next;
}
