import { site } from "./site";

/** Lowercase path segments under `prefix` only: no scheme, no `//`, no `..`, no backslash, no query or hash. */
function safePath(prefix: string): RegExp {
  if (!/^(\/[a-z0-9-]+)+$/.test(prefix)) throw new Error(`web-core: bad nextPrefix "${prefix}"`);
  return new RegExp(`^${prefix}(\\/[a-z0-9-]+)*\\/?$`);
}

/**
 * A post-login landing check (no open redirect): `raw` when it is a plain path under `prefix`, else `fallback`.
 * Client-safe: takes its rules as arguments.
 */
export function makeSafeNext(prefix: string, fallback: string): (raw: string | null | undefined) => string {
  const safe = safePath(prefix);
  return (raw) => (typeof raw === "string" && safe.test(raw) ? raw : fallback);
}

/** makeSafeNext with the configured site's routes.nextPrefix and routes.defaultNext (server code). */
export function siteSafeNext(raw: string | null | undefined): string {
  const r = site().routes;
  return makeSafeNext(r.nextPrefix, r.defaultNext)(raw);
}
