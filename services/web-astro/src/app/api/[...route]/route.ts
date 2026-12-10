import "@/lib/site";
import { logRefusalOrThrow } from "@platform/web-core/degrade";
import { clientIp } from "@platform/web-core/clientIp";
import { upstreamFetch, upstreamJson, UpstreamProblem, type FetchOpts, type Svc } from "@platform/web-core/http";
import { isUuid } from "@platform/web-core/ids";
import { me, type LoginSession } from "@platform/web-core/identity";
import { completeLogin } from "@platform/web-core/login";
import { finishOAuth, isProvider, startLogin } from "@platform/web-core/oauthLogin";
import { BodyProblem, forwardResponse as forwarded, problem, readJsonObject } from "@platform/web-core/route";
import { assertSameOrigin, ForbiddenOrigin } from "@platform/web-core/sameOrigin";
import { clearSessionCookie, ensureSession, readSessionToken, type LoginGuest } from "@platform/web-core/session";
import type { Profile } from "@/lib/astro";

const authPaths: Record<string, string> = {
  "auth/magic": "/auth/magic-links", "auth/verify": "/auth/magic-links/verify",
  "auth/signup": "/auth/password/signup", "auth/login": "/auth/password/login",
  "auth/reset-request": "/auth/password/reset-requests", "auth/reset": "/auth/password/resets",
  "auth/verify-email": "/auth/email-verifications/verify", "auth/recover": "/auth/password/recover",
};
const sessionIssuers = new Set(["auth/verify", "auth/login", "auth/signup", "auth/reset", "auth/recover"]);
/** identity caps mail and login attempts per client: these carry the browser's IP (Cf-Connecting-IP). */
const perClient = new Set(["auth/magic", "auth/signup", "auth/login", "auth/reset-request", "auth/recover"]);
const noStore = { headers: { "Cache-Control": "private, no-store" } };

type Call = { method?: "GET" | "POST" | "PUT" | "DELETE"; token?: string; json?: unknown; timing?: number; headers?: Record<string, string> };

/** An upstream call whose answer the browser reads as is (JSON, problem or SSE); X-Site and the internal token are the core's. */
function upstream(service: Svc, path: string, options: Call = {}): Promise<Response> {
  const opts: FetchOpts = {
    method: options.method,
    bearer: options.token,
    body: options.json,
    headers: options.headers,
    timeoutMs: options.timing ?? 8000,
    accept: "application/json, application/problem+json, text/event-stream",
  };
  return upstreamFetch(service, path, opts);
}

/** A fresh guest session (cookie set); its token. */
const guest = () => ensureSession({ renew: true });

/** The guest whose history follows the user into the account being logged into, or null. */
async function priorGuest(token?: string): Promise<LoginGuest | null> {
  if (!token) return null;
  try {
    const who = await me(token);
    return who.kind === "guest" ? { guestId: who.guest_id, token } : null;
  } catch (e) {
    // A revoked or expired cookie session: nothing to merge.
    if (e instanceof UpstreamProblem && e.status === 401) return null;
    throw e;
  }
}

async function authAction(key: string, json: Record<string, unknown>, token?: string) {
  const guestToken = token ?? (key === "auth/magic" || key === "auth/signup" || key === "auth/login" ? await guest() : undefined);
  const prior = sessionIssuers.has(key) ? await priorGuest(guestToken) : null;
  const ip = perClient.has(key) ? await clientIp() : undefined;
  const response = await upstream("identity", authPaths[key], {
    method: "POST", json: { ...json, lang: "vi" }, token: guestToken, headers: ip ? { "x-client-ip": ip } : undefined,
  });
  if (!response.ok || !sessionIssuers.has(key)) return forwarded(response);
  const data = await upstreamJson<LoginSession & { recovery_code?: string }>("identity", response);
  if (typeof data.session_token !== "string" || typeof data.expires_at !== "string" || typeof data.account_id !== "string") {
    return problem(503, "identity_unavailable");
  }
  await completeLogin(data, prior);
  return Response.json({ signedIn: true, ...(data.recovery_code ? { recoveryCode: data.recovery_code } : {}) }, noStore);
}

type Context = { params: Promise<{ route: string[] }> };
async function handle(request: Request, context: Context) {
  const { route } = await context.params;
  const key = route.join("/");
  const method = request.method as NonNullable<Call["method"]>;
  if (method !== "GET") {
    try {
      assertSameOrigin(request);
    } catch (e) {
      if (e instanceof ForbiddenOrigin) return problem(403, "origin");
      throw e;
    }
  }
  try {
    // Social login: POST /api/auth/<provider> starts, GET /api/auth/<provider>/callback finishes (the core's flow).
    if (route[0] === "auth" && isProvider(route[1] ?? "")) {
      const provider = route[1] as "google" | "facebook";
      if (route.length === 2 && method === "POST") return await startLogin(request, provider);
      if (route.length === 3 && route[2] === "callback" && method === "GET") return await finishOAuth(request, provider);
    }
    const token = await readSessionToken();
    const json = method === "POST" || method === "PUT" ? await readJsonObject(request) : undefined;

    if (key === "auth/logout" && method === "DELETE") {
      if (token) {
        const response = await upstream("identity", "/sessions/current", { method, token });
        if (!response.ok && response.status !== 401) return forwarded(response);
      }
      await clearSessionCookie();
      return new Response(null, { status: 204 });
    }
    if (method === "POST" && Object.hasOwn(authPaths, key)) return await authAction(key, json!, token);
    if (key === "profile" && (method === "GET" || method === "PUT" || method === "DELETE")) {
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
      const saved = await upstreamJson<Profile>("identity", profile);
      const { birth, zone, lat, lon, timeKnown } = saved.birth;
      const chart = await upstream("chart", "/astro/chart", { method: "POST", json: { birth, zone, lat, lon, timeKnown, houseSystem: saved.houseSystem } });
      if (!chart.ok) return forwarded(chart);
      const { instantUtc: _birthInstant, ...safe } = await upstreamJson<Record<string, unknown>>("chart", chart);
      void _birthInstant;
      return Response.json(safe, noStore);
    }
    if (method === "POST" && ["readings/basic", "readings/today"].includes(key)) {
      if (!token) return problem(409, "no_profile");
      return forwarded(await upstream("reading", "/astro/" + key, { method, token, json }));
    }

    const qaPath = key === "qa/free-quota" && method === "GET"
      || key === "qa/readings" && ["GET", "POST", "DELETE"].includes(method)
      || route.length === 3 && route[0] === "qa" && route[1] === "readings" && isUuid(route[2]) && method === "GET"
      || route.length === 4 && route[0] === "qa" && route[1] === "readings" && isUuid(route[2]) && route[3] === "follow-ups" && method === "POST";
    if (qaPath) {
      if (!token) return problem(401, "session_required");
      return forwarded(await upstream("reading", "/astro/" + key, { method, token, json, timing: 95_000 }));
    }

    if (key === "products" && method === "GET") return forwarded(await upstream("payment", "/products?site=astro&currency=VND"));
    if (key === "viewer" && method === "GET") {
      if (!token) return Response.json({ kind: "anon" }, noStore);
      const viewer = await upstream("identity", "/me", { token });
      if (viewer.status === 401) {
        await clearSessionCookie();
        return Response.json({ kind: "anon" }, noStore);
      }
      return forwarded(viewer);
    }
    if (key === "entitlements" && method === "GET") {
      if (!token) return problem(401, "session_required");
      return forwarded(await upstream("identity", "/me/entitlements", { token }));
    }
    const orderPath = route[0] === "orders" && (route.length === 1 || route.length === 2 && isUuid(route[1]) && method === "GET");
    if (orderPath) {
      if (!token) return problem(401, "session_required");
      const who = await upstream("identity", "/me", { token });
      if (!who.ok) return forwarded(who);
      const viewer = await upstreamJson<{ kind?: string; account_id?: string }>("identity", who);
      if (viewer.kind !== "account" || !isUuid(viewer.account_id)) return problem(403, "account_required");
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
    if (error instanceof BodyProblem) return error.response;
    // Down or timed out: already logged by the core; a refusal (wrong internal token...): logged here; a bug rethrows.
    logRefusalOrThrow(error, "astro-api");
    return problem(503, "dependency_unavailable");
  }
}
export { handle as GET, handle as POST, handle as PUT, handle as DELETE };
