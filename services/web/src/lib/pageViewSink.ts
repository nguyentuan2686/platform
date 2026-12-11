import "server-only";
import { randomBytes } from "node:crypto";
import { env, positiveInt } from "@platform/web-core/config";
import { logRefusalOrThrow } from "@/lib/degrade";
import { callJson, UpstreamValidation } from "@/lib/http";
import { log } from "@/lib/log";
import { PageViewAggregator, vnDay, type Batch } from "@/lib/pageViews";

// The process-wide page-view aggregator behind /api/pv and its flush to identity-svc POST /internal/page-views:
// every PAGE_VIEW_FLUSH_MS (default 60 s) and on SIGTERM. One web replica in prod, so in-memory is enough.

type Sink = { agg: PageViewAggregator; timer?: ReturnType<typeof setInterval> };
const KEY = Symbol.for("tuvi.pageViews");
const holder = globalThis as unknown as Record<symbol, Sink | undefined>;

async function send(b: Batch): Promise<void | "drop"> {
  try {
    await callJson<void>("identity", "/internal/page-views", { method: "POST", body: { site: "tuvi", ...b } });
  } catch (e) {
    // a 400 would be refused again on every retry: log it and drop the chunk
    if (e instanceof UpstreamValidation) {
      logRefusalOrThrow(e, "page-views");
      return "drop";
    }
    throw e;
  }
}

function sink(): Sink {
  let s = holder[KEY];
  if (s) return s;
  s = {
    agg: new PageViewAggregator({
      warn: (d) => log("warn", "page views dropped (buffer full)", { views: String(d.views), visitors: String(d.visitors) }),
    }),
  };
  holder[KEY] = s;
  return s;
}

/** Sends what was counted; a failure keeps the counts for the next flush and is logged, never thrown. */
export async function flushPageViews(): Promise<void> {
  try {
    await sink().agg.flush(send, vnDay(new Date()));
  } catch (e) {
    try {
      // UpstreamError: already logged by http.ts; a refusal (401/403/404) is logged here
      logRefusalOrThrow(e, "page-views");
    } catch (bug) {
      log("error", "page-view flush failed", { error: bug instanceof Error ? bug.name : "unknown" });
    }
  }
}

/** Counts one view (and its visitor hash); starts the flush timer and the SIGTERM flush on first use. */
export function recordPageView(...args: Parameters<PageViewAggregator["record"]>): void {
  const s = sink();
  s.agg.record(...args);
  if (!s.timer) {
    s.timer = setInterval(() => void flushPageViews(), positiveInt(env("PAGE_VIEW_FLUSH_MS"), 60_000));
    s.timer.unref?.();
    process.once("SIGTERM", () => void flushPageViews());
  }
}

let fallbackKey: string | undefined;

/** The visitor-hash key: INTERNAL_API_TOKEN, never sent anywhere; a random per-process key when it is unset (local). */
export function visitorKey(token: string): string {
  if (token) return token;
  fallbackKey ??= randomBytes(32).toString("hex");
  return fallbackKey;
}
