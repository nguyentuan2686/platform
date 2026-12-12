import path from "node:path";
import type { NextConfig } from "next";

const config: NextConfig = {
  output: "standalone",
  // The npm workspace root: the standalone output keeps the repo layout (.next/standalone/services/web-find/server.js).
  outputFileTracingRoot: path.join(__dirname, "..", ".."),
  poweredByHeader: false,
  experimental: { cpus: 2 },
  // identity-svc builds mail links as <FIND_WEB_BASE_URL>/<lang>/<path>?token=...; the site has no locale prefix,
  // so /vi/login/... and /vi/account/... land on the same pages (the query string is kept).
  async redirects() {
    return [
      { source: "/vi/login/:path*", destination: "/login/:path*", permanent: false },
      { source: "/vi/account/:path*", destination: "/account/:path*", permanent: false },
    ];
  },
  async headers() {
    return [{ source: "/:path*", headers: [
      { key: "X-Content-Type-Options", value: "nosniff" },
      { key: "Referrer-Policy", value: "same-origin" },
      { key: "X-Frame-Options", value: "DENY" },
    ] }];
  },
};

export default config;
