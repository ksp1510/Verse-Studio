import { NextResponse, type NextRequest } from "next/server";

/** Must match server.servlet.session.cookie.name in the API configuration. */
export const SESSION_COOKIE = "VS_SESSION";

/** Must match ProxySecretFilter in the API. */
export const PROXY_SECRET_HEADER = "x-verse-proxy-secret";
export const CLIENT_IP_HEADER = "x-verse-client-ip";

/**
 * Pages: an optimistic check only, sending visitors without a session cookie to /login.
 * Real authorization happens in the API on every request; an expired session is caught
 * by the app shell when /auth/me returns 401.
 *
 * /api (forwarded to the API by next.config.ts): when the API has a public address
 * (VERSE_PROXY_SECRET set, as on Vercel + Render), adds the shared secret and the
 * visitor's address, so the API serves only this app and throttles per visitor.
 */
export function proxy(request: NextRequest) {
  if (request.nextUrl.pathname.startsWith("/api/")) return forwardToApi(request);

  if (request.cookies.has(SESSION_COOKIE)) return NextResponse.next();

  const loginUrl = new URL("/login", request.url);
  const target = request.nextUrl.pathname + request.nextUrl.search;
  if (target !== "/") loginUrl.searchParams.set("next", target);
  return NextResponse.redirect(loginUrl);
}

function forwardToApi(request: NextRequest) {
  const headers = new Headers(request.headers);
  // Never pass on values a browser sent itself.
  headers.delete(PROXY_SECRET_HEADER);
  headers.delete(CLIENT_IP_HEADER);

  const secret = process.env.VERSE_PROXY_SECRET;
  if (secret) {
    headers.set(PROXY_SECRET_HEADER, secret);
    const ip = visitorAddress(request);
    if (ip) headers.set(CLIENT_IP_HEADER, ip);
  }
  return NextResponse.next({ request: { headers } });
}

/**
 * Vercel sets x-real-ip and x-forwarded-for to the visitor's address, replacing any the
 * browser sent. Only used with VERSE_PROXY_SECRET, which is only set on such a host.
 */
function visitorAddress(request: NextRequest): string | undefined {
  const realIp = request.headers.get("x-real-ip")?.trim();
  if (realIp) return realIp;
  return request.headers.get("x-forwarded-for")?.split(",")[0]?.trim() || undefined;
}

export const config = {
  // Pages: everything except the login page, static assets and the service worker (its
  // script must never be a redirect). Plus the API pass-through, for the headers above.
  matcher: ["/((?!login|api|_next/static|_next/image|favicon.ico|sw.js).*)", "/api/:path*"],
};
