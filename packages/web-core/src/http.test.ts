import { afterEach, describe, expect, it, vi } from "vitest";
import { callJson, upstreamFetch, UpstreamError, UpstreamProblem, UpstreamThrottled, UpstreamValidation } from "./http";
import { configureSite, resetSiteForTests } from "./site";
import { TEST_SITE } from "./test/site";

function stubFetch(impl: (url: string, init: RequestInit) => Promise<Response>) {
  const f = vi.fn(impl);
  vi.stubGlobal("fetch", f);
  return f;
}
const json = (status: number, body: unknown, type = "application/json") =>
  new Response(JSON.stringify(body), { status, headers: { "content-type": type } });
const headersOf = (init: RequestInit) => new Headers(init.headers);

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
  delete process.env.INTERNAL_API_TOKEN;
  delete process.env.ADMIN_API_TOKEN;
  delete process.env.IDENTITY_SVC_URL;
});

describe("callJson", () => {
  it("omits the internal token header when not configured", async () => {
    delete process.env.INTERNAL_API_TOKEN;
    const f = stubFetch(async () => json(200, { ok: true }));
    const out = await callJson<{ ok: boolean }>("identity", "/me");
    expect(out).toEqual({ ok: true });
    const [url, init] = f.mock.calls[0];
    expect(url).toBe("http://localhost:8084/me");
    expect(init.method).toBe("GET");
    expect(headersOf(init).has("x-internal-token")).toBe(false);
    expect(headersOf(init).has("authorization")).toBe(false);
    expect(init.body).toBeUndefined();
  });

  it("adds the internal token, bearer, admin token and JSON body when asked", async () => {
    process.env.INTERNAL_API_TOKEN = "local-test-internal";
    process.env.ADMIN_API_TOKEN = "local-test-admin";
    process.env.IDENTITY_SVC_URL = "http://identity:9";
    const f = stubFetch(async () => json(200, {}));
    await callJson("identity", "/me/profile", { method: "PUT", bearer: "tok", body: { a: 1 } });
    const [url, init] = f.mock.calls[0];
    expect(url).toBe("http://identity:9/me/profile");
    const h = headersOf(init);
    expect(h.get("x-internal-token")).toBe("local-test-internal");
    expect(h.get("authorization")).toBe("Bearer tok");
    expect(h.get("content-type")).toBe("application/json");
    expect(h.has("x-admin-token")).toBe(false);
    expect(JSON.parse(String(init.body))).toEqual({ a: 1 });
    expect(init.method).toBe("PUT");

    await callJson("payment", "/admin/refund-requests", { admin: true });
    expect(headersOf(f.mock.calls[1][1]).get("x-admin-token")).toBe("local-test-admin");
  });

  it("never lets extra headers override the auth headers; problems carry the upstream name", async () => {
    process.env.INTERNAL_API_TOKEN = "local-test-internal";
    const f = stubFetch(async () => json(403, {}));
    const err = await callJson<never>("identity", "/me", {
      bearer: "real",
      headers: { "x-internal-token": "forged", authorization: "Bearer forged", "x-extra": "1" },
    }).catch((e) => e);
    const h = headersOf(f.mock.calls[0][1]);
    expect(h.get("x-internal-token")).toBe("local-test-internal");
    expect(h.get("authorization")).toBe("Bearer real");
    expect(h.get("x-extra")).toBe("1");
    expect(err).toBeInstanceOf(UpstreamProblem);
    expect(err.upstream).toBe("identity-svc");
  });

  it("uses a 5 s timeout by default and honours timeoutMs", async () => {
    const spy = vi.spyOn(AbortSignal, "timeout");
    stubFetch(async () => json(200, {}));
    await callJson("chart", "/x");
    expect(spy).toHaveBeenLastCalledWith(5000);
    await callJson("chart", "/x", { timeoutMs: 50 });
    expect(spy).toHaveBeenLastCalledWith(50);
  });

  it("maps 204 to undefined", async () => {
    stubFetch(async () => new Response(null, { status: 204 }));
    expect(await callJson("identity", "/me/profile", { method: "DELETE", bearer: "t" })).toBeUndefined();
  });

  it("maps 400 to UpstreamValidation with field messages", async () => {
    stubFetch(async () =>
      json(400, { errors: [{ field: "email", message: "bad" }, { field: "email", message: "x" }] }, "application/problem+json"),
    );
    const err = await callJson<never>("identity", "/auth/password/login", { method: "POST", body: {} }).catch((e) => e);
    expect(err).toBeInstanceOf(UpstreamValidation);
    expect(err.fields).toEqual({ email: "bad" });
  });

  it("maps 400 with an unreadable body to UpstreamValidation without fields", async () => {
    stubFetch(async () => new Response("nope", { status: 400 }));
    const err = await callJson<never>("identity", "/x", { method: "POST", body: {} }).catch((e) => e);
    expect(err).toBeInstanceOf(UpstreamValidation);
    expect(err.fields).toEqual({});
  });

  it("maps 409 {reason} to UpstreamProblem(409, reason)", async () => {
    stubFetch(async () => json(409, { status: 409, reason: "no_credits" }, "application/problem+json"));
    const err = await callJson<never>("reading", "/tuvi/qa/readings", { method: "POST", body: {} }).catch((e) => e);
    expect(err).toBeInstanceOf(UpstreamProblem);
    expect(err.status).toBe(409);
    expect(err.reason).toBe("no_credits");
  });

  it("maps 401, 403 and 404 to UpstreamProblem, with no reason when absent", async () => {
    for (const status of [401, 403, 404] as const) {
      stubFetch(async () => new Response("", { status }));
      const err = await callJson<never>("identity", "/me").catch((e) => e);
      expect(err).toBeInstanceOf(UpstreamProblem);
      expect(err.status).toBe(status);
      expect(err.reason).toBeUndefined();
    }
  });

  it("maps 5xx, other 4xx, network errors, timeouts and bad JSON to UpstreamError", async () => {
    stubFetch(async () => json(500, {}));
    await expect(callJson("identity", "/me")).rejects.toBeInstanceOf(UpstreamError);
    stubFetch(async () => json(503, {}));
    await expect(callJson("identity", "/me")).rejects.toBeInstanceOf(UpstreamError);
    stubFetch(async () => json(429, {}));
    await expect(callJson("identity", "/me")).rejects.toBeInstanceOf(UpstreamError);
    stubFetch(async () => {
      throw new TypeError("fetch failed");
    });
    await expect(callJson("identity", "/me")).rejects.toBeInstanceOf(UpstreamError);
    stubFetch(async () => new Response("not json", { status: 200 }));
    await expect(callJson("identity", "/me")).rejects.toBeInstanceOf(UpstreamError);
  });

  it("maps 429 to UpstreamThrottled with its reason and retry_after_s, and keeps a 400 reason", async () => {
    stubFetch(async () => json(429, { reason: "login_throttled", retry_after_s: 30 }));
    const throttled = await callJson("identity", "/x").catch((e: unknown) => e);
    expect(throttled).toBeInstanceOf(UpstreamThrottled);
    expect(throttled).toMatchObject({ reason: "login_throttled", retryAfterS: 30 });
    stubFetch(async () => new Response("nope", { status: 429 }));
    expect(await callJson("identity", "/x").catch((e: unknown) => e)).toMatchObject({ reason: undefined });
    stubFetch(async () => json(400, { reason: "challenge_failed", errors: [] }));
    expect(await callJson("identity", "/x").catch((e: unknown) => e)).toMatchObject({ reason: "challenge_failed" });
    stubFetch(async () => json(400, { reason: "Not Valid!" }));
    expect(await callJson("identity", "/x").catch((e: unknown) => e)).toMatchObject({ reason: undefined });
  });

  // Prod 2026-12-07: /vi/hoi sometimes opened on "Lão Thiên Cơ cần một lát" and showed after "Thử lại".
  it("sends a read once more when its connection broke, and only a read, never after a timeout", async () => {
    let n = 0;
    const flaky = stubFetch(async () => {
      if (n++ === 0) throw new TypeError("fetch failed: other side closed");
      return json(200, { ok: true });
    });
    expect(await callJson("identity", "/me")).toEqual({ ok: true });
    expect(flaky).toHaveBeenCalledTimes(2);

    const down = stubFetch(async () => {
      throw new TypeError("fetch failed");
    });
    await expect(callJson("identity", "/me")).rejects.toBeInstanceOf(UpstreamError);
    expect(down).toHaveBeenCalledTimes(2);

    const write = stubFetch(async () => {
      throw new TypeError("fetch failed");
    });
    await expect(callJson("identity", "/me/profile", { method: "PUT", body: { a: 1 } })).rejects.toBeInstanceOf(UpstreamError);
    expect(write).toHaveBeenCalledTimes(1);

    const slow = stubFetch(async () => {
      throw new DOMException("timed out", "TimeoutError");
    });
    await expect(callJson("identity", "/me")).rejects.toBeInstanceOf(UpstreamError);
    expect(slow).toHaveBeenCalledTimes(1);
  });

  it("maps a real timeout to UpstreamError", async () => {
    stubFetch(
      (_u, init) =>
        new Promise((_res, rej) => {
          init.signal?.addEventListener("abort", () => rej(init.signal?.reason));
        }),
    );
    await expect(callJson("identity", "/me", { timeoutMs: 20 })).rejects.toBeInstanceOf(UpstreamError);
  });

  it("logs only the upstream name and status: no bearer, body, query or headers", async () => {
    process.env.INTERNAL_API_TOKEN = "local-test-secret-token";
    const write = vi.spyOn(process.stdout, "write").mockReturnValue(true);
    stubFetch(async () => json(500, { detail: "1994-03-12T08:30" }));
    await callJson("payment", "/orders?account_id=acc-777", {
      method: "POST",
      bearer: "bearer-secret-xyz",
      body: { birth: "1994-03-12T08:30", email: "someone@test.invalid" },
    }).catch(() => {});
    stubFetch(async () => {
      throw new TypeError("fetch failed bearer-secret-xyz 1994-03-12T08:30");
    });
    await callJson("identity", "/me", { bearer: "bearer-secret-xyz", body: { birth: "1994-03-12T08:30" }, method: "POST" }).catch(
      () => {},
    );
    expect(write).toHaveBeenCalled();
    // The timestamp is ours, not upstream data: at 08:30 UTC it would match "08:30" below.
    const out = write.mock.calls.map((c) => String(c[0])).join("").replace(/"timestamp":"[^"]*",?/g, "");
    for (const bad of ["bearer-secret-xyz", "1994", "08:30", "someone@", "acc-777", "local-test-secret-token", "/orders", "/me"]) {
      expect(out).not.toContain(bad);
    }
    const first = JSON.parse(out.split("\n")[0]);
    expect(first.upstream).toBe("payment-svc");
    expect(first.status).toBe("500");
  });
});

describe("site-aware calls", () => {
  it("sends X-Site only when the site sets one, and an extra header cannot forge it", async () => {
    const f = stubFetch(async () => json(200, {}));
    await callJson("identity", "/me");
    expect(headersOf(f.mock.calls[0][1]).has("x-site")).toBe(false);
    resetSiteForTests();
    configureSite({ ...TEST_SITE, key: "astro", siteHeader: "astro" });
    try {
      await callJson("identity", "/me", { headers: { "x-site": "forged" } });
      expect(headersOf(f.mock.calls[1][1]).get("x-site")).toBe("astro");
    } finally {
      resetSiteForTests();
      configureSite(TEST_SITE);
    }
  });
});

describe("upstreamFetch", () => {
  it("returns any non-redirect status untouched, with the same auth headers and the Accept asked for", async () => {
    process.env.INTERNAL_API_TOKEN = "local-test-internal";
    const f = stubFetch(async () => json(409, { reason: "no_credits" }));
    const res = await upstreamFetch("reading", "/q", { method: "POST", bearer: "t", body: { a: 1 }, accept: "text/event-stream" });
    expect(res.status).toBe(409);
    expect(await res.json()).toEqual({ reason: "no_credits" });
    const h = headersOf(f.mock.calls[0][1]);
    expect(h.get("accept")).toBe("text/event-stream");
    expect(h.get("x-internal-token")).toBe("local-test-internal");
    expect(h.get("authorization")).toBe("Bearer t");
    expect(f.mock.calls[0][1].redirect).toBe("manual");
  });

  it("maps a redirect, a network failure and a timeout to a logged UpstreamError", async () => {
    const write = vi.spyOn(process.stdout, "write").mockReturnValue(true);
    stubFetch(async () => new Response(null, { status: 302, headers: { location: "http://evil.test/" } }));
    await expect(upstreamFetch("identity", "/me")).rejects.toBeInstanceOf(UpstreamError);
    stubFetch(async () => {
      throw new TypeError("fetch failed");
    });
    await expect(upstreamFetch("identity", "/me")).rejects.toBeInstanceOf(UpstreamError);
    stubFetch(
      (_u, init) =>
        new Promise((_res, rej) => {
          init.signal?.addEventListener("abort", () => rej(init.signal?.reason));
        }),
    );
    await expect(upstreamFetch("identity", "/me", { timeoutMs: 20 })).rejects.toBeInstanceOf(UpstreamError);
    const statuses = write.mock.calls.map((c) => JSON.parse(String(c[0])).status);
    expect(statuses).toEqual(["302", "unreachable", "timeout"]);
  });

  it("honours the caller's abort signal", async () => {
    stubFetch(
      (_u, init) =>
        new Promise((_res, rej) => {
          init.signal?.addEventListener("abort", () => rej(init.signal?.reason));
        }),
    );
    vi.spyOn(process.stdout, "write").mockReturnValue(true);
    const ac = new AbortController();
    const p = upstreamFetch("identity", "/me", { signal: ac.signal, timeoutMs: 60_000 });
    ac.abort();
    await expect(p).rejects.toBeInstanceOf(UpstreamError);
  });
});
