import "server-only";
import { coreConfig } from "./config";

/** 303 to a path of this site (absolute, on the site's origin) or to an absolute URL, never cached. */
export function seeOther(location: string): Response {
  const abs = location.startsWith("/") ? coreConfig().webOrigin + location : location;
  return new Response(null, { status: 303, headers: { location: abs, "cache-control": "no-store" } });
}

/** A bare 404 (an unknown or disabled route), never cached. */
export function notFound(): Response {
  return new Response(null, { status: 404, headers: { "cache-control": "no-store" } });
}
