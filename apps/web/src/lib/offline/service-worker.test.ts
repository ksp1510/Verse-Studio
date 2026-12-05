import { readFileSync } from "node:fs";
import { join } from "node:path";
import vm from "node:vm";
import { describe, expect, it } from "vitest";

/**
 * Runs public/sw.js against fake Cache Storage and a fake network, the way a
 * browser would: install, then requests through its fetch handler.
 */
const ORIGIN = "https://verse.test";
const source = readFileSync(join(process.cwd(), "public/sw.js"), "utf8");

type Req = { url: string; method: string; mode: string; headers: Headers };
const keyOf = (r: string | Req) => new URL(typeof r === "string" ? r : r.url, ORIGIN).href;

class FakeCache {
  entries = new Map<string, Response>();
  async match(r: string | Req) {
    return this.entries.get(keyOf(r))?.clone();
  }
  async put(r: string | Req, response: Response) {
    this.entries.set(keyOf(r), response);
  }
  async keys() {
    return [...this.entries.keys()].map((url) => ({ url }));
  }
  async delete(r: string | Req) {
    return this.entries.delete(keyOf(r));
  }
  paths() {
    return [...this.entries.keys()].map((url) => new URL(url).pathname + new URL(url).search).sort();
  }
}

function page(html: string, init: { redirected?: boolean } = {}) {
  const response = new Response(html, { headers: { "content-type": "text/html; charset=utf-8" } });
  Object.defineProperty(response, "type", { value: "basic" });
  if (init.redirected) Object.defineProperty(response, "redirected", { value: true });
  return response;
}

const shell = (build: string, path: string) =>
  `<html><script src="/_next/static/chunks/${build}-main.js"></script><link href="/_next/static/css/${build}.css">` +
  `<script>self.__next_f.push([1,"\\"/_next/static/chunks/${build}-page.js\\""])</script>` +
  // Next.js's fallback shell for [id] pages fetches its content on load.
  (path.endsWith("/offline-shell") || /^\/write\/p/.test(path)
    ? `<script>self.__NEXT_CLIENT_RESUME=fetch(location.pathname+'?_rsc=r1',{credentials:'same-origin',headers:{'rsc': '1','next-router-prefetch': '1','next-router-segment-prefetch': '/_full'}})</script>`
    : "") +
  "</html>";

const RESUME = { rsc: "1", "next-router-prefetch": "1", "next-router-segment-prefetch": "/_full" };

function setup() {
  const cache = new FakeCache();
  const network = {
    online: true,
    signedIn: true,
    build: "b1",
    requests: [] as string[],
  };
  const fetch = async (r: string | Req, init?: { headers?: Record<string, string> }) => {
    const url = new URL(keyOf(r));
    network.requests.push(url.pathname + url.search);
    if (!network.online) throw new TypeError("Failed to fetch");
    if (url.pathname.startsWith("/_next/static/")) return new Response(`asset ${url.pathname}`);
    const headers = typeof r === "string" ? new Headers(init?.headers) : r.headers;
    if (headers.get("next-router-segment-prefetch") === "/_full") {
      const response = new Response(`content for ${url.pathname} (${network.build})`);
      Object.defineProperty(response, "type", { value: "basic" });
      return response;
    }
    if (!network.signedIn) return page("<html>sign in</html>", { redirected: true });
    if (url.pathname === "/missing") return new Response("nope", { status: 404, headers: { "content-type": "text/html" } });
    return page(`${shell(network.build, url.pathname)}<!-- ${url.pathname} -->`);
  };
  const handlers: Record<string, (event: unknown) => void> = {};
  const self = {
    location: { origin: ORIGIN },
    addEventListener: (type: string, handler: (event: unknown) => void) => (handlers[type] = handler),
    skipWaiting: async () => undefined,
    clients: { claim: async () => undefined },
  };
  const caches = {
    open: async () => cache,
    keys: async () => ["verse-app-v1"],
    delete: async () => true,
  };
  vm.runInNewContext(source, { self, caches, fetch, Response, Headers, URL, setTimeout, Date, JSON, Set, Promise });

  async function lifecycle(type: "install" | "message", data?: unknown) {
    const waits: Promise<unknown>[] = [];
    handlers[type]({ data, waitUntil: (p: Promise<unknown>) => waits.push(p) });
    await Promise.all(waits);
  }
  /** What the page gets: undefined when the worker lets the browser handle it. */
  async function request(path: string, mode = "cors", headers: Record<string, string> = {}): Promise<Response | undefined> {
    let answer: Promise<Response> | undefined;
    const req = { url: ORIGIN + path, method: "GET", mode, headers: new Headers(headers) };
    handlers.fetch({ request: req, respondWith: (p: Promise<Response>) => (answer = p) });
    return answer;
  }
  const navigate = (path: string) => request(path, "navigate");
  return { cache, network, lifecycle, request, navigate };
}

describe("service worker", () => {
  it("saves the app on install, then opens any poem or collection offline", async () => {
    const sw = setup();
    await sw.lifecycle("install");
    expect(sw.cache.paths()).toEqual([
      "/",
      "/__verse-sw/assets",
      "/_next/static/chunks/b1-main.js",
      "/_next/static/chunks/b1-page.js",
      "/_next/static/css/b1.css",
      "/collections",
      "/collections/offline-shell",
      "/collections/offline-shell?__verse-resume",
      "/companion",
      "/companion/offline-shell",
      "/companion/offline-shell?__verse-resume",
      "/library",
      "/write",
      "/write/offline-shell",
      "/write/offline-shell?__verse-resume",
    ]);

    sw.network.online = false;
    // Any poem or collection: the one saved shell, and the one saved content it loads.
    expect(await (await sw.navigate("/write/abc123"))!.text()).toContain("<!-- /write/offline-shell -->");
    expect(await (await sw.request("/write/abc123?_rsc=r1", "cors", RESUME))!.text()).toBe(
      "content for /write/offline-shell (b1)",
    );
    expect(await (await sw.navigate("/collections/local%3Ax"))!.text()).toContain("<!-- /collections/offline-shell -->");
    expect(await (await sw.navigate("/library?q=rain"))!.text()).toContain("<!-- /library -->");
    // Companion Home (recent work shows offline) and any conversation's page.
    expect(await (await sw.navigate("/"))!.text()).toContain("<!-- / -->");
    expect(await (await sw.navigate("/companion/c42"))!.text()).toContain("<!-- /companion/offline-shell -->");
    expect(await (await sw.request("/_next/static/chunks/b1-main.js"))!.text()).toBe("asset /_next/static/chunks/b1-main.js");
  });

  it("prefers the network for pages and keeps what arrives", async () => {
    const sw = setup();
    expect(await (await sw.navigate("/calendar"))!.text()).toContain("<!-- /calendar -->");
    // Any poem's page is the shared shell, kept once along with the content it loads.
    expect(await (await sw.navigate("/write/p1"))!.text()).toContain("<!-- /write/p1 -->");
    expect(await (await sw.request("/write/p1?_rsc=r1", "cors", RESUME))!.text()).toBe("content for /write/p1 (b1)");
    expect(sw.cache.paths()).toEqual(["/calendar", "/write/offline-shell", "/write/offline-shell?__verse-resume"]);
    expect(await (await sw.navigate("/missing"))!.status).toBe(404);
    expect(sw.cache.paths()).not.toContain("/missing");
  });

  it("explains a page that was never opened on this device", async () => {
    const sw = setup();
    sw.network.online = false;
    const response = (await sw.navigate("/calendar"))!;
    expect(response.status).toBe(503);
    expect(await response.text()).toContain("hasn't been opened on this device yet");
    // Not even the shell saved yet: same explanation for a poem.
    expect((await sw.navigate("/write/p1"))!.status).toBe(503);
  });

  it("never touches the API, page data, sign-in or print views", async () => {
    const sw = setup();
    expect(await sw.request("/api/v1/poems")).toBeUndefined();
    expect(await sw.request("/write/p1?_rsc=abc", "cors", { rsc: "1" })).toBeUndefined(); // in-app navigation
    expect(await sw.navigate("/api/v1/poems/export?format=md")).toBeUndefined();
    expect(await sw.navigate("/login")).toBeUndefined();
    expect(await sw.navigate("/print/poems/p1")).toBeUndefined();
  });

  it("saves nothing while signed out", async () => {
    const sw = setup();
    sw.network.signedIn = false;
    await sw.lifecycle("install");
    expect(sw.cache.paths()).toEqual([]);
    expect(await (await sw.navigate("/write"))!.text()).toContain("sign in");
    expect(sw.cache.paths()).toEqual([]);
  });

  it("swaps in a new build's files and drops the old ones", async () => {
    const sw = setup();
    await sw.lifecycle("install");
    sw.network.build = "b2";
    // A visit after the deploy asks for a refresh (the 10-minute throttle starts at 0 for a new worker).
    const fresh = setup();
    fresh.cache.entries = sw.cache.entries;
    fresh.network.build = "b2";
    await fresh.lifecycle("message", "refresh");
    const assets = fresh.cache.paths().filter((p) => p.startsWith("/_next"));
    expect(assets).toEqual(["/_next/static/chunks/b2-main.js", "/_next/static/chunks/b2-page.js", "/_next/static/css/b2.css"]);
  });

  it("keeps the previous build when going offline mid-refresh", async () => {
    const sw = setup();
    await sw.lifecycle("install");
    const again = setup();
    again.cache.entries = sw.cache.entries;
    again.network.online = false;
    await again.lifecycle("message", "refresh");
    expect(again.cache.paths()).toEqual(sw.cache.paths());
  });
});
