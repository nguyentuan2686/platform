import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

type SetCall = { name: string; value: string; opts: Record<string, unknown> };
const jar = vi.hoisted(() => ({ values: new Map<string, string>(), sets: [] as SetCall[] }));
vi.mock("next/headers", () => ({
  cookies: async () => ({
    get: (name: string) => (jar.values.has(name) ? { name, value: jar.values.get(name) } : undefined),
    set: (name: string, value: string, opts: Record<string, unknown>) => {
      jar.sets.push({ name, value, opts });
      jar.values.set(name, value);
    },
    delete: (arg: { name: string }) => jar.values.delete(arg.name),
  }),
  headers: async () => new Headers(),
}));

import "@/lib/site";
import { finishOAuth, startLogin } from "@platform/web-core/oauthLogin";
import { sessionCookieName } from "@platform/web-core/session";

const ORIGIN = "http://localhost:3002";
const GUEST = "cb865492-e147-40fa-9442-2b9b94ee0441";
const ACCOUNT = "353cbea8-b6e8-48b0-bbe5-d8ce2eeeaa32";
type Call = { url: string; headers: Headers; body: unknown };
let calls: Call[];

beforeEach(() => {
  jar.values.clear();
  jar.sets.length = 0;
  calls = [];
  vi.stubEnv("WEB_ASTRO_ORIGIN", ORIGIN);
  vi.stubEnv("COOKIE_SECURE", "0");
  vi.stubEnv("ASTRO_GOOGLE_LOGIN", "1");
  vi.stubGlobal(
    "fetch",
    vi.fn(async (url: string, init: RequestInit) => {
      calls.push({ url, headers: new Headers(init.headers), body: init.body ? JSON.parse(String(init.body)) : undefined });
      const path = new URL(url).pathname;
      if (path === "/guests") return Response.json({ session_token: "guest-token", guest_id: GUEST, expires_at: "2099-01-01T00:00:00Z" });
      if (path === "/me") return Response.json({ kind: "guest", guest_id: GUEST });
      if (path === "/auth/google/authorization") {
        return Response.json({ state: "s".repeat(43), authorization_url: "https://accounts.google.com/o/oauth2/v2/auth?state=x" });
      }
      if (path === "/auth/google/callback") {
        return Response.json({ session_token: "account-token", account_id: ACCOUNT, expires_at: "2099-01-01T00:00:00Z", created: false });
      }
      if (path === "/internal/qa/merge") return Response.json({ moved: 1 });
      throw new Error("unexpected upstream " + url);
    }),
  );
  vi.spyOn(process.stdout, "write").mockReturnValue(true);
});
afterEach(() => {
  vi.unstubAllEnvs();
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe("the astro site on the shared core", () => {
  it("names its cookies astro_* and is Secure unless COOKIE_SECURE=0", () => {
    expect(sessionCookieName()).toBe("astro_sid");
    vi.stubEnv("COOKIE_SECURE", "");
    expect(sessionCookieName()).toBe("__Host-astro_sid");
  });

  it("logs in with Google on its own callback, sends X-Site astro and merges the guest's astrology Q&A", async () => {
    const start = await startLogin(new Request(ORIGIN + "/api/auth/google", { method: "POST", headers: { origin: ORIGIN } }), "google");
    expect(start.status).toBe(303);
    expect(start.headers.get("location")).toMatch(/^https:\/\/accounts\.google\.com\//);
    const authorize = calls.find((c) => c.url.includes("/auth/google/authorization"))!;
    expect(new URL(authorize.url).searchParams.get("redirect_uri")).toBe(ORIGIN + "/api/auth/google/callback");
    expect(calls.every((c) => c.headers.get("x-site") === "astro")).toBe(true);
    const oidc = jar.sets.find((s) => s.name === "astro_oidc")!;
    expect(oidc.opts.path).toBe("/api/auth/google/callback");

    const back = await finishOAuth(new Request(`${ORIGIN}/api/auth/google/callback?code=c&state=${"s".repeat(43)}`), "google");
    expect(back.headers.get("location")).toBe(ORIGIN + "/vi/tai-khoan");
    expect(jar.values.get("astro_sid")).toBe("account-token");
    const merge = calls.find((c) => c.url.endsWith("/internal/qa/merge"))!;
    expect(merge.url).toBe("http://127.0.0.1:8087/internal/qa/merge");
    expect(merge.body).toEqual({ guest_id: GUEST, account_id: ACCOUNT });
    expect(merge.headers.get("x-site")).toBe("astro");
  });

  it("lands a failed or forged callback on the account page with oauth=error", async () => {
    const res = await finishOAuth(new Request(`${ORIGIN}/api/auth/google/callback?code=c&state=forged`), "google");
    expect(res.headers.get("location")).toBe(ORIGIN + "/vi/tai-khoan?oauth=error");
  });

  it("refuses a cross-site start and 404s a disabled provider", async () => {
    const cross = await startLogin(new Request(ORIGIN + "/api/auth/google", { method: "POST", headers: { origin: "https://evil.test" } }), "google");
    expect(cross.status).toBe(403);
    const facebook = await startLogin(new Request(ORIGIN + "/api/auth/facebook", { method: "POST", headers: { origin: ORIGIN } }), "facebook");
    expect(facebook.status).toBe(404);
  });
});
