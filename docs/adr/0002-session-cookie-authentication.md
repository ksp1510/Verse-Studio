# ADR 0002: Session-cookie authentication for the single owner

- Status: Accepted
- Date: 2026-12-04
- Resolves: TDD §19 "Authentication mechanism, session lifecycle, and recovery" (recovery still open)

## Context

There is exactly one account. TDD §14 asks for HttpOnly, Secure, SameSite cookies, no long-lived tokens in browser storage, and no public registration.

## Decision

- **Login:** `POST /api/v1/auth/login` with JSON `{email, password}`, handled by Spring Security's `AuthenticationManager`, passwords hashed with the delegating encoder (bcrypt by default).
- **Session:** server-side, stored in MongoDB through `org.mongodb:mongodb-spring-session` (Spring Boot 4 no longer auto-configures it; MongoDB maintains it). Cookie `VS_SESSION`: HttpOnly, Secure (except local dev), SameSite=Lax, path `/`. Idle timeout 8 hours (`verse.security.session-idle-timeout`).
- **Same origin:** the browser only talks to the Next.js origin; Next.js rewrites `/api/*` to the API. No CORS configuration exists.
- **CSRF:** Spring Security SPA mode. `XSRF-TOKEN` cookie readable by JavaScript, echoed in the `X-XSRF-TOKEN` header. `GET /api/v1/auth/csrf` issues it; the web client fetches it automatically and retries once on `CSRF_INVALID`.
- **On login:** session ID and CSRF token rotate (fixation protection).
- **Logout:** `POST /api/v1/auth/logout` invalidates the session (204).
- **Owner account:** created on first start from `VERSE_OWNER_EMAIL` / `VERSE_OWNER_PASSWORD` (12+ characters) when no user exists. It is never modified by startup code afterwards.
- **Brute force:** 5 failed logins from one client address lock that address for 15 minutes (in memory). Keyed by address so a stranger can't lock the owner out everywhere.
- **Audit:** login success, failure, lockout, logout and owner creation are written to `audit_logs`, without passwords or content.

## Consequences

- Simple and secure for one user, no token refresh logic, sessions survive API restarts.
- The iOS app will need either the same cookie session (through `URLSession` cookie storage) or a token flow added later; decide in phase 10.
- The login limiter is per-instance; move it to MongoDB if the API is ever scaled out.
- Still open: account recovery (planned: CLI or env-based password reset run by the owner) and TOTP two-factor.
