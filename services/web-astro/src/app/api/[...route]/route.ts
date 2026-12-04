import { forget, forwarded, guest, problem, remember, session, upstream } from "@/lib/upstreams";
import type { Profile } from "@/lib/astro";

const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const authPaths: Record<string, string> = {
  "auth/magic": "/auth/magic-links", "auth/verify": "/auth/magic-links/verify",
  "auth/signup": "/auth/password/signup", "auth/login": "/auth/password/login",
  "auth/reset-request": "/auth/password/reset-requests", "auth/reset": "/auth/password/resets",
  "auth/verify-email": "/auth/email-verifications/verify", "auth/recover": "/auth/password/recover",
};
const sessionIssuers = new Set(["auth/verify", "auth/login", "auth/signup", "auth/reset", "auth/recover"]);

function sameOrigin(request: Request) {
  const expected = new URL(process.env.WEB_ASTRO_ORIGIN ?? "http://localhost:3002").origin;
  return request.headers.get("sec-fetch-site") !== "cross-site" && request.headers.get("origin") === expected;
}

async function readJson(request: Request): Promise<Record<string, unknown>> {
  if (!request.headers.get("content-type")?.toLowerCase().startsWith("application/json")) {
    throw problem(415, "json_required");
  }
  const reader = request.body?.getReader();
  if (!reader) throw problem(400, "invalid_body");
  const parts: Uint8Array[] = [];
  let size = 0;
  for (;;) {
    const item = await reader.read();
    if (item.done) break;
    size += item.value.length;
    if (size > 16_384) {
      await reader.cancel();
      throw problem(413, "body_too_large");
    }
    parts.push(item.value);
  }
  try {
    const data = JSON.parse(new TextDecoder().decode(Buffer.concat(parts)));
    if (data && typeof data === "object" && !Array.isArray(data)) return data;
  } catch {
    throw problem(400, "invalid_body");
  }
  throw problem(400, "invalid_body");
}

async function authAction(key: string, json: Record<string, unknown>, token?: string) {
  const guestToken = token ?? (key === "auth/magic" || key === "auth/signup" || key === "auth/login" ? await guest() : undefined);
  const priorResponse = guestToken && sessionIssuers.has(key)
    ? await upstream("identity", "/me", { token: guestToken }) : undefined;
  const prior = priorResponse?.ok ? await priorResponse.json() : null;
  const response = await upstream("identity", authPaths[key], { method: "POST", json: { ...json, lang: "vi" }, token: guestToken });
  if (!response.ok || !sessionIssuers.has(key)) return forwarded(response);
  const data = await response.json();
  if (typeof data.session_token !== "string") return problem(503, "identity_unavailable");
  await remember(data.session_token, data.expires_at);
  if (prior?.kind === "guest" && uuid.test(prior.guest_id) && uuid.test(data.account_id)) {
    const merged = await upstream("reading", "/internal/qa/merge", {
      method: "POST", json: { guest_id: prior.guest_id, account_id: data.account_id },
    }).then((result) => result.ok).catch(() => false);
    if (!merged) console.warn("Astrology Q&A guest history merge unavailable");
  }
  return Response.json({
    signedIn: true, ...(data.recovery_code ? { recoveryCode: data.recovery_code } : {}),
  }, { headers: { "Cache-Control": "private, no-store" } });
}

type Context = { params: Promise<{ route: string[] }> };
async function handle(request: Request, context: Context) {
  const { route } = await context.params;
  const key = route.join("/");
  const method = request.method;
  if (method !== "GET" && !sameOrigin(request)) return problem(403, "origin");
  try {
    const token = await session();
    const json = method === "POST" || method === "PUT" ? await readJson(request) : undefined;

    if (key === "auth/logout" && method === "DELETE") {
      if (token) {
        const response = await upstream("identity", "/sessions/current", { method, token });
        if (!response.ok && response.status !== 401) return forwarded(response);
      }
      await forget();
      return new Response(null, { status: 204 });
    }
    if (method === "POST" && Object.hasOwn(authPaths, key)) return await authAction(key, json!, token);
    if (key === "profile" && ["GET", "PUT", "DELETE"].includes(method)) {
      if (!token && method !== "PUT") return problem(404, "no_profile");
      const first = await upstream("identity", "/me/astro-profile", { method, token: token ?? await guest(), json });
      if (first.status === 401 && token && method === "PUT") {
        await first.body?.cancel();
        return forwarded(await upstream("identity", "/me/astro-profile", { method, token: await guest(), json }));
      }
      return forwarded(first);
    }
    if (key === "chart" && method === "GET") {
      if (!token) return problem(404, "no_profile");
      const profile = await upstream("identity", "/me/astro-profile", { token });
      if (!profile.ok) return forwarded(profile);
      const saved: Profile = await profile.json();
      const { birth, zone, lat, lon, timeKnown } = saved.birth;
      const chart = await upstream("chart", "/astro/chart", { method: "POST", json: { birth, zone, lat, lon, timeKnown, houseSystem: saved.houseSystem } });
      if (!chart.ok) return forwarded(chart);
      const { instantUtc: _birthInstant, ...safe } = await chart.json();
      void _birthInstant;
      return Response.json(safe, { headers: { "Cache-Control": "private, no-store" } });
    }
    if (method === "POST" && ["readings/basic", "readings/today"].includes(key)) {
      if (!token) return problem(409, "no_profile");
      return forwarded(await upstream("reading", "/astro/" + key, { method, token, json }));
    }

    const qaPath = key === "qa/free-quota" && method === "GET"
      || key === "qa/readings" && ["GET", "POST", "DELETE"].includes(method)
      || route.length === 3 && route[0] === "qa" && route[1] === "readings" && uuid.test(route[2]) && method === "GET"
      || route.length === 4 && route[0] === "qa" && route[1] === "readings" && uuid.test(route[2]) && route[3] === "follow-ups" && method === "POST";
    if (qaPath) {
      if (!token) return problem(401, "session_required");
      return forwarded(await upstream("reading", "/astro/" + key, { method, token, json, timing: 95_000 }));
    }

    if (key === "products" && method === "GET") return forwarded(await upstream("payment", "/products?site=astro&currency=VND"));
    if (key === "viewer" && method === "GET") {
      if (!token) return Response.json({ kind: "anon" }, { headers: { "Cache-Control": "private, no-store" } });
      const me = await upstream("identity", "/me", { token });
      if (me.status === 401) {
        await forget();
        return Response.json({ kind: "anon" }, { headers: { "Cache-Control": "private, no-store" } });
      }
      return forwarded(me);
    }
    if (key === "entitlements" && method === "GET") {
      if (!token) return problem(401, "session_required");
      return forwarded(await upstream("identity", "/me/entitlements", { token }));
    }
    const orderPath = route[0] === "orders" && (route.length === 1 || route.length === 2 && uuid.test(route[1]) && method === "GET");
    if (orderPath) {
      if (!token) return problem(401, "session_required");
      const me = await upstream("identity", "/me", { token });
      if (!me.ok) return forwarded(me);
      const viewer = await me.json();
      if (viewer.kind !== "account" || !uuid.test(viewer.account_id)) return problem(403, "account_required");
      if (method === "POST") {
        return forwarded(await upstream("payment", "/orders", { method, json: {
          account_id: viewer.account_id, site: "astro", product_code: json?.product_code,
          currency: "VND", provider: "SEPAY", adult_confirmed: json?.adult_confirmed === true,
        } }));
      }
      if (method === "GET") return forwarded(await upstream("payment", "/" + key + "?account_id=" + viewer.account_id));
    }
    return problem(404, "route_not_found");
  } catch (error) {
    if (error instanceof Response) return error;
    console.warn("Astrology upstream unavailable");
    return problem(503, "dependency_unavailable");
  }
}
export { handle as GET, handle as POST, handle as PUT, handle as DELETE };
