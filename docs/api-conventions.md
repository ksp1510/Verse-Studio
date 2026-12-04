# API conventions

Applies to every endpoint under `/api/v1` (TDD §12).

## Envelope

Every JSON response, success or failure:

```json
{ "success": true, "data": { }, "error": null, "timestamp": "2026-12-04T10:00:00Z" }
```

```json
{
  "success": false,
  "data": null,
  "error": {
    "code": "VALIDATION_FAILED",
    "message": "Some fields are invalid.",
    "details": [{ "field": "title", "message": "must not be blank" }],
    "requestId": "8f0c..."
  },
  "timestamp": "2026-12-04T10:00:00Z"
}
```

`204 No Content` responses have no body.

## Error codes

| Code | HTTP | Meaning |
| --- | --- | --- |
| `VALIDATION_FAILED` | 400 | Body or parameters failed validation; see `details`. |
| `MALFORMED_REQUEST` | 400 | Unreadable JSON, wrong parameter type, missing parameter. |
| `UNAUTHENTICATED` | 401 | No valid session. |
| `INVALID_CREDENTIALS` | 401 | Login failed. Same message for unknown email and wrong password. |
| `FORBIDDEN` | 403 | Authenticated but not allowed. |
| `CSRF_INVALID` | 403 | Missing or stale CSRF token; fetch a new one and retry once. |
| `NOT_FOUND` | 404 | No such resource, or it belongs to another user. |
| `METHOD_NOT_ALLOWED` | 405 | |
| `REVISION_CONFLICT` | 409 | `expectedRevision` is stale. The server keeps both versions. |
| `UNSUPPORTED_MEDIA_TYPE` | 415 | Send `application/json`. |
| `TOO_MANY_ATTEMPTS` | 429 | Login throttled. |
| `INTERNAL_ERROR` | 500 | Unexpected; report the `requestId`. |

Codes are stable: add new ones, never repurpose.

## Request IDs

Every response carries `X-Request-Id`. A well-formed incoming `X-Request-Id` (8–64 characters of `A-Z a-z 0-9 . _ -`) is reused. The ID is in every log line and in `error.requestId`.

## Rules for new endpoints

- Controllers return `ApiResponse<T>` and delegate to an application service. No business logic in controllers.
- Throw `DomainException` subclasses for expected failures; never build error responses by hand.
- Exception messages reach the client: no poem text, secrets or internals.
- Lists return `PageResponse<T>` (`items, page, size, totalItems, totalPages`).
- Mutations of revisioned content take `expectedRevision` and throw `RevisionConflictException` on mismatch.
- Every query filters by the authenticated owner's `userId`. A resource owned by someone else is `NOT_FOUND`.
- Logs never contain request bodies or query strings.

## Authentication endpoints

| Method | Path | Auth | Notes |
| --- | --- | --- | --- |
| GET | `/api/v1/auth/csrf` | none | Issues the `XSRF-TOKEN` cookie. |
| POST | `/api/v1/auth/login` | CSRF | `{email, password}` → current user; sets `VS_SESSION`. |
| GET | `/api/v1/auth/me` | session | Current user. |
| POST | `/api/v1/auth/logout` | session + CSRF | 204. |
| GET | `/actuator/health` | none | `{"status":"UP"}`. |
