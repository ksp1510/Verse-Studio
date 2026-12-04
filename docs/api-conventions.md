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
| `INVALID_IMPORT_FILE` | 400 | An uploaded backup can't be read; `message` says what to export instead. |
| `UNAUTHENTICATED` | 401 | No valid session. |
| `INVALID_CREDENTIALS` | 401 | Login failed. Same message for unknown email and wrong password. |
| `FORBIDDEN` | 403 | Authenticated but not allowed. |
| `CSRF_INVALID` | 403 | Missing or stale CSRF token; fetch a new one and retry once. |
| `NOT_FOUND` | 404 | No such resource, or it belongs to another user. |
| `METHOD_NOT_ALLOWED` | 405 | |
| `REVISION_CONFLICT` | 409 | `expectedRevision` is stale. The server keeps both versions. |
| `PAYLOAD_TOO_LARGE` | 413 | Upload over 50 MB. |
| `UNSUPPORTED_MEDIA_TYPE` | 415 | Send `application/json` (or `multipart/form-data` for uploads). |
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

## Poem endpoints

All require a session; mutations also need the CSRF header.

| Method | Path | Notes |
| --- | --- | --- |
| POST | `/api/v1/poems` | `{title?, body?, language?, status?, tags?}` → 201 poem. Title and body may be omitted to start an empty poem. |
| GET | `/api/v1/poems` | Library list → `PageResponse<PoemSummary>`. Query: `q` (case-insensitive substring of title or body), `status`, `tag`, `language`, `trashed` (default false), `sort` (`updated` \| `written` \| `title`), `page`, `size` (1–100, default 20). |
| GET | `/api/v1/poems/tags` | Tags in use outside the trash, alphabetical. |
| GET | `/api/v1/poems/{id}` | Full poem, including one in the trash. |
| PUT | `/api/v1/poems/{id}` | `{title, body, language, status, tags, expectedRevision}` replaces the editable fields. 409 `REVISION_CONFLICT` if stale. |
| DELETE | `/api/v1/poems/{id}` | Moves to the trash (204). `?permanent=true` deletes a poem already in the trash, with its versions. |
| POST | `/api/v1/poems/{id}/restore` | Takes a poem out of the trash. |
| GET | `/api/v1/poems/{id}/export` | Downloads the poem. `format` `md` (default) or `txt`; `tz` an IANA time zone such as `Asia/Kolkata` for dates (default UTC). |
| GET | `/api/v1/poems/export` | Every poem outside the trash as a zip, one file per poem named `YYYY-MM-DD title.md`. Same `format` and `tz`. |
| GET | `/api/v1/poems/{id}/versions` | Newest first → `PageResponse<VersionSummary>` (`size` default 50). |
| POST | `/api/v1/poems/{id}/versions` | `{label?}` saves the current text as a MANUAL version → 201. |
| GET | `/api/v1/poems/{id}/versions/{versionId}` | Full version text. |
| POST | `/api/v1/poems/{id}/versions/{versionId}/restore` | `{expectedRevision}` puts that version's title and body back → poem. |

Field rules: title ≤ 200 characters, body ≤ 100,000, up to 20 tags of ≤ 40 characters (trimmed, lower-cased, de-duplicated), `language` a code such as `en`, `gu`, `hi`, `status` one of `DRAFT`, `REVISING`, `FINISHED`. Line endings are stored as `\n`.

Exports are the only responses that aren't the JSON envelope (errors still are): `Content-Disposition: attachment` with a UTF-8 file name, `Cache-Control: no-store`. Markdown has YAML front matter (`title`, `written`, `status`, `language`, `tags`), hard line breaks so every line survives rendering, and escaped line starts that Markdown would read as lists or headings. PDF is made in the browser from `/print/poems/{id}`, which shapes Gujarati and Devanagari correctly.

Every save increments `revision`, including moving to and from the trash.

`writtenAt` is when the poem was written: its creation time, or the original date of an imported poem. `sort=written` orders by it, newest first.

Versions are never lost silently:

- **AUTO**: before an edit changes the text, the previous text is saved if the newest version is older than `verse.poems.auto-version-interval` (default 10 minutes).
- **MANUAL**: saved by the writer.
- **BEFORE_RESTORE**: the text just before a restore, unless the newest version already holds it.
- **CONFLICT**: the text of an edit rejected with 409, so the writer can recover it.

## Import endpoints

| Method | Path | Notes |
| --- | --- | --- |
| POST | `/api/v1/imports/diaro` | `multipart/form-data` with the backup in `file` (Diaro's unencrypted `.zip`, or `DiaroBackup.xml`). `dryRun` defaults to `true`: the report without saving. Returns `{dryRun, imported, alreadyImported, skipped, items[]}`; each item has `action` `IMPORT` \| `ALREADY_IMPORTED` \| `SKIP` and a `reason` when skipped. |

Diaro rules: empty, archived and prose entries (average line over 150 characters) are skipped. Imported poems keep the Diaro date as `writtenAt`, Diaro tags and folder become tags (without "poems"), "posted" makes the status `FINISHED`, and the language comes from the script. Each poem remembers its Diaro entry, so importing the same or a newer backup never duplicates a poem, even one edited or trashed since. Encrypted backups (`.denc`) are rejected.
