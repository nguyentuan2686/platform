import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const stub = vi.hoisted(() => ({ jar: new Map<string, string>(), upstream: vi.fn() }));
vi.mock("server-only", () => ({}));
vi.mock("next/headers", () => ({
  cookies: async () => ({
    get: (key: string) => (stub.jar.has(key) ? { value: stub.jar.get(key)! } : undefined),
    set: (key: string, value: string) => { stub.jar.set(key, value); },
  }),
}));
vi.mock("./upstreams", async (original) => ({
  ...(await original<typeof import("./upstreams")>()),
  upstream: stub.upstream,
}));

import { handle, MAX_UPLOAD_BYTES } from "./bff";

const origin = "http://localhost:3003";
const postId = "5b0b7b8e-3c1e-4c55-9a59-2f7d1e7c9d10";
const imageId = "0d7c6a62-41b5-4d1e-a3d7-5b1f8e2d9c44";
const call = (method: string, path: string, init: { headers?: Record<string, string>; body?: BodyInit; json?: unknown } = {}) => {
  const headers = new Headers(init.headers);
  if (method !== "GET" && !headers.has("origin")) headers.set("origin", origin);
  let body = init.body;
  if (init.json !== undefined) { headers.set("content-type", "application/json"); body = JSON.stringify(init.json); }
  const request = new Request(origin + "/api/" + path, { method, headers, body, duplex: "half" } as RequestInit);
  return handle(request, path.split("?")[0].split("/"));
};
const signedIn = () => stub.jar.set("find_sid", "session-fixture");

describe("BFF route table", () => {
  beforeEach(() => {
    stub.jar.clear();
    stub.upstream.mockReset();
    vi.stubEnv("COOKIE_SECURE", "0");
    vi.stubEnv("WEB_FIND_ORIGIN", origin);
  });
  afterEach(() => vi.unstubAllEnvs());

  it("answers 404 route_not_found for an unknown route or method", async () => {
    for (const [method, path] of [["GET", "nope"], ["GET", "admin/posts"], ["PATCH", "posts"], ["GET", "posts/not-a-uuid"],
      ["POST", "posts/" + postId + "/unknown"], ["GET", "images/../etc"]]) {
      const response = await call(method, path, method === "GET" ? {} : { json: {} });
      expect(response.status, method + " " + path).toBe(404);
      expect((await response.json()).reason).toBe("route_not_found");
    }
    expect(stub.upstream).not.toHaveBeenCalled();
  });

  it("refuses a cross-site or origin-less write with 403 before any upstream call", async () => {
    const crossSite = await call("POST", "posts", { headers: { origin, "sec-fetch-site": "cross-site" }, json: {} });
    expect(crossSite.status).toBe(403);
    expect((await crossSite.json()).reason).toBe("origin");
    const foreign = await call("POST", "auth/login", { headers: { origin: "https://evil.example.test" }, json: {} });
    expect(foreign.status).toBe(403);
    expect(stub.upstream).not.toHaveBeenCalled();
  });

  it("reports an anonymous viewer without a session", async () => {
    const response = await call("GET", "viewer");
    expect(await response.json()).toEqual({ kind: "anon" });
    expect(stub.upstream).not.toHaveBeenCalled();
  });

  it("forgets a rejected session when asked for the viewer", async () => {
    signedIn();
    stub.upstream.mockResolvedValue(Response.json({ reason: "unauthenticated" }, { status: 401 }));
    expect(await (await call("GET", "viewer")).json()).toEqual({ kind: "anon" });
    expect(stub.jar.get("find_sid")).toBe("");
  });

  it("signs up through identity, keeps the session in the cookie and returns the recovery code only", async () => {
    stub.upstream.mockResolvedValue(Response.json({
      session_token: "new-session", expires_at: "2099-01-01T00:00:00Z", account_id: postId, created: true,
      recovery_code: "RECOVERY-FIXTURE", email_verification: "none",
    }, { status: 201 }));
    const response = await call("POST", "auth/signup", { json: { username: "nguoidung", password: "local-fixture-pass", turnstile_token: "XXXX.DUMMY.TOKEN.XXXX" } });
    expect(response.status).toBe(200);
    expect(await response.json()).toEqual({ signedIn: true, recoveryCode: "RECOVERY-FIXTURE" });
    expect(stub.jar.get("find_sid")).toBe("new-session");
    expect(stub.upstream).toHaveBeenCalledWith("identity", "/auth/password/signup", expect.objectContaining({
      method: "POST", json: { username: "nguoidung", password: "local-fixture-pass", turnstile_token: "XXXX.DUMMY.TOKEN.XXXX", lang: "vi" },
    }));
  });

  it("forwards a valid Cf-Connecting-IP as X-Client-Ip and drops a malformed one", async () => {
    stub.upstream.mockImplementation(async () => Response.json({ status: "sent_if_allowed" }, { status: 202 }));
    await call("POST", "auth/magic-link", { headers: { "cf-connecting-ip": "203.0.113.7" }, json: { email: "a@example.test" } });
    expect(stub.upstream.mock.calls[0][2].headers).toEqual({ "X-Client-Ip": "203.0.113.7" });
    await call("POST", "auth/magic-link", { headers: { "cf-connecting-ip": "203.0.113.7, 198.51.100.1" }, json: { email: "a@example.test" } });
    expect(stub.upstream.mock.calls[1][2].headers).toBeUndefined();
  });

  it("passes an identity refusal through unchanged", async () => {
    stub.upstream.mockResolvedValue(Response.json({ reason: "username_taken" }, { status: 409, headers: { "content-type": "application/problem+json" } }));
    const response = await call("POST", "auth/signup", { json: { username: "a", password: "b" } });
    expect(response.status).toBe(409);
    expect(stub.jar.has("find_sid")).toBe(false);
  });

  it("logs out at identity and clears the cookie", async () => {
    signedIn();
    stub.upstream.mockResolvedValue(new Response(null, { status: 204 }));
    expect((await call("DELETE", "auth/logout")).status).toBe(204);
    expect(stub.upstream).toHaveBeenCalledWith("identity", "/sessions/current", { method: "DELETE", token: "session-fixture" });
    expect(stub.jar.get("find_sid")).toBe("");
  });

  it("requires a session for the profile and the caller's posts", async () => {
    for (const [method, path] of [["GET", "profile"], ["PUT", "profile"], ["GET", "me/posts"], ["POST", "posts"],
      ["DELETE", "posts/" + postId], ["POST", "posts/" + postId + "/renew"]]) {
      const response = await call(method, path, method === "GET" || method === "DELETE" ? {} : { json: {} });
      expect(response.status, method + " " + path).toBe(401);
      expect((await response.json()).reason).toBe("session_required");
    }
    expect(stub.upstream).not.toHaveBeenCalled();
  });

  it("forwards the profile to find-svc with the session", async () => {
    signedIn();
    stub.upstream.mockResolvedValue(Response.json({ gender: "FEMALE", birth_year: 2000, age: 26, consent_at: "2026-12-12T00:00:00Z" }));
    const body = { gender: "FEMALE", birth_year: 2000, consent: true };
    const response = await call("PUT", "profile", { json: body });
    expect(response.status).toBe(200);
    expect(stub.upstream).toHaveBeenCalledWith("find", "/find/me/profile", { method: "PUT", token: "session-fixture", json: body });
  });

  it("lists posts with only the allowed query parameters, session optional", async () => {
    stub.upstream.mockResolvedValue(Response.json({ items: [] }));
    await call("GET", "posts?domain=PET&side=LOST&province=ha-noi&cursor=abc&limit=20&owner=x");
    expect(stub.upstream).toHaveBeenCalledWith("find", "/find/posts?domain=PET&side=LOST&province=ha-noi&cursor=abc&limit=20", { method: "GET", token: undefined });
  });

  it("creates, reads, changes and renews posts", async () => {
    signedIn();
    stub.upstream.mockResolvedValue(new Response(null, { status: 204 }));
    await call("PUT", "posts/" + postId, { json: { domain: "PET" } });
    expect(stub.upstream).toHaveBeenLastCalledWith("find", "/find/posts/" + postId, { method: "PUT", token: "session-fixture", json: { domain: "PET" } });
    await call("POST", "posts/" + postId + "/status", { json: { status: "RESOLVED" } });
    expect(stub.upstream).toHaveBeenLastCalledWith("find", "/find/posts/" + postId + "/status", { method: "POST", token: "session-fixture", json: { status: "RESOLVED" } });
    await call("POST", "posts/" + postId + "/renew");
    expect(stub.upstream).toHaveBeenLastCalledWith("find", "/find/posts/" + postId + "/renew", { method: "POST", token: "session-fixture" });
    stub.upstream.mockResolvedValue(Response.json({ id: postId }, { status: 201, headers: { Location: "/find/posts/" + postId } }));
    const created = await call("POST", "posts", { json: { domain: "PET" } });
    expect(created.status).toBe(201);
    expect(created.headers.get("location")).toBeNull();
    expect(await created.json()).toEqual({ id: postId });
  });

  it("refuses an image upload over the 10 MB cap with 413 too_large before proxying", async () => {
    signedIn();
    const declared = await call("POST", "posts/" + postId + "/images", {
      headers: { "content-type": "multipart/form-data; boundary=x", "content-length": String(MAX_UPLOAD_BYTES + 1) }, body: "x",
    });
    expect(declared.status).toBe(413);
    expect((await declared.json()).reason).toBe("too_large");
    const streamed = await call("POST", "posts/" + postId + "/images", {
      headers: { "content-type": "multipart/form-data; boundary=x" }, body: new Uint8Array(MAX_UPLOAD_BYTES + 1),
    });
    expect(streamed.status).toBe(413);
    expect(stub.upstream).not.toHaveBeenCalled();
  });

  it("passes a multipart image through with its boundary and refuses other content types", async () => {
    signedIn();
    stub.upstream.mockResolvedValue(Response.json({ id: imageId }, { status: 201 }));
    const type = "multipart/form-data; boundary=fixture";
    const response = await call("POST", "posts/" + postId + "/images", { headers: { "content-type": type }, body: "--fixture--" });
    expect(response.status).toBe(201);
    const [service, path, options] = stub.upstream.mock.calls[0];
    expect([service, path, options.method, options.contentType, options.token]).toEqual(["find", "/find/posts/" + postId + "/images", "POST", type, "session-fixture"]);
    expect(new TextDecoder().decode(options.body)).toBe("--fixture--");
    const json = await call("POST", "posts/" + postId + "/images", { json: {} });
    expect(json.status).toBe(415);
  });

  it("serves image bytes and catalog lookups", async () => {
    stub.upstream.mockResolvedValue(new Response(new Uint8Array([0xff, 0xd8]), {
      headers: { "content-type": "image/jpeg", "cache-control": "public, max-age=86400, immutable" },
    }));
    const image = await call("GET", "images/" + imageId);
    expect(image.headers.get("content-type")).toBe("image/jpeg");
    expect(image.headers.get("cache-control")).toBe("public, max-age=86400, immutable");
    expect(stub.upstream).toHaveBeenLastCalledWith("find", "/find/images/" + imageId, { method: "GET" });
    stub.upstream.mockResolvedValue(Response.json([]));
    await call("GET", "catalog/provinces?q=h%C3%A0%20n%E1%BB%99i&limit=5");
    expect(stub.upstream).toHaveBeenLastCalledWith("find", "/find/catalog/provinces?q=h%C3%A0+n%E1%BB%99i&limit=5", { method: "GET" });
    stub.upstream.mockResolvedValue(new Response(null, { status: 304, headers: { etag: '"v1"' } }));
    const dictionary = await call("GET", "catalog/dictionary", { headers: { "if-none-match": '"v1"' } });
    expect(dictionary.status).toBe(304);
    expect(dictionary.headers.get("etag")).toBe('"v1"');
    expect(stub.upstream).toHaveBeenLastCalledWith("find", "/find/catalog/dictionary", { method: "GET", headers: { "If-None-Match": '"v1"' } });
  });

  it("answers 503 dependency_unavailable when an upstream cannot be reached", async () => {
    stub.upstream.mockRejectedValue(new TypeError("fetch failed"));
    const warn = vi.spyOn(console, "warn").mockImplementation(() => undefined);
    const response = await call("GET", "posts/" + postId);
    expect(response.status).toBe(503);
    expect((await response.json()).reason).toBe("dependency_unavailable");
    warn.mockRestore();
  });
});
