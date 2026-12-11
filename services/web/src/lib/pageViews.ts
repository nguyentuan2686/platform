import "server-only";
import { createHmac } from "node:crypto";

// Self-hosted page-view counting (spec 2026-12-11-admin-dashboard, "Page-view counting"): no cookie, no third party,
// no raw IP or user agent kept. The browser beacon posts {path, ref} to /api/pv; this module turns that into an
// id-free (day, path, source, device) count plus a daily visitor hash, aggregated in memory and flushed to identity-svc.

export type Device = "mobile" | "tablet" | "desktop";
export type View = { day: string; path: string; referrer: string; device: Device };
export type ViewRow = View & { count: number };
export type VisitorRow = { day: string; hash: string };
export type Batch = { views: ViewRow[]; visitors: VisitorRow[] };

export const OTHER_PATH = "/(khac)";
export const OTHER_SOURCE = "(khac)";
const MAX_PATH = 200;
const MAX_SOURCE = 60;

/** The app's pages. `:id` segments are collapsed to [id]; `:slug` segments are kept when they look like a slug. */
const ROUTES = [
  "/",
  "/vi",
  "/vi/chia-se/:id",
  "/vi/chinh-sach-rieng-tu",
  "/vi/dang-nhap",
  "/vi/dang-nhap/dat-lai-mat-khau",
  "/vi/dang-nhap/khoi-phuc",
  "/vi/dang-nhap/ma-khoi-phuc",
  "/vi/dieu-khoan",
  "/vi/hoan-tien",
  "/vi/hoi",
  "/vi/hoi/:id",
  "/vi/hom-nay",
  "/vi/kien-thuc",
  "/vi/kien-thuc/cung/:slug",
  "/vi/kien-thuc/sao/:slug",
  "/vi/la-so",
  "/vi/lich-su",
  "/vi/mua",
  "/vi/nam-2027",
  "/vi/tai-khoan",
  "/vi/tai-khoan/giao-dich",
  "/vi/tai-khoan/xac-minh-email",
  "/vi/thanh-toan/:id",
  "/vi/tu-vi-2027",
  "/vi/tu-vi-2027/:slug",
  "/vi/xem-so",
  "/vi/xem-so/:slug",
  "/vi/xoa-du-lieu",
].map((r) => (r === "/" ? [] : r.slice(1).split("/")));
const SLUG = /^[a-z0-9]+(?:-[a-z0-9]+)*$/;
const DROPPED = [/^\/vi\/quan-tri(?:\/|$)/, /^\/api(?:\/|$)/];

/**
 * The page a view is counted under: the app route with ids collapsed, `/(khac)` for anything outside the route list,
 * null (not counted) for the admin console, the API and anything that is not a path.
 */
export function normalizePath(raw: unknown): string | null {
  if (typeof raw !== "string" || !raw.startsWith("/") || raw.startsWith("//")) return null;
  let path = raw.split(/[?#]/)[0];
  if (path.length > 1) path = path.replace(/\/+$/, "");
  if (DROPPED.some((d) => d.test(path))) return null;
  if (path.length > MAX_PATH) return OTHER_PATH;
  const segs = path === "/" ? [] : path.slice(1).split("/");
  for (const route of ROUTES) {
    if (route.length !== segs.length) continue;
    const out: string[] = [];
    let match = true;
    for (let i = 0; i < route.length && match; i++) {
      if (route[i] === ":id") out.push("[id]");
      else if (route[i] === ":slug") out.push(SLUG.test(segs[i]) && segs[i].length <= 60 ? segs[i] : "[slug]");
      else if (route[i] === segs[i]) out.push(segs[i]);
      else match = false;
    }
    if (match) return `/${out.join("/")}`;
  }
  return OTHER_PATH;
}

const SOURCES: [RegExp, string][] = [
  [/(^|\.)google(\.[a-z]{2,3}){1,2}$|googlequicksearchbox$|^com\.google\./, "google"],
  [/(^|\.)(facebook\.com|fb\.com|fb\.me|messenger\.com)$|^com\.facebook\./, "facebook"],
  [/(^|\.)(zalo\.me|zalo\.vn|zaloapp\.com|zadn\.vn)$|^com\.zing\.zalo/, "zalo"],
  [/(^|\.)bing\.com$/, "bing"],
  [/(^|\.)(youtube\.com|youtu\.be)$/, "youtube"],
  [/(^|\.)tiktok\.com$/, "tiktok"],
];

/** Where a visit came from, from document.referrer: a short source name, never a path or query. */
export function sourceOf(referrer: unknown, webOrigin: string): string {
  if (typeof referrer !== "string" || referrer.trim() === "") return "(truc tiep)";
  let url: URL;
  try {
    url = new URL(referrer);
  } catch {
    return OTHER_SOURCE; // catch-ok: an unparseable referrer from the browser is untrusted input, filed as "other"
  }
  const host = url.hostname.toLowerCase();
  if (url.protocol === "android-app:") {
    return SOURCES.find(([re]) => re.test(host))?.[1] ?? OTHER_SOURCE;
  }
  if (url.protocol !== "http:" && url.protocol !== "https:") return OTHER_SOURCE;
  let own = "";
  try {
    own = new URL(webOrigin).hostname.toLowerCase();
  } catch {
    own = ""; // catch-ok: a malformed WEB_ORIGIN only means no visit is classed as internal
  }
  if (host === own) return "(noi bo)";
  const named = SOURCES.find(([re]) => re.test(host));
  if (named) return named[1];
  const bare = host.replace(/^(www|m)\./, "").replace(/[^a-z0-9.-]/g, "");
  return bare ? bare.slice(0, MAX_SOURCE) : OTHER_SOURCE;
}

const BOT =
  /bot\b|bot\/|crawl|spider|slurp|facebookexternalhit|facebot|headlesschrome|lighthouse|pagespeed|preview|python|curl|wget|httpclient|okhttp|go-http|node-fetch|axios|java\/|libwww|scrapy|phantomjs|uptime|pingdom|semrush|ahrefs|monitor/i;

/** mobile / tablet / desktop from the user agent; null for a bot or no user agent (not counted). */
export function deviceOf(ua: string | null | undefined): Device | null {
  if (!ua || BOT.test(ua)) return null;
  if (/iPad|Tablet|PlayBook|Silk|Kindle/i.test(ua) || (/Android/i.test(ua) && !/Mobile/i.test(ua))) return "tablet";
  if (/Mobi|iPhone|iPod|Android|Windows Phone|Opera Mini/i.test(ua)) return "mobile";
  return "desktop";
}

/** HMAC-SHA256(key, day|ip|ua) as hex: the same visitor on the same day only; unlinkable across days without the key. */
export function visitorHash(key: string, day: string, ip: string, ua: string): string {
  return createHmac("sha256", key).update(`${day}|${ip}|${ua}`).digest("hex");
}

const VN_OFFSET_MS = 7 * 3600_000;

/** The Vietnam calendar day (UTC+7, no DST) of an instant, yyyy-mm-dd. */
export function vnDay(at: Date): string {
  return new Date(at.getTime() + VN_OFFSET_MS).toISOString().slice(0, 10);
}

/** yyyy-mm-dd `n` days before `day`. */
function minusDays(day: string, n: number): string {
  return new Date(Date.parse(`${day}T00:00:00Z`) - n * 86400_000).toISOString().slice(0, 10);
}

export type Limits = {
  maxViews: number;
  maxVisitors: number;
  maxPathsPerDay: number;
  maxReferrersPerDay: number;
  warn: (dropped: { views: number; visitors: number }) => void;
  now: () => number;
};
const DEFAULTS: Limits = {
  maxViews: 10_000,
  maxVisitors: 50_000,
  maxPathsPerDay: 300,
  maxReferrersPerDay: 100,
  warn: () => {},
  now: () => Date.now(),
};
/** identity-svc's limits for one POST /internal/page-views. */
const CHUNK_VIEWS = 500;
const CHUNK_VISITORS = 5000;
const SEP = "\t";

/**
 * In-memory counts between two flushes (one web replica in prod). Bounded: beyond `maxViews` keys / `maxVisitors`
 * hashes the oldest are dropped (warned at most once a minute); beyond `maxPathsPerDay` distinct pages or
 * `maxReferrersPerDay` sources in a day, new ones are counted as "(khac)", so the tables stay small whatever is posted.
 */
export class PageViewAggregator {
  private views = new Map<string, number>();
  private visitors = new Set<string>();
  private pathsByDay = new Map<string, Set<string>>();
  private sourcesByDay = new Map<string, Set<string>>();
  private dropped = { views: 0, visitors: 0 };
  private lastWarn = Number.NEGATIVE_INFINITY;
  private readonly limits: Limits;

  constructor(limits: Partial<Limits> = {}) {
    this.limits = { ...DEFAULTS, ...limits };
  }

  private capped(byDay: Map<string, Set<string>>, day: string, value: string, max: number, other: string): string {
    let seen = byDay.get(day);
    if (!seen) {
      seen = new Set();
      byDay.set(day, seen);
      // only the days the service still accepts matter
      for (const d of byDay.keys()) if (d < minusDays(day, 3)) byDay.delete(d);
    }
    if (seen.has(value)) return value;
    if (seen.size >= max) return other;
    seen.add(value);
    return value;
  }

  private add(v: View, count: number): void {
    const key = [v.day, v.path, v.referrer, v.device].join(SEP);
    this.views.set(key, (this.views.get(key) ?? 0) + count);
  }

  private trim(): void {
    while (this.views.size > this.limits.maxViews) {
      this.views.delete(this.views.keys().next().value as string);
      this.dropped.views++;
    }
    while (this.visitors.size > this.limits.maxVisitors) {
      this.visitors.delete(this.visitors.values().next().value as string);
      this.dropped.visitors++;
    }
    if (this.dropped.views + this.dropped.visitors > 0 && this.limits.now() - this.lastWarn >= 60_000) {
      this.lastWarn = this.limits.now();
      this.limits.warn({ ...this.dropped });
      this.dropped = { views: 0, visitors: 0 };
    }
  }

  record(v: View, hash?: string): void {
    const path = this.capped(this.pathsByDay, v.day, v.path, this.limits.maxPathsPerDay, OTHER_PATH);
    const referrer = this.capped(this.sourcesByDay, v.day, v.referrer, this.limits.maxReferrersPerDay, OTHER_SOURCE);
    this.add({ ...v, path, referrer }, 1);
    if (hash) this.visitors.add(`${v.day}${SEP}${hash}`);
    this.trim();
  }

  /** Everything counted so far; the aggregator is empty afterwards. */
  drain(): Batch {
    const views = [...this.views].map(([k, count]) => {
      const [day, path, referrer, device] = k.split(SEP);
      return { day, path, referrer, device: device as Device, count };
    });
    const visitors = [...this.visitors].map((k) => {
      const [day, hash] = k.split(SEP);
      return { day, hash };
    });
    this.views.clear();
    this.visitors.clear();
    return { views, visitors };
  }

  /** Puts a batch that could not be sent back, added to what was counted meanwhile. */
  restore(b: Batch): void {
    for (const r of b.views) this.add(r, r.count);
    for (const v of b.visitors) this.visitors.add(`${v.day}${SEP}${v.hash}`);
    this.trim();
  }

  /**
   * Sends everything in chunks the service accepts. `send` returns "drop" when the service refused a chunk as invalid
   * (it would never be accepted); when it throws, the chunk and the ones after it are kept for the next flush and the
   * error is rethrown. Days older than today − 2 (VN) are dropped: the service refuses them.
   */
  async flush(send: (b: Batch) => Promise<void | "drop">, today: string): Promise<void> {
    const oldest = minusDays(today, 2);
    const all = this.drain();
    const views = all.views.filter((r) => r.day >= oldest);
    const visitors = all.visitors.filter((r) => r.day >= oldest);
    const chunks: Batch[] = [];
    for (let i = 0; i * CHUNK_VIEWS < views.length || i * CHUNK_VISITORS < visitors.length; i++) {
      chunks.push({
        views: views.slice(i * CHUNK_VIEWS, (i + 1) * CHUNK_VIEWS),
        visitors: visitors.slice(i * CHUNK_VISITORS, (i + 1) * CHUNK_VISITORS),
      });
    }
    for (let i = 0; i < chunks.length; i++) {
      try {
        await send(chunks[i]);
      } catch (e) {
        for (const c of chunks.slice(i)) this.restore(c);
        throw e;
      }
    }
  }
}
