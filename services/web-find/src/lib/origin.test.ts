import { afterEach, describe, expect, it, vi } from "vitest";
import { findOrigin, sameOrigin } from "./origin";

const post = (headers: Record<string, string>) => new Request("http://localhost:3003/api/posts", { method: "POST", headers });

describe("sameOrigin", () => {
  afterEach(() => vi.unstubAllEnvs());

  it("defaults the site origin to http://localhost:3003", () => {
    vi.stubEnv("WEB_FIND_ORIGIN", "");
    expect(findOrigin()).toBe("http://localhost:3003");
  });

  it("accepts a same-origin write", () => {
    vi.stubEnv("WEB_FIND_ORIGIN", "https://find.example.test/");
    expect(sameOrigin(post({ origin: "https://find.example.test", "sec-fetch-site": "same-origin" }))).toBe(true);
  });

  it("refuses a cross-site write even with a matching Origin", () => {
    vi.stubEnv("WEB_FIND_ORIGIN", "https://find.example.test");
    expect(sameOrigin(post({ origin: "https://find.example.test", "sec-fetch-site": "cross-site" }))).toBe(false);
  });

  it("refuses another origin and a missing Origin", () => {
    vi.stubEnv("WEB_FIND_ORIGIN", "https://find.example.test");
    expect(sameOrigin(post({ origin: "https://evil.example.test" }))).toBe(false);
    expect(sameOrigin(post({}))).toBe(false);
  });
});
