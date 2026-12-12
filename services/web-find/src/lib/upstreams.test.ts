import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const jar = vi.hoisted(() => new Map<string, { value: string; options: Record<string, unknown> }>());
vi.mock("server-only", () => ({}));
vi.mock("next/headers", () => ({
  cookies: async () => ({
    get: (key: string) => (jar.has(key) ? { value: jar.get(key)!.value } : undefined),
    set: (key: string, value: string, options: Record<string, unknown>) => { jar.set(key, { value, options }); },
  }),
}));

import { forget, remember, session, sessionCookieName, upstream } from "./upstreams";

describe("session cookie", () => {
  beforeEach(() => jar.clear());
  afterEach(() => vi.unstubAllEnvs());

  it("is __Host-find_sid by default and find_sid when COOKIE_SECURE=0", () => {
    vi.stubEnv("COOKIE_SECURE", "");
    expect(sessionCookieName()).toBe("__Host-find_sid");
    vi.stubEnv("COOKIE_SECURE", "0");
    expect(sessionCookieName()).toBe("find_sid");
  });

  it("remembers an http-only, secure, lax cookie until the session expires, then forgets it", async () => {
    vi.stubEnv("COOKIE_SECURE", "1");
    await remember("token-fixture", new Date(Date.now() + 3_600_000).toISOString());
    const saved = jar.get("__Host-find_sid")!;
    expect(saved.value).toBe("token-fixture");
    expect(saved.options).toMatchObject({ httpOnly: true, secure: true, sameSite: "lax", path: "/" });
    expect(saved.options.maxAge).toBeGreaterThan(3500);
    expect(await session()).toBe("token-fixture");
    await forget();
    expect(jar.get("__Host-find_sid")!.options.maxAge).toBe(0);
  });

  it("refuses an expired or malformed session", async () => {
    await expect(remember("token-fixture", "2000-01-01T00:00:00Z")).rejects.toThrow();
    await expect(remember("", new Date(Date.now() + 1000).toISOString())).rejects.toThrow();
  });
});

describe("upstream", () => {
  afterEach(() => { vi.unstubAllEnvs(); vi.unstubAllGlobals(); });

  it("calls find-svc with the site header, internal token and bearer", async () => {
    vi.stubEnv("FIND_SVC_URL", "http://find-svc:8088");
    vi.stubEnv("INTERNAL_API_TOKEN", "internal-fixture");
    const fetch = vi.fn(async () => new Response("{}"));
    vi.stubGlobal("fetch", fetch);
    await upstream("find", "/find/posts", { token: "session-fixture" });
    const [url, init] = fetch.mock.calls[0] as unknown as [URL, RequestInit];
    expect(String(url)).toBe("http://find-svc:8088/find/posts");
    const headers = new Headers(init.headers);
    expect(headers.get("X-Site")).toBe("find");
    expect(headers.get("X-Internal-Token")).toBe("internal-fixture");
    expect(headers.get("Authorization")).toBe("Bearer session-fixture");
  });

  it("defaults identity to 127.0.0.1:8084", async () => {
    vi.stubEnv("IDENTITY_SVC_URL", "");
    const fetch = vi.fn(async () => new Response("{}"));
    vi.stubGlobal("fetch", fetch);
    await upstream("identity", "/me");
    expect(String((fetch.mock.calls[0] as unknown as [URL])[0])).toBe("http://127.0.0.1:8084/me");
  });
});
