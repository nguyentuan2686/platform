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

describe("next.config headers", () => {
  it("sends the shared security headers on every path, before the per-page rules", async () => {
    const rules = await nextConfig.headers!();
    expect(rules[0].source).toBe("/:path*");
    const keys = rules[0].headers.map((h) => h.key);
    expect(keys).toEqual(
      expect.arrayContaining(["Content-Security-Policy", "Strict-Transport-Security", "X-Frame-Options", "X-Content-Type-Options"]),
    );
  });

  it("keeps no-referrer on the token pages: a later rule overrides the global Referrer-Policy", async () => {
    const rules = await nextConfig.headers!();
    const reset = rules.findIndex((r) => r.source === "/vi/dang-nhap/dat-lai-mat-khau");
    expect(reset).toBeGreaterThan(0);
    expect(rules[reset].headers).toContainEqual({ key: "Referrer-Policy", value: "no-referrer" });
  });

  it("sends no Referer from the admin console (its search puts emails in ?q=)", async () => {
    const rules = await nextConfig.headers!();
    const admin = rules.findIndex((r) => r.source === "/vi/quan-tri/:path*");
    expect(admin).toBeGreaterThan(0);
    expect(rules[admin].headers).toContainEqual({ key: "Referrer-Policy", value: "no-referrer" });
  });
});
