import { clientIp } from "@/lib/clientIp";
import { cfg } from "@/lib/config";
import { log } from "@/lib/log";
import { recordPageView, visitorKey } from "@/lib/pageViewSink";
import { deviceOf, normalizePath, sourceOf, visitorHash, vnDay } from "@/lib/pageViews";
import { ForbiddenOrigin, assertSameOrigin } from "@/lib/sameOrigin";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

const MAX_BODY = 2048;
const done = () => new Response(null, { status: 204, headers: { "cache-control": "no-store" } });

/** The body as text, or null when it is larger than MAX_BODY bytes (stops reading there). */
async function cappedText(req: Request): Promise<string | null> {
  if (Number(req.headers.get("content-length") ?? 0) > MAX_BODY) return null;
  if (!req.body) return "";
  const reader = req.body.getReader();
  const chunks: Uint8Array[] = [];
  let size = 0;
  for (;;) {
    const { done: end, value } = await reader.read();
    if (end) break;
    size += value.byteLength;
    if (size > MAX_BODY) {
      await reader.cancel();
      return null;
    }
    chunks.push(value);
  }
  return Buffer.concat(chunks).toString("utf8");
}

function parse(text: string): { path?: unknown; ref?: unknown } | null {
  try {
    const v: unknown = JSON.parse(text);
    return v && typeof v === "object" ? (v as { path?: unknown; ref?: unknown }) : null;
  } catch {
    return null; // catch-ok: the beacon body is untrusted input; a bad one is simply not counted
  }
}

/**
 * The page-view beacon (PageViewBeacon): counts one view of a page, id-free, with its source, device and a daily
 * visitor hash; nothing about the visitor is stored. Always 204, whatever was posted: the browser never sees an error.
 */
export async function POST(req: Request): Promise<Response> {
  try {
    assertSameOrigin(req);
  } catch (e) {
    if (e instanceof ForbiddenOrigin) return done();
    throw e;
  }
  try {
    const text = await cappedText(req);
    const body = text === null ? null : parse(text);
    const path = body ? normalizePath(body.path) : null;
    const ua = req.headers.get("user-agent") ?? "";
    const device = deviceOf(ua);
    if (!path || !device) return done();
    const c = cfg();
    const day = vnDay(new Date());
    const hash = visitorHash(visitorKey(c.internalToken), day, (await clientIp()) ?? "", ua);
    recordPageView({ day, path, referrer: sourceOf(body?.ref, c.webOrigin), device }, hash);
  } catch (e) {
    log("error", "page view not counted", { error: e instanceof Error ? e.name : "unknown" });
  }
  return done();
}
