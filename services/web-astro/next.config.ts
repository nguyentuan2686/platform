import type { NextConfig } from "next";
import createNextIntlPlugin from "next-intl/plugin";

const config: NextConfig = {
  output: "standalone",
  poweredByHeader: false,
  experimental: { cpus: 2 },
  outputFileTracingIncludes: { "/api/places": ["./data/**"] },
};

export default createNextIntlPlugin()(config);
