import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import * as id from "@/lib/identity";
import { UpstreamProblem } from "@platform/web-core/http";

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

  it("calls /me and the profile endpoints with the bearer", async () => {
    next = () => json(200, { kind: "guest", guest_id: "g" });
    await id.me("b1");
    expect(last()).toMatchObject({ url: `${BASE}/me`, method: "GET" });
    expect(last().headers.get("authorization")).toBe("Bearer b1");

    const profile = { id: "p", label: "L", birth: { birth: "1990-01-15T08:30", zone: "Asia/Ho_Chi_Minh", gender: "male" }, calendar: "VN", locked: false };
    next = () => json(200, profile);
    expect(await id.getProfile("b1")).toEqual(profile);
    expect(last()).toMatchObject({ url: `${BASE}/me/profile`, method: "GET" });

    await id.putProfile("b1", { label: "L", birth: profile.birth as id.ProfileBirth, calendar: "VN" });
    expect(last()).toMatchObject({ url: `${BASE}/me/profile`, method: "PUT", body: { label: "L", birth: profile.birth, calendar: "VN" } });

    next = () => new Response(null, { status: 204 });
    await id.deleteProfile("b1");
    expect(last()).toMatchObject({ url: `${BASE}/me/profile`, method: "DELETE" });
  });

  it("maps a missing profile or share to null", async () => {
    next = () => json(404, { status: 404 });
    expect(await id.getProfile("b")).toBeNull();
    expect(await id.getShare("b")).toBeNull();
    expect(await id.resolveShare("AAAAAAAAAAAAAAAAAAAAAA")).toBeNull();
  });

  it("does not call upstream for a malformed share id", async () => {
    expect(await id.resolveShare("../me/profile")).toBeNull();
    expect(calls).toHaveLength(0);
  });

  it("propagates other problems", async () => {
    next = () => json(401, { status: 401 });
    await expect(id.getProfile("b")).rejects.toBeInstanceOf(UpstreamProblem);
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

  it("logs out and manages share links", async () => {
    next = () => new Response(null, { status: 204 });
    await id.logout("b");
    expect(last()).toMatchObject({ url: `${BASE}/sessions/current`, method: "DELETE" });
    next = () => json(200, { share_id: "AAAAAAAAAAAAAAAAAAAAAA", created_at: "2026-11-25T00:00:00Z" });
    await id.createShare("b");
    expect(last()).toMatchObject({ url: `${BASE}/me/profile/share`, method: "PUT" });
    await id.getShare("b");
    expect(last()).toMatchObject({ url: `${BASE}/me/profile/share`, method: "GET" });
    next = () => new Response(null, { status: 204 });
    await id.deleteShare("b");
    expect(last()).toMatchObject({ url: `${BASE}/me/profile/share`, method: "DELETE" });
    next = () => json(200, { birth: { birth: "1990-01-15T08:30", zone: "Asia/Ho_Chi_Minh", gender: "male" }, calendar: "VN" });
    await id.resolveShare("AbCdEfGhIjKlMnOpQrSt_-");
    expect(last()).toMatchObject({ url: `${BASE}/shares/AbCdEfGhIjKlMnOpQrSt_-`, method: "GET" });
    expect(last().headers.has("authorization")).toBe(false);
  });

  const REL_ID = "11111111-1111-4111-8111-111111111111";
  const relReq: id.RelativeRequest = {
    relation: "me",
    label: "Mẹ",
    birth: { birth: "1965-03-02T06:00", zone: "Asia/Ho_Chi_Minh", gender: "female" },
    calendar: "VN",
  };

  it("lists, reads, saves and deletes relatives with the bearer", async () => {
    const rel = { id: REL_ID, ...relReq, locked: false };
    next = () => json(200, [rel]);
    expect(await id.listRelatives("b1")).toEqual([rel]);
    expect(last()).toMatchObject({ url: `${BASE}/me/relatives`, method: "GET" });
    expect(last().headers.get("authorization")).toBe("Bearer b1");

    next = () => json(200, rel);
    expect(await id.getRelative("b1", REL_ID)).toEqual(rel);
    expect(last()).toMatchObject({ url: `${BASE}/me/relatives/${REL_ID}`, method: "GET" });

    next = () => json(201, rel);
    expect(await id.createRelative("b1", relReq)).toEqual(rel);
    expect(last()).toMatchObject({ url: `${BASE}/me/relatives`, method: "POST", body: relReq });
    next = () => json(200, rel);
    await id.updateRelative("b1", REL_ID, relReq);
    expect(last()).toMatchObject({ url: `${BASE}/me/relatives/${REL_ID}`, method: "PUT", body: relReq });
    next = () => new Response(null, { status: 204 });
    await id.deleteRelative("b1", REL_ID);
    expect(last()).toMatchObject({ url: `${BASE}/me/relatives/${REL_ID}`, method: "DELETE" });
  });

  it("maps a missing relative to null; a malformed id never reaches identity", async () => {
    next = () => json(404, { status: 404, reason: "not_found" });
    expect(await id.getRelative("b", REL_ID)).toBeNull();
    const before = calls.length;
    expect(await id.getRelative("b", "../profile")).toBeNull();
    await expect(id.updateRelative("b", "../profile", relReq)).rejects.toMatchObject({ status: 404, reason: "not_found" });
    await expect(id.deleteRelative("b", "x/y")).rejects.toMatchObject({ status: 404, reason: "not_found" });
    expect(calls).toHaveLength(before);
  });

  it("propagates the relatives refusals", async () => {
    next = () => json(409, { status: 409, reason: "relatives_full" });
    await expect(id.createRelative("b", relReq)).rejects.toMatchObject({ status: 409, reason: "relatives_full" });
  });
});
