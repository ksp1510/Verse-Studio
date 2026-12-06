import type { NextConfig } from "next";

/**
 * The browser only ever talks to this Next.js origin. Requests under /api are
 * forwarded to the Spring Boot API, so the session and CSRF cookies are
 * first-party and no CORS configuration is needed. The address is written into
 * the build, so it must be set when `next build` runs. When the API has a public
 * address, proxy.ts adds a shared secret to each forwarded request.
 */
// On Vercel: the API's public Render address, e.g. https://verse-api.onrender.com.
const apiOrigin = process.env.VERSE_API_ORIGIN ?? "http://localhost:8080";

const nextConfig: NextConfig = {
  cacheComponents: true,
  partialPrefetching: true,
  poweredByHeader: false,
  turbopack: {
    rules: {
      "*.css": {
        loaders: ["@tailwindcss/turbopack"],
        as: "*.css",
      },
    },
  },
  async rewrites() {
    return [{ source: "/api/:path*", destination: `${apiOrigin}/api/:path*` }];
  },
  async headers() {
    return [
      {
        source: "/:path*",
        headers: [
          { key: "X-Content-Type-Options", value: "nosniff" },
          { key: "Referrer-Policy", value: "strict-origin-when-cross-origin" },
          { key: "X-Frame-Options", value: "DENY" },
          { key: "Permissions-Policy", value: "camera=(), microphone=(), geolocation=()" },
        ],
      },
      {
        // Browsers check the service worker for updates on each visit; never let a cache answer.
        source: "/sw.js",
        headers: [{ key: "Cache-Control", value: "no-cache, no-store, must-revalidate" }],
      },
    ];
  },
};

export default nextConfig;
