import { describe, expect, it } from "vitest";
import nextConfig from "../next.config";

describe("next.config SEO", () => {
  it("renders metadata in <head> for every client, so Google reads the canonical (never streamed into <body>)", () => {
    const bots = nextConfig.htmlLimitedBots;
    expect(bots).toBeInstanceOf(RegExp);
    for (const ua of [
      "Mozilla/5.0 (Linux; Android 6.0.1; Nexus 5X) AppleWebKit/537.36 (compatible; Googlebot/2.1; +http://www.google.com/bot.html)",
      "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/131.0 Safari/537.36",
    ]) {
      expect(bots?.test(ua), ua).toBe(true);
    }
  });

  it("sends / to /vi with a permanent 308 at the routing layer", async () => {
    const redirects = (await nextConfig.redirects?.()) ?? [];
    expect(redirects).toContainEqual({ source: "/", destination: "/vi", permanent: true });
  });
});
