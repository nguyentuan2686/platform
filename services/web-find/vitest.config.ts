import { defineConfig } from "vitest/config";
import react from "@vitejs/plugin-react";
import { fileURLToPath } from "node:url";
export default defineConfig({ plugins: [react()], resolve: { alias: { "@": fileURLToPath(new URL("src", import.meta.url)) } },
  // jsdom render tests are slow on the 2-core dev machine; a tight default timeout would turn that into failures.
  test: { include: ["src/**/*.test.{ts,tsx}"], testTimeout: 20000 } });
