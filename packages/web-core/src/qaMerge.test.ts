import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { mergeGuest } from "./qaMerge";
import { configureSite, resetSiteForTests } from "./site";
import { TEST_SITE } from "./test/site";

let calls: { url: string; init: RequestInit }[];
beforeEach(() => {
  calls = [];
  process.env.INTERNAL_API_TOKEN = "local-test-internal";
  vi.stubGlobal(
    "fetch",
    vi.fn(async (url: string, init: RequestInit) => {
      calls.push({ url, init });
      return Response.json({ moved: 2 });
    }),
  );
});
afterEach(() => {
  vi.unstubAllGlobals();
  delete process.env.INTERNAL_API_TOKEN;
  resetSiteForTests();
  configureSite(TEST_SITE);
});

describe("mergeGuest", () => {
  it("posts the guest and account ids to the site's merge path, internal token only", async () => {
    expect(await mergeGuest("g", "a")).toEqual({ moved: 2 });
    expect(calls[0].url).toBe("http://localhost:8083/internal/qa/merge");
    expect(JSON.parse(String(calls[0].init.body))).toEqual({ guest_id: "g", account_id: "a" });
    const h = new Headers(calls[0].init.headers);
    expect(h.has("authorization")).toBe(false);
    expect(h.get("x-internal-token")).toBe("local-test-internal");
  });

  it("moves nothing on a site without guestMerge", async () => {
    resetSiteForTests();
    configureSite({ ...TEST_SITE, guestMerge: undefined });
    expect(await mergeGuest("g", "a")).toEqual({ moved: 0 });
    expect(calls).toHaveLength(0);
  });
});
