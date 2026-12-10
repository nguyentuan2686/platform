import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const session = vi.hoisted(() => ({ readSessionToken: vi.fn() }));
vi.mock("@platform/web-core/session", () => session);

import { GET } from "@/app/api/year/[year]/route";

const OVERVIEW = {
  year: 2027,
  can_chi: "Đinh Mùi",
  flow_palace: "Thiên Di",
  areas: [{ topic: "VanNam", level: "binh", level_vi: "bình", summary: "Vận năm của con ở mức bình.", reasons: [] }],
};

type Call = { url: string; init: RequestInit };
let calls: Call[];
let next: () => Response;
const json = (status: number, body: unknown, type = "application/json") =>
  new Response(JSON.stringify(body), { status, headers: { "content-type": type } });
const get = (year: string) => GET(new Request(`http://localhost:3001/api/year/${year}`), { params: Promise.resolve({ year }) });

beforeEach(() => {
  calls = [];
  next = () => json(200, OVERVIEW);
  session.readSessionToken.mockReset().mockResolvedValue("tok");
  vi.useFakeTimers({ toFake: ["Date"] });
  vi.setSystemTime(new Date("2026-12-09T03:00:00Z"));
  vi.stubGlobal(
    "fetch",
    vi.fn(async (url: string, init: RequestInit) => {
      calls.push({ url, init });
      return next();
    }),
  );
  vi.spyOn(process.stdout, "write").mockReturnValue(true);
  vi.spyOn(process.stderr, "write").mockReturnValue(true);
});
afterEach(() => {
  vi.useRealTimers();
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe("GET /api/year/[year]", () => {
  it("passes the overview through for the caller's session, never cached", async () => {
    const res = await get("2027");
    expect(res.status).toBe(200);
    expect(await res.json()).toEqual(OVERVIEW);
    expect(res.headers.get("cache-control")).toBe("no-store");
    expect(calls).toHaveLength(1);
    expect(calls[0]!.url).toMatch(/\/tuvi\/year\/2027$/);
    expect(new Headers(calls[0]!.init.headers).get("authorization")).toBe("Bearer tok");
  });

  it("answers 204 without a session, and creates none", async () => {
    session.readSessionToken.mockResolvedValue(null);
    const res = await get("2027");
    expect(res.status).toBe(204);
    expect(calls).toHaveLength(0);
  });

  it("answers 204 when the viewer has no saved chart", async () => {
    next = () => json(409, { reason: "no_profile", status: 409 }, "application/problem+json");
    expect((await get("2027")).status).toBe(204);
  });

  it.each(["2025", "2028", "abc", "20270"])("refuses year %s without calling the service", async (y) => {
    const res = await get(y);
    expect(res.status).toBe(400);
    expect(calls).toHaveLength(0);
  });

  it("allows this year too", async () => {
    expect((await get("2026")).status).toBe(200);
  });

  it("maps an unreachable service to 503", async () => {
    next = () => json(503, { status: 503 }, "application/problem+json");
    expect((await get("2027")).status).toBe(503);
  });
});
