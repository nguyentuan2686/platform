import "server-only";
import { createHmac } from "node:crypto";
import { ZODIAC } from "@/content/tuvi2027";
import { KINDS } from "@/content/xemSo";
import { PALACE_SLUGS, STAR_SLUGS } from "@/lib/knowledge";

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

/**
 * Slug segments the app can actually serve (from its own content), so a scripted client cannot fill the stats with
 * made-up pages: anything else is counted as [slug].
 */
const SLUGS: Readonly<Record<string, ReadonlySet<string>>> = {
  ":palace": PALACE_SLUGS,
  ":star": STAR_SLUGS,
  ":zodiac": new Set(ZODIAC.map((z) => z.slug)),
  ":xemso": new Set(KINDS.map((k) => k.slug)),
};

/** The app's pages. `:id` segments are collapsed to [id]; a slug segment is kept only when it is a known one. */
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
  "/vi/kien-thuc/cung/:palace",
  "/vi/kien-thuc/sao/:star",
  "/vi/la-so",
  "/vi/lich-su",
  "/vi/mua",
  "/vi/nam-2027",
  "/vi/tai-khoan",
  "/vi/tai-khoan/giao-dich",
  "/vi/tai-khoan/xac-minh-email",
  "/vi/thanh-toan/:id",
  "/vi/tu-vi-2027",
  "/vi/tu-vi-2027/:zodiac",
  "/vi/xem-so",
  "/vi/xem-so/:xemso",
  "/vi/xoa-du-lieu",
].map((r) => (r === "/" ? [] : r.slice(1).split("/")));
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
      else if (SLUGS[route[i]]) out.push(SLUGS[route[i]].has(segs[i]) ? segs[i] : "[slug]");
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

/** Source names that are always kept; any other (a bare host) counts against the daily host cap. */
const NAMED_SOURCES = new Set([...SOURCES.map(([, name]) => name), "(truc tiep)", "(noi bo)", OTHER_SOURCE]);

export type Limits = {
  maxViews: number;
  maxVisitors: number;
  maxPathsPerDay: number;
  /** Distinct bare referrer hosts per day; the named sources (google, zalo, …) never count against it. */
  maxHostsPerDay: number;
  /** Distinct visitor hashes per day: the user agent is the client's to choose, so a script could mint endless ones. */
  maxVisitorsPerDay: number;
  warn: (dropped: { views: number; visitors: number; overDailyCap: number }) => void;
  now: () => number;
};
const DEFAULTS: Limits = {
  maxViews: 10_000,
  maxVisitors: 50_000,
  maxPathsPerDay: 300,
  maxHostsPerDay: 30,
  maxVisitorsPerDay: 50_000,
  warn: () => {},
  now: () => Date.now(),
};
/** identity-svc's limits for one POST /internal/page-views. */
const CHUNK_VIEWS = 500;
const CHUNK_VISITORS = 5000;
/** identity-svc accepts a count of 1..100000 per row; a larger count is sent over several flushes. */
export const MAX_ROW_COUNT = 100_000;
const SEP = "\t";

/** A per-day set of seen values, kept only for the days the service still accepts. */
class DailySeen {
  private byDay = new Map<string, Set<string>>();

  /** True when `value` is (now) among the first `max` distinct values of `day`. */
  admit(day: string, value: string, max: number): boolean {
    let seen = this.byDay.get(day);
    if (!seen) {
      seen = new Set();
      this.byDay.set(day, seen);
      for (const d of this.byDay.keys()) if (d < minusDays(day, 3)) this.byDay.delete(d);
    }
    if (seen.has(value)) return true;
    if (seen.size >= max) return false;
    seen.add(value);
    return true;
  }
}

/**
 * In-memory counts between two flushes (one web replica in prod). Bounded whatever is posted: beyond `maxViews` keys /
 * `maxVisitors` hashes the oldest are dropped; beyond `maxPathsPerDay` distinct pages or `maxHostsPerDay` unnamed
 * referrer hosts in a day, new ones are counted as "(khac)"; beyond `maxVisitorsPerDay` distinct hashes in a day, the
 * view still counts but its new hash is dropped. Every drop is warned at most once a minute.
 */
export class PageViewAggregator {
  private views = new Map<string, number>();
  private visitors = new Set<string>();
  private paths = new DailySeen();
  private hosts = new DailySeen();
  // the first 16 hex chars are plenty to tell a day's visitors apart, at a quarter of the memory
  private dayVisitors = new DailySeen();
  private dropped = { views: 0, visitors: 0, overDailyCap: 0 };
  private lastWarn = Number.NEGATIVE_INFINITY;
  private readonly limits: Limits;

  constructor(limits: Partial<Limits> = {}) {
    this.limits = { ...DEFAULTS, ...limits };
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
    const d = this.dropped;
    if (d.views + d.visitors + d.overDailyCap > 0 && this.limits.now() - this.lastWarn >= 60_000) {
      this.lastWarn = this.limits.now();
      this.limits.warn({ ...d });
      this.dropped = { views: 0, visitors: 0, overDailyCap: 0 };
    }
  }

  record(v: View, hash?: string): void {
    const path = this.paths.admit(v.day, v.path, this.limits.maxPathsPerDay) ? v.path : OTHER_PATH;
    const named = NAMED_SOURCES.has(v.referrer);
    const referrer = named || this.hosts.admit(v.day, v.referrer, this.limits.maxHostsPerDay) ? v.referrer : OTHER_SOURCE;
    this.add({ ...v, path, referrer }, 1);
    if (hash) {
      if (this.dayVisitors.admit(v.day, hash.slice(0, 16), this.limits.maxVisitorsPerDay)) this.visitors.add(`${v.day}${SEP}${hash}`);
      else this.dropped.overDailyCap++;
    }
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
   * Sends everything in chunks the service accepts. `send` returns "drop" when the chunk must not be sent again
   * (refused as invalid, or maybe already stored); when it throws, the chunk and the ones after it are kept for the
   * next flush and the error is rethrown. Days older than today − 2 (VN) are dropped: the service refuses them. A row
   * above MAX_ROW_COUNT sends MAX_ROW_COUNT and keeps the rest for the next flush.
   */
  async flush(send: (b: Batch) => Promise<void | "drop">, today: string): Promise<void> {
    const oldest = minusDays(today, 2);
    const all = this.drain();
    const rest: ViewRow[] = [];
    const views = all.views
      .filter((r) => r.day >= oldest)
      .map((r) => {
        if (r.count <= MAX_ROW_COUNT) return r;
        rest.push({ ...r, count: r.count - MAX_ROW_COUNT });
        return { ...r, count: MAX_ROW_COUNT };
      });
    if (rest.length) this.restore({ views: rest, visitors: [] });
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
