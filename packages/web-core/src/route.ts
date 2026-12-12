import "server-only";
import { logRefusalOrThrow } from "./degrade";
import { UpstreamError, UpstreamProblem, UpstreamValidation } from "./http";
import { assertSameOrigin, forbidden, ForbiddenOrigin } from "./sameOrigin";
import { site } from "./site";

// Route-handler helpers for a BFF route under app/api/**: CSRF guard, bounded JSON body, problem and pass-through
// responses, and the mapping of an upstream failure to the browser's answer.

export const reply = (status: number, body: unknown): Response =>
  Response.json(body, { status, headers: { "cache-control": "no-store" } });

/** An RFC 9457 problem with the snake_case `reason` the browser code switches on; never cached. */
export function problem(status: number, reason: string): Response {
  return Response.json(
    { type: `urn:${site().key}:${reason}`, title: reason, status, reason },
    { status, headers: { "content-type": "application/problem+json", "cache-control": "private, no-store" } },
  );
}

/**
 * An upstream answer passed to the browser: status, body and content type only (no upstream header such as
 * Set-Cookie or Location crosses), never cached nor sniffed; an SSE stream is not buffered by a proxy.
 */
export function forwardResponse(upstream: Response): Response {
  const type = upstream.headers.get("content-type");
  const headers = new Headers({ "cache-control": "private, no-store", "x-content-type-options": "nosniff" });
  if (type) headers.set("content-type", type);
  if (type?.includes("text/event-stream")) headers.set("x-accel-buffering", "no");
  return new Response(upstream.status === 204 ? null : upstream.body, { status: upstream.status, headers });
}

/** Thrown by readJsonObject: the problem to answer with. */
export class BodyProblem extends Error {
  constructor(readonly response: Response) {
    super("invalid request body");
    this.name = "BodyProblem";
  }
}

/**
 * The JSON object of a request body, read up to `maxBytes` (default 16 KiB). Throws BodyProblem with 415 (not JSON),
 * 413 (too large) or 400 (unreadable or not an object).
 */
export async function readJsonObject(req: Request, maxBytes = 16_384): Promise<Record<string, unknown>> {
  if (!req.headers.get("content-type")?.toLowerCase().startsWith("application/json")) {
    throw new BodyProblem(problem(415, "json_required"));
  }
  const reader = req.body?.getReader();
  if (!reader) throw new BodyProblem(problem(400, "invalid_body"));
  const parts: Uint8Array[] = [];
  let size = 0;
  for (;;) {
    const item = await reader.read();
    if (item.done) break;
    size += item.value.length;
    if (size > maxBytes) {
      await reader.cancel();
      throw new BodyProblem(problem(413, "body_too_large"));
    }
    parts.push(item.value);
  }
  let data: unknown;
  try {
    data = JSON.parse(new TextDecoder().decode(Buffer.concat(parts)));
  } catch {
    // catch-ok: an unparsable body is the client's error, answered 400 below
    data = null;
  }
  if (data && typeof data === "object" && !Array.isArray(data)) return data as Record<string, unknown>;
  throw new BodyProblem(problem(400, "invalid_body"));
}

/** Same-origin guard for a state-changing handler; the 403 to send, or null when the request may go on. */
export function csrfRefusal(req: Request): Response | null {
  try {
    assertSameOrigin(req);
    return null;
  } catch (e) {
    if (e instanceof ForbiddenOrigin) return forbidden();
    throw e;
  }
}

/** The JSON object of a request body, or null when it is unreadable or not an object. */
export async function readObject(req: Request): Promise<Record<string, unknown> | null> {
  try {
    const v: unknown = await req.json();
    return typeof v === "object" && v !== null && !Array.isArray(v) ? (v as Record<string, unknown>) : null;
  } catch {
    // catch-ok: an unparsable body is the client's error; the caller answers 400 "invalid"
    return null;
  }
}

/** The upstream SSE passed through untouched (no buffering, no transform). */
export function sseResponse(upstream: Response): Response {
  return new Response(upstream.body, {
    status: 200,
    headers: {
      "content-type": "text/event-stream; charset=utf-8",
      "cache-control": "no-cache, no-transform",
      "x-accel-buffering": "no",
    },
  });
}

const FALLBACK_REASON: Record<number, string> = {
  401: "unauthenticated",
  403: "forbidden",
  404: "not_found",
  409: "conflict",
};

/**
 * The route's answer to a failed upstream call, as `{reason}` with the upstream's status:
 * down/5xx → 503 "unavailable"; 409 and 403 account_required are expected and pass quietly;
 * everything else (a 401/403 from a wrong token, a 400 on our own request) is logged first
 * (names only, never the question). A bug rethrows.
 */
export function upstreamFailure(e: unknown, part: string): Response {
  if (e instanceof UpstreamError) return reply(503, { reason: "unavailable" });
  if (e instanceof UpstreamProblem) {
    const expected = e.status === 409 || (e.status === 403 && e.reason === "account_required");
    if (!expected) logRefusalOrThrow(e, part);
    return reply(e.status, { reason: e.reason ?? FALLBACK_REASON[e.status] ?? "forbidden" });
  }
  if (e instanceof UpstreamValidation) {
    logRefusalOrThrow(e, part);
    const field = Object.keys(e.fields).find((f) => /^[a-z_]{1,32}$/.test(f));
    return reply(400, field ? { reason: "invalid", field } : { reason: "invalid" });
  }
  throw e;
}
