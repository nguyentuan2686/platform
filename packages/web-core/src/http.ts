import "server-only";
import { coreConfig, upstreamUrl } from "./config";
import { log } from "./log";
import { site } from "./site";

/** Upstream down, timed out, answered 5xx (or an unexpected status) or sent an unreadable body. */
export class UpstreamError extends Error {
  constructor(readonly kind: "unavailable" = "unavailable") {
    super(kind);
    this.name = "UpstreamError";
  }
}
/**
 * Upstream answered 429 (a login throttle or a mail cap). An UpstreamError, so callers that only
 * know "unavailable" keep working; `retryAfterS` is the problem's retry_after_s when present.
 */
export class UpstreamThrottled extends UpstreamError {
  constructor(
    readonly reason?: string,
    readonly retryAfterS?: number,
  ) {
    super("unavailable");
    this.name = "UpstreamThrottled";
  }
}
/** Upstream answered 400; `fields` maps the upstream field name to its first message; `upstream` names the service (for logs). */
export class UpstreamValidation extends Error {
  constructor(
    readonly fields: Record<string, string>,
    readonly upstream?: string,
    /** The problem's `reason` (e.g. challenge_failed), if any. */
    readonly reason?: string,
  ) {
    super("validation");
    this.name = "UpstreamValidation";
  }
}
/**
 * Upstream answered 401, 403, 404 or 409; `reason` is the problem's snake_case `reason`, if any;
 * `upstream` names the service (for logs).
 */
export class UpstreamProblem extends Error {
  constructor(
    readonly status: 401 | 403 | 404 | 409,
    readonly reason?: string,
    readonly upstream?: string,
  ) {
    super(reason ? `upstream ${status} ${reason}` : `upstream ${status}`);
    this.name = "UpstreamProblem";
  }
}

/** An upstream's short name, as the site declares it in `upstreams` (identity, payment, chart, reading...). */
export type Svc = string;
export type CallOpts = {
  method?: "GET" | "POST" | "PUT" | "DELETE";
  bearer?: string;
  body?: unknown;
  admin?: boolean;
  timeoutMs?: number;
  /** Extra request headers (e.g. webhook authentication). Never logged; cannot override the auth headers. */
  headers?: Record<string, string>;
};

/** The service name logs carry for an upstream (e.g. identity-svc). */
export function svcName(svc: Svc): string {
  return site().upstreams[svc]?.name ?? svc;
}

const JSON_TIMEOUT_MS = 5000;

export function baseUrl(svc: Svc): string {
  return upstreamUrl(svc);
}

/** Request headers for a service call. The browser's own headers and cookies are never forwarded. */
export function upstreamHeaders(opts: CallOpts & { accept?: string; json?: boolean }): Headers {
  const c = coreConfig();
  const h = new Headers({ accept: opts.accept ?? "application/json, application/problem+json" });
  // Extras first, so the site, internal token, bearer and admin token below always win.
  for (const [k, v] of Object.entries(opts.headers ?? {})) h.set(k, v);
  const siteHeader = site().siteHeader;
  if (siteHeader) h.set("x-site", siteHeader);
  if (opts.json) h.set("content-type", "application/json");
  if (c.internalToken) h.set("x-internal-token", c.internalToken);
  if (opts.bearer) h.set("authorization", `Bearer ${opts.bearer}`);
  if (opts.admin && c.adminToken) h.set("x-admin-token", c.adminToken);
  return h;
}

/** Only the upstream name and a status are ever logged: no path, query, body or headers. */
export function logUpstream(svc: Svc, status: string): void {
  log("error", "upstream failed", { upstream: svcName(svc), status });
}

const REASON = /^[a-z0-9_]{1,64}$/;

/** Maps a non-2xx upstream response to the matching error (consumes the body). */
export async function errorFor(svc: Svc, res: Response): Promise<Error> {
  if (res.status === 400) {
    const fields: Record<string, string> = {};
    let reason: string | undefined;
    try {
      const p = (await res.json()) as { errors?: { field: string; message: string }[]; reason?: unknown };
      for (const er of p.errors ?? []) fields[er.field] ??= er.message;
      if (typeof p.reason === "string" && REASON.test(p.reason)) reason = p.reason;
    } catch {
      /* catch-ok: unreadable 400 body, so no field detail */
    }
    return new UpstreamValidation(fields, svcName(svc), reason);
  }
  if (res.status === 429) {
    let reason: string | undefined;
    let retryAfterS: number | undefined;
    try {
      const p = (await res.json()) as { reason?: unknown; retry_after_s?: unknown };
      if (typeof p.reason === "string" && REASON.test(p.reason)) reason = p.reason;
      if (typeof p.retry_after_s === "number" && Number.isFinite(p.retry_after_s)) retryAfterS = p.retry_after_s;
    } catch {
      /* catch-ok: no JSON body, so no reason code */
    }
    logUpstream(svc, "429");
    return new UpstreamThrottled(reason, retryAfterS);
  }
  if (res.status === 401 || res.status === 403 || res.status === 404 || res.status === 409) {
    let reason: string | undefined;
    try {
      const p = (await res.json()) as { reason?: unknown };
      if (typeof p.reason === "string" && /^[a-z0-9_]{1,64}$/.test(p.reason)) reason = p.reason;
    } catch {
      /* catch-ok: no JSON body, so no reason code */
    }
    return new UpstreamProblem(res.status as UpstreamProblem["status"], reason, svcName(svc));
  }
  logUpstream(svc, String(res.status));
  await res.body?.cancel().catch(() => {});
  return new UpstreamError("unavailable");
}

/** Fetch failure (network, timeout, abort) → logged and mapped to UpstreamError. */
export function networkError(svc: Svc, e: unknown): UpstreamError {
  const timeout = e instanceof Error && (e.name === "TimeoutError" || e.name === "AbortError");
  logUpstream(svc, timeout ? "timeout" : "unreachable");
  return new UpstreamError("unavailable");
}

/** A fetch that failed before any response (connection reset or refused), not a timeout or abort. */
function connectionFailed(e: unknown): boolean {
  // DOMException is not an Error subclass everywhere: read the name alone
  const name = typeof e === "object" && e !== null ? (e as { name?: unknown }).name : undefined;
  return name !== "TimeoutError" && name !== "AbortError";
}

export async function callJson<T>(svc: Svc, path: string, opts: CallOpts = {}): Promise<T> {
  const hasBody = opts.body !== undefined;
  const method = opts.method ?? "GET";
  const send = () =>
    fetch(`${baseUrl(svc)}${path}`, {
      method,
      headers: upstreamHeaders({ ...opts, json: hasBody }),
      body: hasBody ? JSON.stringify(opts.body) : undefined,
      signal: AbortSignal.timeout(opts.timeoutMs ?? JSON_TIMEOUT_MS),
      cache: "no-store",
      redirect: "manual",
    });
  let res: Response;
  try {
    res = await send();
  } catch (first) {
    // A read whose connection broke (e.g. a kept-alive socket the upstream had closed) is sent once
    // more on a fresh one, so the first page view after a quiet spell does not land on the error page.
    if (method !== "GET" || !connectionFailed(first)) throw networkError(svc, first);
    try {
      res = await send();
    } catch (e) {
      throw networkError(svc, e);
    }
  }
  if (res.status === 204) return undefined as T;
  if (!res.ok) throw await errorFor(svc, res);
  try {
    return (await res.json()) as T;
  } catch {
    logUpstream(svc, "bad_body");
    throw new UpstreamError("unavailable");
  }
}

/** The JSON body of an upstream response read with upstreamFetch; an unreadable body is a logged UpstreamError. */
export async function upstreamJson<T>(svc: Svc, res: Response): Promise<T> {
  try {
    return (await res.json()) as T;
  } catch {
    logUpstream(svc, "bad_body");
    throw new UpstreamError("unavailable");
  }
}

export type FetchOpts = CallOpts & {
  /** Accept header; default JSON or problem. Add `text/event-stream` for a streamed answer. */
  accept?: string;
  /** Cancels the call (e.g. the browser went away); the timeout still applies. */
  signal?: AbortSignal;
};

/**
 * The raw upstream response, for a route that passes it on (a problem body the browser reads, an SSE stream). Same
 * headers and timeout as callJson; a network failure or timeout throws UpstreamError (logged); a redirect is never
 * followed nor passed on (UpstreamError, logged). Any other status is the caller's to read.
 */
export async function upstreamFetch(svc: Svc, path: string, opts: FetchOpts = {}): Promise<Response> {
  const hasBody = opts.body !== undefined;
  const timeout = AbortSignal.timeout(opts.timeoutMs ?? JSON_TIMEOUT_MS);
  let res: Response;
  try {
    res = await fetch(`${baseUrl(svc)}${path}`, {
      method: opts.method ?? "GET",
      headers: upstreamHeaders({ ...opts, json: hasBody }),
      body: hasBody ? JSON.stringify(opts.body) : undefined,
      signal: opts.signal ? AbortSignal.any([opts.signal, timeout]) : timeout,
      cache: "no-store",
      redirect: "manual",
    });
  } catch (e) {
    throw networkError(svc, e);
  }
  if (res.status >= 300 && res.status < 400) {
    logUpstream(svc, String(res.status));
    await res.body?.cancel().catch(() => {});
    throw new UpstreamError("unavailable");
  }
  return res;
}
