import type { ApiEnvelope, FieldViolation } from "./types";

export const API_BASE = "/api/v1";
export const CSRF_COOKIE = "XSRF-TOKEN";
export const CSRF_HEADER = "X-XSRF-TOKEN";

const SAFE_METHODS = new Set(["GET", "HEAD", "OPTIONS"]);

/** Error thrown for any non-successful API call, network failure included. */
export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly code: string,
    message: string,
    readonly details: FieldViolation[] = [],
    readonly requestId?: string,
  ) {
    super(message);
    this.name = "ApiError";
  }

  get isUnauthorized() {
    return this.status === 401;
  }

  /** 409: the server copy changed since the client's base revision. */
  get isConflict() {
    return this.status === 409;
  }

  /** status 0: the request never reached the API (offline, DNS, CORS...). */
  get isNetworkError() {
    return this.status === 0;
  }
}

export function readCookie(name: string, cookieString = globalThis.document?.cookie ?? ""): string | undefined {
  for (const part of cookieString.split(";")) {
    const [rawKey, ...rest] = part.trim().split("=");
    if (rawKey === name) return decodeURIComponent(rest.join("="));
  }
  return undefined;
}

export interface ApiRequestOptions extends Omit<RequestInit, "body"> {
  body?: unknown;
}

let csrfRequest: Promise<void> | undefined;

/** Asks the API to issue a fresh XSRF-TOKEN cookie; concurrent callers share one request. */
export function refreshCsrfToken(): Promise<void> {
  csrfRequest ??= fetch(`${API_BASE}/auth/csrf`, { credentials: "same-origin", headers: { Accept: "application/json" } })
    .then(() => undefined)
    .catch(() => undefined)
    .finally(() => {
      csrfRequest = undefined;
    });
  return csrfRequest;
}

/** The CSRF token for a state-changing request, fetched when missing. */
export async function csrfToken(): Promise<string | undefined> {
  const existing = readCookie(CSRF_COOKIE);
  if (existing) return existing;
  await refreshCsrfToken();
  return readCookie(CSRF_COOKIE);
}

/**
 * Calls the Verse Studio API and unwraps the response envelope.
 * State-changing requests carry the CSRF header; the token is fetched when
 * missing, and the request is retried once if the server rejects the token.
 */
export async function apiFetch<T>(path: string, options: ApiRequestOptions = {}): Promise<T> {
  return send<T>(path, options, true);
}

async function send<T>(path: string, options: ApiRequestOptions, allowCsrfRetry: boolean): Promise<T> {
  const method = (options.method ?? "GET").toUpperCase();
  const headers = new Headers(options.headers);
  headers.set("Accept", "application/json");

  let body: BodyInit | undefined;
  if (options.body instanceof FormData) {
    body = options.body; // the browser sets the multipart Content-Type with its boundary
  } else if (options.body !== undefined) {
    headers.set("Content-Type", "application/json");
    body = JSON.stringify(options.body);
  }

  const mutating = !SAFE_METHODS.has(method);
  if (mutating) {
    const token = await csrfToken();
    if (token) headers.set(CSRF_HEADER, token);
  }

  let response: Response;
  try {
    response = await fetch(`${API_BASE}${path}`, {
      ...options,
      method,
      headers,
      body,
      credentials: "same-origin",
    });
  } catch {
    throw new ApiError(0, "NETWORK_ERROR", "Could not reach the server.");
  }

  const requestId = response.headers.get("X-Request-Id") ?? undefined;

  if (response.status === 204) return undefined as T;

  let envelope: ApiEnvelope<T> | undefined;
  try {
    envelope = (await response.json()) as ApiEnvelope<T>;
  } catch {
    envelope = undefined;
  }

  if (!response.ok || !envelope?.success) {
    const error = envelope?.error;
    if (mutating && allowCsrfRetry && response.status === 403 && error?.code === "CSRF_INVALID") {
      await refreshCsrfToken();
      return send<T>(path, options, false);
    }
    throw new ApiError(
      response.status,
      error?.code ?? "UNEXPECTED_RESPONSE",
      error?.message ?? `Request failed with status ${response.status}.`,
      error?.details ?? [],
      error?.requestId ?? requestId,
    );
  }

  return envelope.data as T;
}
