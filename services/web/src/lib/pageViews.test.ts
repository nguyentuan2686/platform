import { describe, expect, it, vi } from "vitest";
import { MAX_ROW_COUNT, PageViewAggregator, deviceOf, normalizePath, sourceOf, visitorHash, vnDay, type Batch } from "@/lib/pageViews";

describe("normalizePath", () => {
  it("keeps known pages, without query, hash or trailing slash", () => {
    expect(normalizePath("/vi")).toBe("/vi");
    expect(normalizePath("/")).toBe("/");
    expect(normalizePath("/vi/la-so/")).toBe("/vi/la-so");
    expect(normalizePath("/vi/hoi?topic=TaiLoc#x")).toBe("/vi/hoi");
    expect(normalizePath("/vi/tai-khoan/giao-dich")).toBe("/vi/tai-khoan/giao-dich");
  });

  it("collapses ids so none reach the table", () => {
    expect(normalizePath("/vi/chia-se/Ab3_x-9QzK")).toBe("/vi/chia-se/[id]");
    expect(normalizePath("/vi/hoi/0b7c8a40-1111-4b1b-8a7e-123456789abc")).toBe("/vi/hoi/[id]");
    expect(normalizePath("/vi/thanh-toan/0b7c8a40-1111-4b1b-8a7e-123456789abc")).toBe("/vi/thanh-toan/[id]");
  });

  it("keeps only the slugs the app serves; any other slug is [slug]", () => {
    expect(normalizePath("/vi/kien-thuc/sao/tu-vi")).toBe("/vi/kien-thuc/sao/tu-vi");
    expect(normalizePath("/vi/tu-vi-2027/tuoi-ty")).toBe("/vi/tu-vi-2027/tuoi-ty");
    expect(normalizePath("/vi/xem-so/sim")).toBe("/vi/xem-so/sim");
    expect(normalizePath("/vi/kien-thuc/sao/<script>")).toBe("/vi/kien-thuc/sao/[slug]");
    expect(normalizePath(`/vi/kien-thuc/sao/${"a".repeat(80)}`)).toBe("/vi/kien-thuc/sao/[slug]");
    expect(normalizePath("/vi/kien-thuc/sao/sao-gia-mao")).toBe("/vi/kien-thuc/sao/[slug]");
    expect(normalizePath("/vi/kien-thuc/cung/menh")).toBe("/vi/kien-thuc/cung/menh");
    expect(normalizePath("/vi/tu-vi-2027/tuoi-rong")).toBe("/vi/tu-vi-2027/[slug]");
    expect(normalizePath("/vi/xem-so/so-nha")).toBe("/vi/xem-so/[slug]");
  });

  it("drops the admin console and the API, and files every other path under (khac)", () => {
    expect(normalizePath("/vi/quan-tri")).toBeNull();
    expect(normalizePath("/vi/quan-tri/nguoi-dung/123")).toBeNull();
    expect(normalizePath("/api/pv")).toBeNull();
    expect(normalizePath("/vi/khong-co")).toBe("/(khac)");
    expect(normalizePath("/wp-login.php")).toBe("/(khac)");
    expect(normalizePath(`/vi/${"x".repeat(300)}`)).toBe("/(khac)");
  });

  it("refuses what is not a path", () => {
    expect(normalizePath("")).toBeNull();
    expect(normalizePath("vi/la-so")).toBeNull();
    expect(normalizePath(42)).toBeNull();
    expect(normalizePath("//evil.example/x")).toBeNull();
  });
});

describe("sourceOf", () => {
  const origin = "https://xemtuvi.example";
  it("names direct visits and moves inside the site", () => {
    expect(sourceOf("", origin)).toBe("(truc tiep)");
    expect(sourceOf(undefined, origin)).toBe("(truc tiep)");
    expect(sourceOf("https://xemtuvi.example/vi/la-so", origin)).toBe("(noi bo)");
  });

  it("maps the big sources to a short name", () => {
    expect(sourceOf("https://www.google.com.vn/", origin)).toBe("google");
    expect(sourceOf("https://www.google.com/search?q=tu+vi", origin)).toBe("google");
    expect(sourceOf("android-app://com.google.android.googlequicksearchbox/", origin)).toBe("google");
    expect(sourceOf("https://l.facebook.com/l.php?u=x", origin)).toBe("facebook");
    expect(sourceOf("https://m.facebook.com/", origin)).toBe("facebook");
    expect(sourceOf("https://zalo.me/g/abc", origin)).toBe("zalo");
    expect(sourceOf("https://www.bing.com/", origin)).toBe("bing");
    expect(sourceOf("https://youtu.be/xyz", origin)).toBe("youtube");
    expect(sourceOf("https://www.tiktok.com/@a", origin)).toBe("tiktok");
  });

  it("keeps the bare host of anything else, never its path", () => {
    expect(sourceOf("https://www.Example.org/some/page?id=7", origin)).toBe("example.org");
    expect(sourceOf("https://m.blog.example.net/", origin)).toBe("blog.example.net");
    expect(sourceOf(`https://${"a".repeat(70)}.example.com/`, origin)).toHaveLength(60);
    expect(sourceOf("not a url", origin)).toBe("(khac)");
    expect(sourceOf("javascript:alert(1)", origin)).toBe("(khac)");
  });
});

describe("deviceOf", () => {
  it("tells phones, tablets and desktops apart", () => {
    expect(deviceOf("Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 Mobile/15E148")).toBe("mobile");
    expect(deviceOf("Mozilla/5.0 (Linux; Android 14; SM-A146P) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")).toBe("mobile");
    expect(deviceOf("Mozilla/5.0 (iPad; CPU OS 17_0 like Mac OS X) AppleWebKit/605.1.15")).toBe("tablet");
    expect(deviceOf("Mozilla/5.0 (Linux; Android 13; SM-X200) AppleWebKit/537.36 Chrome/120 Safari/537.36")).toBe("tablet");
    expect(deviceOf("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/120 Safari/537.36")).toBe("desktop");
  });

  it("drops bots and empty user agents", () => {
    expect(deviceOf("Mozilla/5.0 (compatible; Googlebot/2.1; +http://www.google.com/bot.html)")).toBeNull();
    expect(deviceOf("facebookexternalhit/1.1")).toBeNull();
    expect(deviceOf("Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 HeadlessChrome/120 Safari/537.36")).toBeNull();
    expect(deviceOf("curl/8.5.0")).toBeNull();
    expect(deviceOf("python-requests/2.31")).toBeNull();
    expect(deviceOf("")).toBeNull();
    expect(deviceOf(null)).toBeNull();
  });
});

describe("visitorHash", () => {
  it("is a stable 64-hex HMAC for the same day, ip and agent", () => {
    const a = visitorHash("key", "2026-12-11", "1.2.3.4", "UA");
    expect(a).toMatch(/^[0-9a-f]{64}$/);
    expect(visitorHash("key", "2026-12-11", "1.2.3.4", "UA")).toBe(a);
  });

  it("changes with the day, the ip, the agent and the key", () => {
    const a = visitorHash("key", "2026-12-11", "1.2.3.4", "UA");
    expect(visitorHash("key", "2026-12-12", "1.2.3.4", "UA")).not.toBe(a);
    expect(visitorHash("key", "2026-12-11", "1.2.3.5", "UA")).not.toBe(a);
    expect(visitorHash("key", "2026-12-11", "1.2.3.4", "UA2")).not.toBe(a);
    expect(visitorHash("other", "2026-12-11", "1.2.3.4", "UA")).not.toBe(a);
  });
});

describe("vnDay", () => {
  it("uses the Vietnam calendar day", () => {
    expect(vnDay(new Date("2026-12-10T16:59:59Z"))).toBe("2026-12-10");
    expect(vnDay(new Date("2026-12-10T17:00:00Z"))).toBe("2026-12-11");
  });
});

const view = (path: string, extra: Partial<{ day: string; referrer: string; device: "mobile" | "desktop" | "tablet" }> = {}) => ({
  day: "2026-12-11",
  path,
  referrer: "google",
  device: "mobile" as const,
  ...extra,
});

describe("PageViewAggregator", () => {
  it("adds up views per day, path, source and device, and visitors once per day", () => {
    const agg = new PageViewAggregator();
    agg.record(view("/vi"), "a".repeat(64));
    agg.record(view("/vi"), "a".repeat(64));
    agg.record(view("/vi", { device: "desktop" }), "b".repeat(64));
    const batch = agg.drain();
    expect(batch.views).toEqual([
      { day: "2026-12-11", path: "/vi", referrer: "google", device: "mobile", count: 2 },
      { day: "2026-12-11", path: "/vi", referrer: "google", device: "desktop", count: 1 },
    ]);
    expect(batch.visitors).toEqual([
      { day: "2026-12-11", hash: "a".repeat(64) },
      { day: "2026-12-11", hash: "b".repeat(64) },
    ]);
    expect(agg.drain()).toEqual({ views: [], visitors: [] });
  });

  it("files new paths and unnamed hosts beyond the daily caps under (khac), never the named sources", () => {
    const agg = new PageViewAggregator({ maxPathsPerDay: 2, maxHostsPerDay: 1 });
    agg.record(view("/vi/a", { referrer: "a.example" }));
    agg.record(view("/vi/b", { referrer: "b.example" }));
    agg.record(view("/vi/c", { referrer: "zalo" }));
    agg.record(view("/vi/a", { referrer: "a.example" }));
    agg.record(view("/vi/a", { referrer: "bing" }));
    const paths = agg.drain().views.map((v) => `${v.path} ${v.referrer} ${v.count}`);
    expect(paths).toEqual(["/vi/a a.example 2", "/vi/b (khac) 1", "/(khac) zalo 1", "/vi/a bing 1"]);
  });

  it("caps the distinct visitors of a day, still counting their views, and warns", () => {
    const warn = vi.fn();
    const agg = new PageViewAggregator({ maxVisitorsPerDay: 2, warn });
    for (const h of ["1", "2", "3", "4", "1"]) agg.record(view("/vi"), h.repeat(64));
    agg.record(view("/vi", { day: "2026-12-12" }), "5".repeat(64));
    const b = agg.drain();
    expect(b.views.reduce((s, v) => s + v.count, 0)).toBe(6);
    expect(b.visitors.map((v) => `${v.day} ${v.hash[0]}`)).toEqual(["2026-12-11 1", "2026-12-11 2", "2026-12-12 5"]);
    expect(warn).toHaveBeenCalledWith(expect.objectContaining({ overDailyCap: 1 }));
  });

  it("keeps the visitor cap across flushes", () => {
    const agg = new PageViewAggregator({ maxVisitorsPerDay: 1 });
    agg.record(view("/vi"), "1".repeat(64));
    agg.drain();
    agg.record(view("/vi"), "2".repeat(64));
    expect(agg.drain().visitors).toEqual([]);
  });

  it("never sends a count above what identity-svc accepts; the rest goes in the next flush", async () => {
    const agg = new PageViewAggregator();
    agg.restore({ views: [{ ...view("/vi"), count: MAX_ROW_COUNT + 5 }], visitors: [] });
    const sent: Batch[] = [];
    await agg.flush(async (b) => void sent.push(b), "2026-12-11");
    await agg.flush(async (b) => void sent.push(b), "2026-12-11");
    expect(sent.map((b) => b.views[0].count)).toEqual([MAX_ROW_COUNT, 5]);
  });

  it("keeps the daily caps across flushes", () => {
    const agg = new PageViewAggregator({ maxPathsPerDay: 1 });
    agg.record(view("/vi/a"));
    agg.drain();
    agg.record(view("/vi/b"));
    expect(agg.drain().views[0].path).toBe("/(khac)");
  });

  it("drops the oldest entries beyond its bounds and warns at most once a minute", () => {
    let now = 0;
    const warn = vi.fn();
    const agg = new PageViewAggregator({ maxViews: 2, maxVisitors: 1, warn, now: () => now });
    agg.record(view("/vi/a"), "1".repeat(64));
    agg.record(view("/vi/b"), "2".repeat(64));
    agg.record(view("/vi/c"));
    expect(warn).toHaveBeenCalledTimes(1);
    now = 30_000;
    agg.record(view("/vi/d"));
    expect(warn).toHaveBeenCalledTimes(1);
    now = 61_000;
    agg.record(view("/vi/la-so"));
    expect(warn).toHaveBeenCalledTimes(2);
    const batch = agg.drain();
    expect(batch.views.map((v) => v.path)).toEqual(["/vi/d", "/vi/la-so"]);
    expect(batch.visitors).toEqual([{ day: "2026-12-11", hash: "2".repeat(64) }]);
  });

  it("sends in chunks within the service limits", async () => {
    const agg = new PageViewAggregator({ maxPathsPerDay: 2000 });
    for (let i = 0; i < 1200; i++) agg.record(view(`/vi/p${i}`), i.toString(16).padStart(64, "0"));
    const sent: Batch[] = [];
    await agg.flush(async (b) => void sent.push(b), "2026-12-11");
    expect(sent.map((b) => [b.views.length, b.visitors.length])).toEqual([
      [500, 1200],
      [500, 0],
      [200, 0],
    ]);
  });

  it("keeps a batch that failed for the next flush, adding up with new views", async () => {
    const agg = new PageViewAggregator();
    agg.record(view("/vi"), "a".repeat(64));
    await expect(
      agg.flush(async () => {
        throw new Error("down");
      }, "2026-12-11"),
    ).rejects.toThrow("down");
    agg.record(view("/vi"));
    const sent: Batch[] = [];
    await agg.flush(async (b) => void sent.push(b), "2026-12-11");
    expect(sent).toEqual([
      { views: [{ day: "2026-12-11", path: "/vi", referrer: "google", device: "mobile", count: 2 }], visitors: [{ day: "2026-12-11", hash: "a".repeat(64) }] },
    ]);
  });

  it("drops a chunk the service refused as invalid instead of retrying it forever", async () => {
    const agg = new PageViewAggregator();
    agg.record(view("/vi"));
    await agg.flush(async () => "drop", "2026-12-11");
    expect(agg.drain()).toEqual({ views: [], visitors: [] });
  });

  it("never sends days the service would refuse (older than two days back)", async () => {
    const agg = new PageViewAggregator();
    agg.record(view("/vi", { day: "2026-12-08" }), "c".repeat(64));
    agg.record(view("/vi", { day: "2026-12-09" }));
    const sent: Batch[] = [];
    await agg.flush(async (b) => void sent.push(b), "2026-12-11");
    expect(sent).toHaveLength(1);
    expect(sent[0].views.map((v) => v.day)).toEqual(["2026-12-09"]);
    expect(sent[0].visitors).toEqual([]);
  });

  it("sends nothing when empty", async () => {
    const send = vi.fn();
    await new PageViewAggregator().flush(send, "2026-12-11");
    expect(send).not.toHaveBeenCalled();
  });
});
