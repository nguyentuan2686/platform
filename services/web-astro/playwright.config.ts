import { defineConfig, devices } from "@playwright/test";
const baseURL = process.env.PLAYWRIGHT_BASE_URL ?? "http://localhost:3002";
export default defineConfig({
  testDir: "./e2e", workers: 1, timeout: 70_000,
  use: { baseURL, ...devices["Desktop Chrome"], trace: "retain-on-failure" },
  webServer: process.env.PLAYWRIGHT_BASE_URL ? undefined : {
    command: "npm run start -- --port 3002", url: baseURL + "/health/ready", timeout: 65_000,
    env: { COOKIE_SECURE: "0", WEB_ASTRO_ORIGIN: baseURL, ENABLED_LOCALES: "vi" },
  },
});
