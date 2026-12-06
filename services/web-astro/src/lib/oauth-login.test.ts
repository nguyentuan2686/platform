import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const stub = vi.hoisted(() => ({
  jar: new Map<string, string>(),
  upstream: vi.fn(),
  session: vi.fn(),
  remember: vi.fn(),
}));
vi.mock("server-only", () => ({}));
vi.mock("next/headers", () => ({
  cookies: async () => ({
    get: (key: string) => ({ value: stub.jar.get(key) }),
    set: (key: string, value: string) => { stub.jar.set(key, value); },
  }),
}));
vi.mock("./upstreams", async (original) => ({
  ...(await original<typeof import("./upstreams")>()),
  upstream: stub.upstream,
  session: stub.session,
  remember: stub.remember,
}));

import { finishOAuth, parseOAuthRoute, startOAuth } from "./oauth-login";
import { sameOrigin } from "./astro-auth";

const guestId = "cb865492-e147-40fa-9442-2b9b94ee0441";
const accountId = "353cbea8-b6e8-48b0-bbe5-d8ce2eeeaa32";
const callback = (state: string) => new Request("http://localhost:3002/api/auth/google/callback?code=fixture&state=" + state);

describe("astrology social login uses the shared identity flow", () => {
  beforeEach(() => {
    stub.jar.clear();
    vi.clearAllMocks();
    vi.stubEnv("WEB_ASTRO_ORIGIN", "http://localhost:3002");
    vi.stubEnv("ASTRO_GOOGLE_LOGIN", "1");
    stub.session.mockResolvedValue("local-guest-fixture");
    stub.upstream.mockImplementation(async (service: string, path: string) => {
      if (path === "/me") return Response.json({ kind: "guest", guest_id: guestId });
      if (path.startsWith("/auth/google/authorization?")) {
        return Response.json({ state: "test-state", authorization_url: "https://accounts.google.com/oauth?state=test-state" });
      }
      if (path === "/auth/google/callback") {
        return Response.json({ session_token: "local-account-fixture", expires_at: "2099-01-01T00:00:00Z", account_id: accountId });
      }
      if (service === "reading") return Response.json({});
      throw Error("Unexpected downstream path " + path);
    });
  });
  afterEach(() => vi.unstubAllEnvs());

  it("uses the Astro callback, then adopts the account session and merges guest history", async () => {
    const redirect = await startOAuth("google");
    expect(redirect.headers.get("location")).toMatch(/^https:\/\/accounts\.google\.com\//);
    expect(stub.upstream).toHaveBeenCalledWith("identity",
      "/auth/google/authorization?redirect_uri=http%3A%2F%2Flocalhost%3A3002%2Fapi%2Fauth%2Fgoogle%2Fcallback",
      { token: "local-guest-fixture" });
    expect((await finishOAuth(callback("test-state"), "google")).headers.get("location")).toBe("/vi/tai-khoan");
    expect(stub.remember).toHaveBeenCalledWith("local-account-fixture", "2099-01-01T00:00:00Z");
    expect(stub.upstream).toHaveBeenCalledWith("reading", "/internal/qa/merge",
      { method: "POST", json: { guest_id: guestId, account_id: accountId } });
    expect((await finishOAuth(callback("test-state"), "google")).headers.get("location")).toContain("oauth=error");
    expect(stub.remember).toHaveBeenCalledTimes(1);
  });

  it("consumes mismatched state and refuses a callback on a different session", async () => {
    await startOAuth("google");
    expect((await finishOAuth(callback("wrong-state"), "google")).headers.get("location")).toContain("oauth=error");
    expect(stub.jar.get("astro_oauth_google")).toBe("");
    await startOAuth("google");
    stub.session.mockResolvedValue("another-guest");
    expect((await finishOAuth(callback("test-state"), "google")).headers.get("location")).toContain("oauth=error");
    expect(stub.remember).not.toHaveBeenCalled();
  });

  it("keeps Facebook state separate and rejects an authorization URL outside the provider", async () => {
    vi.stubEnv("ASTRO_FACEBOOK_LOGIN", "1");
    stub.upstream
      .mockResolvedValueOnce(Response.json({ kind: "guest", guest_id: guestId }))
      .mockResolvedValueOnce(Response.json({ state: "facebook-state", authorization_url: "https://www.facebook.com/dialog/oauth" }))
      .mockResolvedValueOnce(Response.json({ kind: "guest", guest_id: guestId }))
      .mockResolvedValueOnce(Response.json({ state: "substitute-state", authorization_url: "https://example.test/dialog/oauth" }));
    expect((await startOAuth("facebook")).headers.get("location")).toContain("https://www.facebook.com/");
    expect(stub.jar.get("astro_oauth_facebook")).toContain("facebook-state");
    expect(stub.jar.has("astro_oauth_google")).toBe(false);
    expect((await startOAuth("facebook")).headers.get("location")).toContain("oauth=error");
  });

  it("requires the website origin on mutations", () => {
    const url = "http://localhost:3002/api/auth/google";
    const request = (origin: string, site: string) => new Request(url, {
      method: "POST", headers: { origin, "sec-fetch-site": site },
    });
    expect(sameOrigin(request("http://localhost:3002", "same-origin"))).toBe(true);
    expect(sameOrigin(request("https://example.test", "cross-site"))).toBe(false);
    expect(sameOrigin(request("http://localhost:3002", "cross-site"))).toBe(false);
  });

  it("leaves disabled providers unavailable and only accepts exact route shapes", async () => {
    vi.stubEnv("ASTRO_FACEBOOK_LOGIN", "0");
    expect((await startOAuth("facebook")).status).toBe(404);
    expect(parseOAuthRoute(["auth", "google", "callback"], "POST")).toBeUndefined();
    expect(parseOAuthRoute(["auth", "google", "callback"], "GET")).toEqual({ provider: "google", callback: true });
    expect(stub.upstream).not.toHaveBeenCalled();
  });
});
