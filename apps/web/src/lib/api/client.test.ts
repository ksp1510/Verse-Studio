import { afterEach, describe, expect, it, vi } from "vitest";
import { ApiError, apiFetch, readCookie } from "./client";

function jsonResponse(status: number, body: unknown, headers: Record<string, string> = {}) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json", ...headers },
  });
}

afterEach(() => {
  vi.unstubAllGlobals();
  document.cookie = "XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT; path=/";
});

describe("readCookie", () => {
  it("finds a cookie among several and decodes it", () => {
    expect(readCookie("XSRF-TOKEN", "a=1; XSRF-TOKEN=abc%3D%3D; b=2")).toBe("abc==");
  });

  it("returns undefined when absent", () => {
    expect(readCookie("XSRF-TOKEN", "a=1")).toBeUndefined();
  });
});

describe("apiFetch", () => {
  it("unwraps the data of a successful envelope", async () => {
    const fetchMock = vi.fn().mockResolvedValue(
      jsonResponse(200, { success: true, data: { id: "1" }, error: null, timestamp: "now" }),
    );
    vi.stubGlobal("fetch", fetchMock);

    await expect(apiFetch("/auth/me")).resolves.toEqual({ id: "1" });
    expect(fetchMock).toHaveBeenCalledWith("/api/v1/auth/me", expect.objectContaining({ credentials: "same-origin" }));
  });

  it("sends the CSRF header on mutations but not on reads", async () => {
    document.cookie = "XSRF-TOKEN=token-123; path=/";
    const fetchMock = vi
      .fn()
      .mockImplementation(() => Promise.resolve(jsonResponse(200, { success: true, data: null, error: null, timestamp: "" })));
    vi.stubGlobal("fetch", fetchMock);

    await apiFetch("/poems", { method: "POST", body: { title: "Rain" } });
    await apiFetch("/poems");

    const postHeaders = fetchMock.mock.calls[0][1].headers as Headers;
    const getHeaders = fetchMock.mock.calls[1][1].headers as Headers;
    expect(postHeaders.get("X-XSRF-TOKEN")).toBe("token-123");
    expect(postHeaders.get("Content-Type")).toBe("application/json");
    expect(fetchMock.mock.calls[0][1].body).toBe(JSON.stringify({ title: "Rain" }));
    expect(getHeaders.has("X-XSRF-TOKEN")).toBe(false);
  });

  it("sends FormData as-is so the browser sets the multipart boundary", async () => {
    document.cookie = "XSRF-TOKEN=t; path=/";
    const fetchMock = vi.fn().mockResolvedValue(jsonResponse(200, { success: true, data: 1, error: null, timestamp: "" }));
    vi.stubGlobal("fetch", fetchMock);
    const form = new FormData();
    form.append("file", new Blob(["x"]), "backup.zip");

    await apiFetch("/imports/diaro", { method: "POST", body: form });

    const init = fetchMock.mock.calls[0][1];
    expect(init.body).toBe(form);
    expect((init.headers as Headers).has("Content-Type")).toBe(false);
    expect((init.headers as Headers).get("X-XSRF-TOKEN")).toBe("t");
  });

  it("fetches a CSRF token first when the cookie is missing", async () => {
    const fetchMock = vi.fn().mockImplementation((url: string) => {
      if (url === "/api/v1/auth/csrf") {
        document.cookie = "XSRF-TOKEN=fresh-token; path=/";
        return Promise.resolve(jsonResponse(200, { success: true, data: { headerName: "X-XSRF-TOKEN" }, error: null, timestamp: "" }));
      }
      return Promise.resolve(jsonResponse(200, { success: true, data: { ok: true }, error: null, timestamp: "" }));
    });
    vi.stubGlobal("fetch", fetchMock);

    await apiFetch("/auth/login", { method: "POST", body: {} });

    expect(fetchMock.mock.calls.map((c) => c[0])).toEqual(["/api/v1/auth/csrf", "/api/v1/auth/login"]);
    expect((fetchMock.mock.calls[1][1].headers as Headers).get("X-XSRF-TOKEN")).toBe("fresh-token");
  });

  it("refreshes the token and retries once when the server rejects it", async () => {
    document.cookie = "XSRF-TOKEN=stale; path=/";
    const csrfRejected = {
      success: false,
      data: null,
      error: { code: "CSRF_INVALID", message: "expired" },
      timestamp: "",
    };
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce(jsonResponse(403, csrfRejected))
      .mockImplementationOnce(() => {
        document.cookie = "XSRF-TOKEN=renewed; path=/";
        return Promise.resolve(jsonResponse(200, { success: true, data: null, error: null, timestamp: "" }));
      })
      .mockResolvedValueOnce(jsonResponse(200, { success: true, data: "saved", error: null, timestamp: "" }));
    vi.stubGlobal("fetch", fetchMock);

    await expect(apiFetch("/poems", { method: "POST", body: {} })).resolves.toBe("saved");
    expect((fetchMock.mock.calls[2][1].headers as Headers).get("X-XSRF-TOKEN")).toBe("renewed");
  });

  it("does not retry a second CSRF rejection", async () => {
    document.cookie = "XSRF-TOKEN=stale; path=/";
    const csrfRejected = () =>
      jsonResponse(403, { success: false, data: null, error: { code: "CSRF_INVALID", message: "expired" }, timestamp: "" });
    const fetchMock = vi.fn().mockImplementation((url: string) =>
      Promise.resolve(url === "/api/v1/auth/csrf" ? jsonResponse(200, { success: true, data: null, error: null, timestamp: "" }) : csrfRejected()),
    );
    vi.stubGlobal("fetch", fetchMock);

    const error = (await apiFetch("/poems", { method: "POST", body: {} }).catch((e: unknown) => e)) as ApiError;
    expect(error.code).toBe("CSRF_INVALID");
    expect(fetchMock).toHaveBeenCalledTimes(3);
  });

  it("turns an error envelope into an ApiError with its details", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue(
        jsonResponse(409, {
          success: false,
          data: null,
          error: { code: "REVISION_CONFLICT", message: "Changed elsewhere", details: [], requestId: "req-1" },
          timestamp: "",
        }),
      ),
    );

    document.cookie = "XSRF-TOKEN=t; path=/";
    const error = await apiFetch("/poems/1", { method: "PUT", body: {} }).catch((e: unknown) => e);
    expect(error).toBeInstanceOf(ApiError);
    expect(error).toMatchObject({ status: 409, code: "REVISION_CONFLICT", requestId: "req-1" });
    expect((error as ApiError).isConflict).toBe(true);
  });

  it("reports a network failure as status 0", async () => {
    vi.stubGlobal("fetch", vi.fn().mockRejectedValue(new TypeError("Failed to fetch")));
    const error = (await apiFetch("/auth/me").catch((e: unknown) => e)) as ApiError;
    expect(error.isNetworkError).toBe(true);
  });

  it("handles a non-JSON error body", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(new Response("Bad gateway", { status: 502 })));
    const error = (await apiFetch("/auth/me").catch((e: unknown) => e)) as ApiError;
    expect(error).toMatchObject({ status: 502, code: "UNEXPECTED_RESPONSE" });
  });

  it("returns undefined for 204 No Content", async () => {
    document.cookie = "XSRF-TOKEN=t; path=/";
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(new Response(null, { status: 204 })));
    await expect(apiFetch("/auth/logout", { method: "POST" })).resolves.toBeUndefined();
  });
});
