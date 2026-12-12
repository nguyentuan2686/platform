import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import {
  accountDetail,
  identityStats,
  listAccounts,
  listAdminOrders,
  paymentStats,
  readingDashboard,
  settle,
  traffic,
} from "@/lib/adminStats";
import { UpstreamProblem } from "@/lib/http";

const TOKEN = "local-test-admin-token";
type Call = { url: string; headers: Headers };
let calls: Call[];
let next: () => Response;
const json = (status: number, body: unknown) => new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
let out: ReturnType<typeof vi.spyOn>;

beforeEach(() => {
  calls = [];
  next = () => json(200, {});
  process.env.ADMIN_API_TOKEN = TOKEN;
  vi.stubGlobal(
    "fetch",
    vi.fn(async (url: string, init: RequestInit) => {
      calls.push({ url, headers: new Headers(init.headers) });
      return next();
    }),
  );
  out = vi.spyOn(process.stdout, "write").mockReturnValue(true);
});
afterEach(() => {
  vi.unstubAllGlobals();
  out.mockRestore();
  delete process.env.ADMIN_API_TOKEN;
});

describe("admin stats clients", () => {
  it("call identity-svc for the tử vi site with the admin token", async () => {
    await identityStats().catch(() => undefined);
    await traffic().catch(() => undefined);
    await listAccounts("  An@Example.com ", 2).catch(() => undefined);
    await listAccounts("", 1).catch(() => undefined);
    await accountDetail("11111111-1111-1111-1111-111111111111").catch(() => undefined);
    expect(calls.map((c) => c.url)).toEqual([
      "http://localhost:8084/admin/stats?site=tuvi",
      "http://localhost:8084/admin/traffic?site=tuvi",
      "http://localhost:8084/admin/accounts?site=tuvi&q=An%40Example.com&page=2",
      "http://localhost:8084/admin/accounts?site=tuvi&page=1",
      "http://localhost:8084/admin/accounts/11111111-1111-1111-1111-111111111111?site=tuvi",
    ]);
    for (const c of calls) expect(c.headers.get("x-admin-token")).toBe(TOKEN);
  });

  it("cuts a search text to 100 characters", async () => {
    await listAccounts("x".repeat(150), 1).catch(() => undefined);
    expect(new URL(calls[0].url).searchParams.get("q")).toHaveLength(100);
  });

  it("call payment-svc for stats and orders, optionally of one account", async () => {
    await paymentStats().catch(() => undefined);
    await listAdminOrders({ page: 1 }).catch(() => undefined);
    await listAdminOrders({ accountId: "acc-1", page: 3 }).catch(() => undefined);
    expect(calls.map((c) => c.url)).toEqual([
      "http://localhost:8085/admin/stats?site=tuvi",
      "http://localhost:8085/admin/orders?site=tuvi&page=1",
      "http://localhost:8085/admin/orders?site=tuvi&account_id=acc-1&page=3",
    ]);
    for (const c of calls) expect(c.headers.get("x-admin-token")).toBe(TOKEN);
  });

  it("call the reading-tuvi dashboard with the admin's account id", async () => {
    await readingDashboard("admin-1").catch(() => undefined);
    expect(calls[0].url).toBe("http://localhost:8083/tuvi/admin/dashboard");
    expect(calls[0].headers.get("x-admin-token")).toBe(TOKEN);
    expect(calls[0].headers.get("x-admin-account")).toBe("admin-1");
  });
});

describe("settle", () => {
  it("passes the data through", async () => {
    expect(await settle(Promise.resolve({ a: 1 }), "part")).toEqual({ ok: true, data: { a: 1 } });
  });

  it("turns an upstream failure into 'could not load' and logs a refusal (never the token)", async () => {
    expect(await settle(Promise.reject(new UpstreamProblem(401, undefined, "identity-svc")), "admin-identity-stats")).toEqual({
      ok: false,
      error: "Không tải được",
    });
    const lines = out.mock.calls.map((c: unknown[]) => JSON.parse(String(c[0])));
    expect(lines).toEqual([expect.objectContaining({ level: "error", upstream: "identity-svc", status: "401", part: "admin-identity-stats" })]);
    expect(JSON.stringify(lines)).not.toContain(TOKEN);
  });

  it("degrades on a 503 from the upstream", async () => {
    next = () => json(503, { status: 503 });
    expect(await settle(identityStats(), "x")).toEqual({ ok: false, error: "Không tải được" });
  });

  it("rethrows a bug", async () => {
    await expect(settle(Promise.reject(new TypeError("boom")), "x")).rejects.toThrow("boom");
  });
});

describe("contract guard", () => {
  it.each([
    ["identity stats", () => identityStats()],
    ["traffic", () => traffic()],
    ["accounts", () => listAccounts("", 1)],
    ["payment stats", () => paymentStats()],
    ["orders", () => listAdminOrders({ page: 1 })],
    ["reading dashboard", () => readingDashboard("a")],
  ])("treats a %s body of the wrong shape as an upstream failure (logged), not a page crash", async (_n, call) => {
    next = () => json(200, []);
    expect(await settle<unknown>(call(), "x")).toEqual({ ok: false, error: "Không tải được" });
    expect(out.mock.calls.map((c: unknown[]) => String(c[0])).join("")).toContain('"status":"bad_body"');
  });

  it("accepts a well-formed empty month", async () => {
    const w = { total: 0, today: 0, d7: 0, d30: 0, prev_d7: 0, prev_d30: 0 };
    const s = Array.from({ length: 30 }, (_, i) => ({ day: `2026-11-${String(i + 1).padStart(2, "0")}`, value: 0 }));
    next = () =>
      json(200, {
        views: w,
        visitors: w,
        series: { views: s, visitors: s },
        top_pages_d30: [],
        referrers_d30: [],
        devices_d30: { mobile: 0, tablet: 0, desktop: 0 },
      });
    expect((await settle(traffic(), "x")).ok).toBe(true);
  });
});

describe("contract guard, field types", () => {
  it("refuses login-method counts that are not numbers (they would draw NaN% bars)", async () => {
    const w = { total: 0, today: 0, d7: 0, d30: 0, prev_d7: 0, prev_d30: 0 };
    const s = Array.from({ length: 30 }, (_, i) => ({ day: `2026-11-${String(i + 1).padStart(2, "0")}`, value: 0 }));
    const body = {
      accounts: w,
      guests: w,
      sign_ins: w,
      shares: w,
      credits: { granted: w, consumed: w, outstanding: 0, active_passes: 0 },
      accounts_by_method: { google: "3", facebook: 0, password: 0, email_only: 0 },
      admin_questions: w,
      saved_profiles: 0,
      series: { accounts: s, guests: s, sign_ins: s },
    };
    next = () => json(200, body);
    expect((await settle(identityStats(), "x")).ok).toBe(false);
    next = () => json(200, { ...body, accounts_by_method: { google: 3, facebook: 0, password: 0, email_only: 0 } });
    expect((await settle(identityStats(), "x")).ok).toBe(true);
  });
});
