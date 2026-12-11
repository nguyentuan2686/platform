import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const hdrs = vi.hoisted(() => ({ values: new Map<string, string>() }));
vi.mock("next/headers", () => ({ headers: async () => ({ get: (n: string) => hdrs.values.get(n) ?? null }) }));

import { POST } from "@/app/api/pv/route";
import { flushPageViews } from "@/lib/pageViewSink";
import { visitorHash, vnDay } from "@/lib/pageViews";

const ORIGIN = "http://localhost:3001";
const PHONE = "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 Mobile/15E148";
const INTERNAL = "local-test-internal-token";

type Call = { url: string; init: RequestInit };
let calls: Call[];
let status: number;
let out: ReturnType<typeof vi.spyOn>;

const post = (body: unknown, headers: Record<string, string> = {}) =>
  new Request(`${ORIGIN}/api/pv`, {
    method: "POST",
    headers: { origin: ORIGIN, "content-type": "text/plain;charset=UTF-8", "user-agent": PHONE, ...headers },
    body: typeof body === "string" ? body : JSON.stringify(body),
  });

const sentBodies = () => calls.map((c) => JSON.parse(String(c.init.body)));

beforeEach(async () => {
  process.env.INTERNAL_API_TOKEN = INTERNAL;
  status = 204;
  calls = [];
  hdrs.values.clear();
  vi.stubGlobal(
    "fetch",
    vi.fn(async (url: string, init: RequestInit) => {
      calls.push({ url, init });
      return new Response(status === 204 ? null : JSON.stringify({ status }), { status });
    }),
  );
  out = vi.spyOn(process.stdout, "write").mockReturnValue(true);
  await flushPageViews(); // start each test from an empty aggregator
  calls = [];
});
afterEach(() => {
  vi.unstubAllGlobals();
  out.mockRestore();
  delete process.env.INTERNAL_API_TOKEN;
});

describe("POST /api/pv", () => {
  it("counts a page view and flushes it to identity-svc with the internal token", async () => {
    hdrs.values.set("cf-connecting-ip", "203.0.113.7");
    const res = await POST(post({ path: "/vi/hoi/0b7c8a40-1111-4b1b-8a7e-123456789abc?x=1", ref: "https://www.google.com.vn/" }));
    expect(res.status).toBe(204);
    expect(calls).toEqual([]);
    await flushPageViews();
    expect(calls).toHaveLength(1);
    expect(calls[0].url).toBe("http://localhost:8084/internal/page-views");
    expect(new Headers(calls[0].init.headers).get("x-internal-token")).toBe(INTERNAL);
    const day = vnDay(new Date());
    expect(sentBodies()[0]).toEqual({
      site: "tuvi",
      views: [{ day, path: "/vi/hoi/[id]", referrer: "google", device: "mobile", count: 1 }],
      visitors: [{ day, hash: visitorHash(INTERNAL, day, "203.0.113.7", PHONE) }],
    });
  });

  it("never sends the IP or the user agent", async () => {
    hdrs.values.set("cf-connecting-ip", "203.0.113.7");
    await POST(post({ path: "/vi", ref: "" }));
    await flushPageViews();
    const raw = String(calls[0].init.body);
    expect(raw).not.toContain("203.0.113.7");
    expect(raw).not.toContain("iPhone");
  });

  it.each([
    ["a foreign origin", post({ path: "/vi" }, { origin: "https://evil.example" })],
    ["a bot", post({ path: "/vi" }, { "user-agent": "Googlebot/2.1 (+http://www.google.com/bot.html)" })],
    ["the admin console", post({ path: "/vi/quan-tri/nguoi-dung" })],
    ["an API path", post({ path: "/api/pv" })],
    ["a body that is not JSON", post("not json")],
    ["a body over 2 KB", post({ path: "/vi", pad: "x".repeat(3000) })],
    ["a path that is not a string", post({ path: 7 })],
  ])("answers 204 and counts nothing for %s", async (_n, req) => {
    const res = await POST(req);
    expect(res.status).toBe(204);
    await flushPageViews();
    expect(calls).toEqual([]);
  });

  it("keeps the views when identity-svc is down and sends them on the next flush", async () => {
    await POST(post({ path: "/vi" }));
    status = 503;
    await flushPageViews();
    status = 204;
    await POST(post({ path: "/vi" }));
    await flushPageViews();
    const last = sentBodies().at(-1);
    expect(last.views[0].count).toBe(2);
  });

  it("takes any 2xx as stored, even with a body it does not read", async () => {
    await POST(post({ path: "/vi" }));
    status = 200;
    await flushPageViews();
    status = 204;
    calls = [];
    await flushPageViews();
    expect(calls).toEqual([]);
  });

  it("drops a batch whose request timed out (it may be stored already) instead of sending it twice", async () => {
    await POST(post({ path: "/vi" }));
    vi.stubGlobal(
      "fetch",
      vi.fn(async () => {
        throw new DOMException("timed out", "TimeoutError");
      }),
    );
    await flushPageViews();
    vi.stubGlobal(
      "fetch",
      vi.fn(async (url: string, init: RequestInit) => {
        calls.push({ url, init });
        return new Response(null, { status: 204 });
      }),
    );
    calls = [];
    await flushPageViews();
    expect(calls).toEqual([]);
    expect(out.mock.calls.map((c: unknown[]) => String(c[0])).join("")).toContain("page views dropped (flush outcome unknown)");
  });

  it("keeps a batch when identity-svc refused the connection (nothing was sent)", async () => {
    await POST(post({ path: "/vi" }));
    vi.stubGlobal(
      "fetch",
      vi.fn(async () => {
        throw new TypeError("fetch failed", { cause: { code: "ECONNREFUSED" } });
      }),
    );
    await flushPageViews();
    vi.stubGlobal(
      "fetch",
      vi.fn(async (url: string, init: RequestInit) => {
        calls.push({ url, init });
        return new Response(null, { status: 204 });
      }),
    );
    calls = [];
    await flushPageViews();
    expect(sentBodies()[0].views[0].count).toBe(1);
  });

  it("drops a batch identity-svc refuses as invalid, logging the refusal", async () => {
    await POST(post({ path: "/vi" }));
    status = 400;
    await flushPageViews();
    status = 204;
    calls = [];
    await flushPageViews();
    expect(calls).toEqual([]);
    expect(out.mock.calls.map((c: unknown[]) => String(c[0])).join("")).toContain('"part":"page-views"');
  });
});
