import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import * as id from "./identity";
import { UpstreamProblem } from "./http";

type Call = { url: string; method: string; headers: Headers; body: unknown };
let calls: Call[];
let next: () => Response;

const json = (status: number, body: unknown) =>
  new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });

beforeEach(() => {
  calls = [];
  next = () => json(200, {});
  process.env.INTERNAL_API_TOKEN = "local-test-internal";
  vi.stubGlobal(
    "fetch",
    vi.fn(async (url: string, init: RequestInit) => {
      calls.push({
        url,
        method: String(init.method),
        headers: new Headers(init.headers),
        body: init.body ? JSON.parse(String(init.body)) : undefined,
      });
      return next();
    }),
  );
});
afterEach(() => {
  vi.unstubAllGlobals();
  delete process.env.INTERNAL_API_TOKEN;
});

const last = () => calls[calls.length - 1];
const BASE = "http://localhost:8084";

describe("identity client", () => {
  it("creates a guest without a bearer", async () => {
    next = () => json(201, { session_token: "t", guest_id: "g", expires_at: "2027-01-01T00:00:00Z" });
    expect((await id.createGuest()).guest_id).toBe("g");
    expect(last()).toMatchObject({ url: `${BASE}/guests`, method: "POST" });
    expect(last().headers.get("x-internal-token")).toBe("local-test-internal");
    expect(last().headers.has("authorization")).toBe(false);
  });

  it("calls /me with the bearer", async () => {
    next = () => json(200, { kind: "guest", guest_id: "g" });
    await id.me("b1");
    expect(last()).toMatchObject({ url: `${BASE}/me`, method: "GET" });
    expect(last().headers.get("authorization")).toBe("Bearer b1");
  });

  it("orNull maps a 404 to null and propagates other problems", async () => {
    next = () => json(404, { status: 404 });
    expect(await id.orNull(id.me("b"))).toBeNull();
    next = () => json(401, { status: 401 });
    await expect(id.orNull(id.me("b"))).rejects.toBeInstanceOf(UpstreamProblem);
  });

  it("reads entitlements and ledger", async () => {
    next = () => json(200, { credits: 1, pass: null, features: [] });
    expect((await id.entitlements("b")).credits).toBe(1);
    expect(last().url).toBe(`${BASE}/me/entitlements`);
    next = () => json(200, []);
    expect(await id.ledger("b")).toEqual([]);
    expect(last().url).toBe(`${BASE}/me/ledger`);
  });

  it("password login and the reset request carry the guest bearer and the client IP only when known", async () => {
    next = () => json(200, { session_token: "s", account_id: "a", expires_at: "2027-01-01T00:00:00Z", created: false });
    expect((await id.passwordLogin({ username: "an", password: "pw" })).account_id).toBe("a");
    expect(last()).toMatchObject({ url: `${BASE}/auth/password/login`, method: "POST", body: { username: "an", password: "pw" } });
    expect(last().headers.has("authorization")).toBe(false);
    expect(last().headers.has("x-client-ip")).toBe(false);
    await id.passwordLogin({ username: "an", password: "pw" }, "guest-b", "203.0.113.7");
    expect(last().headers.get("authorization")).toBe("Bearer guest-b");
    expect(last().headers.get("x-client-ip")).toBe("203.0.113.7");

    next = () => json(202, { status: "sent_if_allowed" });
    await id.requestPasswordReset("an", undefined, "203.0.113.7");
    expect(last()).toMatchObject({ url: `${BASE}/auth/password/reset-requests`, method: "POST", body: { login: "an", lang: "vi" } });
    expect(last().headers.get("x-client-ip")).toBe("203.0.113.7");
  });

  it("starts and completes Google login", async () => {
    next = () => json(200, { authorization_url: "https://accounts.example/x", state: "s" });
    await id.googleAuthorization("http://localhost:3001/vi/dang-nhap/google?x=1&y");
    expect(last().url).toBe(
      `${BASE}/auth/google/authorization?redirect_uri=${encodeURIComponent("http://localhost:3001/vi/dang-nhap/google?x=1&y")}`,
    );
    expect(last().method).toBe("GET");
    next = () => json(200, { session_token: "s", account_id: "a", expires_at: "2027-01-01T00:00:00Z", created: false });
    await id.googleCallback("code", "state", "g");
    expect(last()).toMatchObject({ url: `${BASE}/auth/google/callback`, method: "POST", body: { code: "code", state: "state" } });
    expect(last().headers.get("authorization")).toBe("Bearer g");
  });

  it("logs out", async () => {
    next = () => new Response(null, { status: 204 });
    await id.logout("b");
    expect(last()).toMatchObject({ url: `${BASE}/sessions/current`, method: "DELETE" });
  });

  it("asks identity for mail in the site's language", async () => {
    next = () => json(200, { session_token: "s", account_id: "a", expires_at: "2027-01-01T00:00:00Z", created: true, recovery_code: "x", email_verification: "sent" });
    await id.passwordSignup({ username: "an", password: "pw", email: "a@test.invalid" });
    expect(last().body).toMatchObject({ lang: "vi" });
    next = () => json(200, { email_verification: "sent" });
    await id.changeEmail("b", "a@test.invalid");
    expect(last()).toMatchObject({ url: `${BASE}/me/email`, method: "PUT", body: { email: "a@test.invalid", lang: "vi" } });
  });
});
