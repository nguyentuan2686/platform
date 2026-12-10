import { defineConfig } from "vitest/config";
import react from "@vitejs/plugin-react";
import { createRequire } from "node:module";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const require = createRequire(import.meta.url);

export default defineConfig({
  plugins: [react()],
  resolve: {
    alias: {
      "@": fileURLToPath(new URL("./src", import.meta.url)),
      // `server-only` throws outside the react-server condition; tests run server modules directly.
      // Resolved, not a fixed path: the npm workspace hoists it to the repo root's node_modules.
      "server-only": join(dirname(require.resolve("server-only")), "empty.js"),
    },
  },
  test: {
    environment: "jsdom",
    include: ["src/**/*.test.{ts,tsx}", "scripts/**/*.test.mjs"],
    // jsdom render tests take 5-8 s each on the 2-core dev machine under a full parallel run;
    // a tight default timeout turned that slowness into failures (CLAUDE.md Testing rule).
    testTimeout: 20000,
    coverage: {
      provider: "v8",
      include: ["src/lib/**"],
      exclude: ["src/lib/**/*.test.{ts,tsx}"],
      reporter: ["text", "lcov"],
      thresholds: { lines: 80 },
    },
  },
});
