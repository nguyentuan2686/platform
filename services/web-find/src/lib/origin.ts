/** The public origin of the site (WEB_FIND_ORIGIN, default http://localhost:3003). */
export function findOrigin() {
  return new URL(process.env.WEB_FIND_ORIGIN || "http://localhost:3003").origin;
}

/** A write is accepted only from the site's own origin and never from a cross-site fetch. */
export function sameOrigin(request: Request) {
  return request.headers.get("sec-fetch-site") !== "cross-site" && request.headers.get("origin") === findOrigin();
}
