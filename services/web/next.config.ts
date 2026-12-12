import path from "node:path";
import type { NextConfig } from "next";
import { securityHeaders } from "@platform/web-core/securityHeaders";

const nextConfig: NextConfig = {
  output: "standalone",
  // The shared core (packages/web-core, an npm workspace) ships TypeScript source: Next compiles it with the app.
  transpilePackages: ["@platform/web-core"],
  // The workspace root: the standalone output keeps the repo layout (.next/standalone/services/web/server.js).
  outputFileTracingRoot: path.join(__dirname, "..", ".."),
  poweredByHeader: false,
  // Metadata (title, description, canonical) always in <head>. By default Next 15 streams it into
  // <body> on dynamic pages such as /vi, where Search Console saw no canonical and kept /vi out of
  // the index as a duplicate. Our metadata is static, so blocking on it costs nothing.
  htmlLimitedBots: /.*/,
  async redirects() {
    // A routing-level 308: permanentRedirect() in the prerendered "/" page was served as a 307.
    return [{ source: "/", destination: "/vi", permanent: true }];
  },
  // The share card reads its fonts from disk at request time: ship them in the standalone output.
  outputFileTracingIncludes: { "/vi/chia-se/[shareId]/the.png": ["./src/fonts/**/*"] },
  async headers() {
    return [
      // First: a later rule that sets the same header (the no-referrer pages) overrides it.
      { source: "/:path*", headers: securityHeaders({ dev: process.env.NODE_ENV === "development" }) },
      {
        // The reset and verification pages carry a one-time token in their URL: never sent as a Referer.
        source: "/vi/dang-nhap/dat-lai-mat-khau",
        headers: [{ key: "Referrer-Policy", value: "no-referrer" }],
      },
      {
        source: "/vi/tai-khoan/xac-minh-email",
        headers: [{ key: "Referrer-Policy", value: "no-referrer" }],
      },
      {
        // The admin console: its user search carries emails and names in ?q=, so no page of it sends a Referer.
        source: "/vi/quan-tri/:path*",
        headers: [{ key: "Referrer-Policy", value: "no-referrer" }],
      },
      {
        // The public chart page: never cached (a revoked link must stop at once), never indexed.
        source: "/vi/chia-se/:shareId",
        headers: [
          { key: "Cache-Control", value: "no-store" },
          { key: "X-Robots-Tag", value: "noindex, nofollow" },
        ],
      },
    ];
  },
};

export default nextConfig;
