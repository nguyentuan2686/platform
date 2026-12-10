import { createRequire } from "node:module";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import { defineConfig } from "vitest/config";

const require = createRequire(import.meta.url);

export default defineConfig({
  resolve: {
    alias: {
      "@": fileURLToPath(new URL("src", import.meta.url)),
      // `server-only` throws outside the react-server condition; tests run server modules directly.
      "server-only": join(dirname(require.resolve("server-only")), "empty.js"),
    },
  },
  test: { include: ["src/**/*.test.ts"], testTimeout: 20000 },
});
