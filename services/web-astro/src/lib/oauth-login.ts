import "server-only";
import { createHash, timingSafeEqual } from "node:crypto";
import { cookies } from "next/headers";
import { astroOrigin, completeLogin, currentViewer } from "./astro-auth";
import { guest, problem, session, upstream } from "./upstreams";

const providers = {
  google: { name: "Google", enabled: () => process.env.ASTRO_GOOGLE_LOGIN === "1", origin: "https://accounts.google.com" },
  facebook: { name: "Facebook", enabled: () => process.env.ASTRO_FACEBOOK_LOGIN === "1", origin: "https://www.facebook.com" },
};
type Provider = keyof typeof providers;
const maxParam = 2048;

export function enabledOAuthProviders() {
  return (Object.keys(providers) as Provider[]).filter((key) => providers[key].enabled())
    .map((id) => ({ id, name: providers[id].name }));
}

export function parseOAuthRoute(route: string[], method: string) {
  const [auth, provider, action] = route;
  if (auth !== "auth" || !Object.hasOwn(providers, provider)) return;
  if (route.length === 2 && method === "POST") return { provider: provider as Provider, callback: false };
  if (route.length === 3 && action === "callback" && method === "GET") return { provider: provider as Provider, callback: true };
}

const callbackPath = (provider: Provider) => "/api/auth/" + provider + "/callback";
const cookieName = (provider: Provider) => "astro_oauth_" + provider;
const digest = (token: string) => createHash("sha256").update(token).digest("hex");
const options = (provider: Provider) => ({
  httpOnly: true, sameSite: "lax" as const, secure: process.env.COOKIE_SECURE !== "0", path: callbackPath(provider),
});

function redirect(location: string) {
  return new Response(null, { status: 303, headers: { Location: location, "Cache-Control": "private, no-store", "Referrer-Policy": "no-referrer" } });
}

function account(error = false) {
  return redirect("/vi/tai-khoan" + (error ? "?oauth=error" : ""));
}

function exact(a: string, b: string) {
  const first = Buffer.from(a), second = Buffer.from(b);
  return first.length === second.length && timingSafeEqual(first, second);
}

export async function startOAuth(provider: Provider) {
  if (!providers[provider].enabled()) return problem(404, "route_not_found");
  try {
    const existing = await session();
    const prior = await currentViewer(existing);
    if (prior?.kind === "account") return account();
    const token = prior?.kind === "guest" && existing ? existing : await guest();
    const params = new URLSearchParams({ redirect_uri: astroOrigin() + callbackPath(provider) });
    const response = await upstream("identity", "/auth/" + provider + "/authorization?" + params, { token });
    if (!response.ok) return account(true);
    const data = await response.json();
    if (typeof data.state !== "string" || !data.state || data.state.length > maxParam) return account(true);
    const target = new URL(data.authorization_url);
    if (target.origin !== providers[provider].origin || target.username || target.password) return account(true);
    (await cookies()).set(cookieName(provider), JSON.stringify({ state: data.state, binding: digest(token) }),
      { ...options(provider), maxAge: 600 });
    return redirect(target.href);
  } catch {
    return account(true);
  }
}

export async function finishOAuth(request: Request, provider: Provider) {
  if (!providers[provider].enabled()) return problem(404, "route_not_found");
  const jar = await cookies();
  const stored = jar.get(cookieName(provider))?.value;
  jar.set(cookieName(provider), "", { ...options(provider), maxAge: 0 });
  try {
    const query = new URL(request.url).searchParams;
    const code = query.get("code"), state = query.get("state");
    const token = await session();
    if (!stored || !token || !code || !state || code.length > maxParam || state.length > maxParam) return account(true);
    const binding = JSON.parse(stored);
    if (!exact(state, binding.state) || !exact(digest(token), binding.binding)) return account(true);
    const prior = await currentViewer(token);
    if (prior?.kind !== "guest") return account(true);
    const response = await upstream("identity", "/auth/" + provider + "/callback", { method: "POST", token, json: { code, state } });
    if (!response.ok) return account(true);
    await completeLogin(response, prior);
    return account();
  } catch {
    return account(true);
  }
}
