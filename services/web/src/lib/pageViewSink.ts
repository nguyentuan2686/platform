import "server-only";
import { randomBytes } from "node:crypto";
import { env, positiveInt } from "@platform/web-core/config";
import { logRefusalOrThrow } from "@/lib/degrade";
import { baseUrl, logUpstream, upstreamHeaders, UpstreamError } from "@/lib/http";
import { log } from "@/lib/log";
import { PageViewAggregator, vnDay, type Batch } from "@/lib/pageViews";

// The process-wide page-view aggregator behind /api/pv and its flush to identity-svc POST /internal/page-views:
// every PAGE_VIEW_FLUSH_MS (default 60 s), and once more on shutdown (lib/shutdown.ts). One web replica in prod.

type Sink = { agg: PageViewAggregator; timer?: ReturnType<typeof setInterval> };
const KEY = Symbol.for("tuvi.pageViews");
const holder = globalThis as unknown as Record<symbol, Sink | undefined>;
const TIMEOUT_MS = 5000;
/** Failures where the request surely never reached identity-svc: safe to send the batch again. */
const NOT_SENT = new Set(["ECONNREFUSED", "ENOTFOUND", "EAI_AGAIN", "EHOSTUNREACH", "ENETUNREACH"]);

/**
 * One chunk to identity-svc. Any 2xx is success (the body is not read). A 4xx refusal is logged and the chunk dropped
 * (it would be refused again). A 5xx, or a connection that was never made, keeps the chunk for the next flush. A
 * timeout or a connection broken mid-request drops the chunk with a WARN: identity may already have stored it, and
 * the contract has no batch id, so sending it again could count it twice.
 */
export async function sendPageViews(b: Batch): Promise<void | "drop"> {
  let res: Response;
  try {
    res = await fetch(`${baseUrl("identity")}/internal/page-views`, {
      method: "POST",
      headers: upstreamHeaders({ json: true }),
      body: JSON.stringify({ site: "tuvi", ...b }),
      signal: AbortSignal.timeout(TIMEOUT_MS),
      cache: "no-store",
      redirect: "manual",
    });
  } catch (e) {
    const code = (e as { cause?: { code?: unknown } } | null)?.cause?.code;
    if (typeof code === "string" && NOT_SENT.has(code)) {
      logUpstream("identity", "unreachable");
      throw new UpstreamError("unavailable");
    }
    log("warn", "page views dropped (flush outcome unknown)", { views: String(b.views.length), visitors: String(b.visitors.length) });
    return "drop";
  }
  await res.body?.cancel().catch(() => undefined);
  if (res.ok) return;
  if (res.status >= 400 && res.status < 500) {
    log("error", "upstream refused request", { upstream: "identity-svc", status: String(res.status), part: "page-views" });
    return "drop";
  }
  logUpstream("identity", String(res.status));
  throw new UpstreamError("unavailable");
}

function sink(): Sink {
  let s = holder[KEY];
  if (s) return s;
  s = {
    agg: new PageViewAggregator({
      warn: (d) =>
        log("warn", "page views dropped (buffer or daily cap full)", {
          views: String(d.views),
          visitors: String(d.visitors),
          over_daily_cap: String(d.overDailyCap),
        }),
    }),
  };
  holder[KEY] = s;
  return s;
}

/** Sends what was counted; a failure keeps the counts for the next flush and is logged, never thrown. */
export async function flushPageViews(): Promise<void> {
  try {
    await sink().agg.flush(sendPageViews, vnDay(new Date()));
  } catch (e) {
    try {
      // UpstreamError: already logged above
      logRefusalOrThrow(e, "page-views");
    } catch (bug) {
      log("error", "page-view flush failed", { error: bug instanceof Error ? bug.name : "unknown" });
    }
  }
}

/** Counts one view (and its visitor hash); starts the flush timer on first use. */
export function recordPageView(...args: Parameters<PageViewAggregator["record"]>): void {
  const s = sink();
  s.agg.record(...args);
  if (!s.timer) {
    s.timer = setInterval(() => void flushPageViews(), positiveInt(env("PAGE_VIEW_FLUSH_MS"), 60_000));
    s.timer.unref?.();
  }
}

let fallbackKey: string | undefined;

/** The visitor-hash key: INTERNAL_API_TOKEN, never sent anywhere; a random per-process key when it is unset (local). */
export function visitorKey(token: string): string {
  if (token) return token;
  fallbackKey ??= randomBytes(32).toString("hex");
  return fallbackKey;
}
