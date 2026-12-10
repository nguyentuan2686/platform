import { createRequire } from "node:module";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import react from "@vitejs/plugin-react";
import { defineConfig } from "vitest/config";

const require = createRequire(import.meta.url);

export default defineConfig({
  plugins: [react()],
  resolve: {
    alias: {
      // `server-only` throws outside the react-server condition; tests run server modules directly.
      "server-only": join(dirname(require.resolve("server-only")), "empty.js"),
    },
  },
  test: {
    environment: "jsdom",
    include: ["src/**/*.test.{ts,tsx}"],
    // Every test runs against a tử vi-shaped site (src/test/site.ts); a test that needs another site resets it.
    setupFiles: [fileURLToPath(new URL("./src/test/setup.ts", import.meta.url))],
    // jsdom render tests are slow on the 2-core dev machine under a full parallel run (CLAUDE.md Testing rule).
    testTimeout: 20000,
    coverage: {
      provider: "v8",
      include: ["src/**"],
      exclude: ["src/**/*.test.{ts,tsx}", "src/test/**", "src/ui/**"],
      reporter: ["text", "lcov"],
      thresholds: { lines: 80 },
    },
  },
});
