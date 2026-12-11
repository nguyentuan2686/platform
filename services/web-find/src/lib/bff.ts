import "server-only";
import { sameOrigin } from "./origin";
import { forget, forwarded, problem, remember, session, upstream } from "./upstreams";

/** find-svc accepts a 10 MB image (11 MB request); larger bodies are refused here, before proxying. */
export const MAX_IMAGE_BYTES = 10 * 1024 * 1024;
/** The image plus the multipart envelope (boundaries, part headers). */
export const MAX_UPLOAD_BYTES = MAX_IMAGE_BYTES + 16 * 1024;
const MAX_JSON_BYTES = 64 * 1024;

const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const noStore = { "Cache-Control": "private, no-store" };

/** BFF auth route -> identity-svc path. */
const authPaths: Record<string, string> = {
  "auth/signup": "/auth/password/signup",
  "auth/login": "/auth/password/login",
  "auth/magic-link": "/auth/magic-links",
  "auth/magic-link/verify": "/auth/magic-links/verify",
  "auth/reset-request": "/auth/password/reset-requests",
  "auth/reset": "/auth/password/resets",
  "auth/verify-email": "/auth/email-verifications/verify",
};
/** Auth routes whose success opens a session (the token goes into the cookie, never to the browser). */
const sessionIssuers = new Set(["auth/signup", "auth/login", "auth/magic-link/verify", "auth/reset"]);
/** Auth routes that mail the user: identity writes the mail in this language. */
const mailing = new Set(["auth/signup", "auth/magic-link", "auth/reset-request"]);

async function readBody(request: Request, limit: number, reason: string): Promise<Uint8Array> {
  const declared = Number(request.headers.get("content-length"));
  if (Number.isFinite(declared) && declared > limit) {
    await request.body?.cancel();
    throw problem(413, reason);
  }
  const reader = request.body?.getReader();
  if (!reader) return new Uint8Array();
  const parts: Uint8Array[] = [];
  let size = 0;
  for (;;) {
    const item = await reader.read();
    if (item.done) break;
    size += item.value.length;
    if (size > limit) {
      await reader.cancel();
      throw problem(413, reason);
    }
    parts.push(item.value);
  }
  return new Uint8Array(Buffer.concat(parts));
}

async function readJson(request: Request): Promise<Record<string, unknown>> {
  if (!request.headers.get("content-type")?.toLowerCase().startsWith("application/json")) throw problem(415, "json_required");
  const bytes = await readBody(request, MAX_JSON_BYTES, "body_too_large");
  try {
    const data = JSON.parse(new TextDecoder().decode(bytes));
    if (data && typeof data === "object" && !Array.isArray(data)) return data;
  } catch {
    throw problem(400, "invalid_body");
  }
  throw problem(400, "invalid_body");
}

async function authAction(key: string, request: Request, token?: string) {
  const json = await readJson(request);
  const clientIp = request.headers.get("cf-connecting-ip");
  const response = await upstream("identity", authPaths[key], {
    method: "POST", token, json: mailing.has(key) ? { ...json, lang: "vi" } : json,
    ...(clientIp ? { headers: { "X-Client-Ip": clientIp.slice(0, 64) } } : {}),
  });
  if (!response.ok || !sessionIssuers.has(key)) return forwarded(response);
  const data = await response.json();
  if (typeof data.session_token !== "string" || typeof data.expires_at !== "string") return problem(503, "identity_unavailable");
  await remember(data.session_token, data.expires_at);
  return Response.json({ signedIn: true, ...(typeof data.recovery_code === "string" ? { recoveryCode: data.recovery_code } : {}) },
    { headers: noStore });
}

function query(request: Request, allowed: string[]) {
  const source = new URL(request.url).searchParams;
  const kept = new URLSearchParams();
  for (const name of allowed) {
    const value = source.get(name);
    if (value !== null && value !== "") kept.set(name, value.slice(0, 200));
  }
  const text = kept.toString();
  return text ? "?" + text : "";
}

async function viewer(token?: string) {
  const anon = () => Response.json({ kind: "anon" }, { headers: noStore });
  if (!token) return anon();
  const me = await upstream("identity", "/me", { token });
  if (me.status === 401) {
    await me.body?.cancel();
    await forget();
    return anon();
  }
  return forwarded(me);
}

async function uploadImage(request: Request, path: string, token: string) {
  const type = request.headers.get("content-type") ?? "";
  if (!type.toLowerCase().startsWith("multipart/form-data")) return problem(415, "multipart_required");
  const body = await readBody(request, MAX_UPLOAD_BYTES, "too_large");
  return forwarded(await upstream("find", path, { method: "POST", token, body, contentType: type, timing: 30_000 }));
}

async function image(id: string) {
  const response = await upstream("find", "/find/images/" + id, { method: "GET" });
  const proxied = forwarded(response);
  const cache = response.headers.get("cache-control");
  if (response.ok && cache) proxied.headers.set("Cache-Control", cache);
  return proxied;
}

/** Routes that need a session; anything else in the table works without one. */
async function findRoute(request: Request, route: string[], method: string, token?: string): Promise<Response | null> {
  const key = route.join("/");
  const needToken = () => token ? null : problem(401, "session_required");
  const withSession = async (path: string, body: "json" | "none") => needToken()
    ?? forwarded(await upstream("find", path, body === "json"
      ? { method, token, json: await readJson(request) }
      : { method, token }));

  if (key === "profile" && (method === "GET" || method === "PUT")) return withSession("/find/me/profile", method === "PUT" ? "json" : "none");
  if (key === "me/posts" && method === "GET") return withSession("/find/me/posts", "none");
  if (key === "posts" && method === "GET") {
    return forwarded(await upstream("find", "/find/posts" + query(request, ["domain", "side", "province", "cursor", "limit"]), { method, token }));
  }
  if (key === "posts" && method === "POST") return withSession("/find/posts", "json");
  if (key === "catalog/provinces" && method === "GET") {
    return forwarded(await upstream("find", "/find/catalog/provinces" + query(request, ["q", "limit"]), { method }));
  }
  if (key === "catalog/dictionary" && method === "GET") {
    const tag = request.headers.get("if-none-match");
    return forwarded(await upstream("find", "/find/catalog/dictionary", { method, ...(tag ? { headers: { "If-None-Match": tag.slice(0, 200) } } : {}) }));
  }
  if (route.length === 2 && route[0] === "images" && uuid.test(route[1]) && method === "GET") return image(route[1]);
  if (route[0] !== "posts" || route.length < 2 || !uuid.test(route[1])) return null;

  const post = "/find/posts/" + route[1];
  if (route.length === 2) {
    if (method === "GET") return forwarded(await upstream("find", post, { method, token }));
    if (method === "PUT") return withSession(post, "json");
    if (method === "DELETE") return withSession(post, "none");
    return null;
  }
  if (route.length === 3 && method === "POST") {
    if (route[2] === "status") return withSession(post + "/status", "json");
    if (route[2] === "renew") return withSession(post + "/renew", "none");
    if (route[2] === "images") return needToken() ?? uploadImage(request, post + "/images", token!);
  }
  if (route.length === 4 && route[2] === "images" && uuid.test(route[3]) && method === "DELETE") {
    return withSession(post + "/images/" + route[3], "none");
  }
  return null;
}

/** The whole BFF: `route` is the path after /api/. */
export async function handle(request: Request, route: string[]): Promise<Response> {
  const key = route.join("/");
  const method = request.method;
  if (method !== "GET" && method !== "HEAD" && !sameOrigin(request)) return problem(403, "origin");
  try {
    const token = await session();
    if (key === "auth/logout" && method === "DELETE") {
      if (token) {
        const response = await upstream("identity", "/sessions/current", { method, token });
        if (!response.ok && response.status !== 401) return forwarded(response);
      }
      await forget();
      return new Response(null, { status: 204, headers: noStore });
    }
    if (method === "POST" && Object.hasOwn(authPaths, key)) return await authAction(key, request, token);
    if (key === "viewer" && method === "GET") return await viewer(token);
    return await findRoute(request, route, method, token) ?? problem(404, "route_not_found");
  } catch (error) {
    // catch-ok: an expected problem is returned as is; anything else is logged and answered with 503
    if (error instanceof Response) return error;
    console.warn("Find upstream unavailable", error instanceof Error ? error.name : "unknown");
    return problem(503, "dependency_unavailable");
  }
}
