import path from "node:path";
import type { NextConfig } from "next";
import createNextIntlPlugin from "next-intl/plugin";
import { securityHeaders } from "@platform/web-core/securityHeaders";

const config: NextConfig = {
  output: "standalone",
  // The shared core (packages/web-core, an npm workspace) ships TypeScript source: Next compiles it with the app.
  transpilePackages: ["@platform/web-core"],
  // The workspace root: the standalone output keeps the repo layout (.next/standalone/services/web-astro/server.js).
  outputFileTracingRoot: path.join(__dirname, "..", ".."),
  poweredByHeader: false,
  experimental: { cpus: 2 },
  outputFileTracingIncludes: { "/api/places": ["./data/**"] },
  async headers() {
    return [{ source: "/:path*", headers: securityHeaders({ dev: process.env.NODE_ENV === "development" }) }];
  },
};

export default createNextIntlPlugin()(config);
