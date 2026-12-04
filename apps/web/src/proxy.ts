import { NextResponse, type NextRequest } from "next/server";

/** Must match server.servlet.session.cookie.name in the API configuration. */
export const SESSION_COOKIE = "VS_SESSION";

/**
 * Optimistic check only: sends visitors without a session cookie to /login.
 * Real authorization happens in the API on every request; an expired session
 * is caught by the app shell when /auth/me returns 401.
 */
export function proxy(request: NextRequest) {
  if (request.cookies.has(SESSION_COOKIE)) return NextResponse.next();

  const loginUrl = new URL("/login", request.url);
  const target = request.nextUrl.pathname + request.nextUrl.search;
  if (target !== "/") loginUrl.searchParams.set("next", target);
  return NextResponse.redirect(loginUrl);
}

export const config = {
  // Everything except the login page, the API pass-through, static assets and
  // the service worker (its script must never be a redirect).
  matcher: ["/((?!login|api|_next/static|_next/image|favicon.ico|sw.js).*)"],
};
