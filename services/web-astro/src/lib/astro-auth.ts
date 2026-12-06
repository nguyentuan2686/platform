import "server-only";
import { problem, remember, upstream } from "./upstreams";

export const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

export function astroOrigin() {
  return new URL(process.env.WEB_ASTRO_ORIGIN ?? "http://localhost:3002").origin;
}

export function sameOrigin(request: Request) {
  return request.headers.get("sec-fetch-site") !== "cross-site" && request.headers.get("origin") === astroOrigin();
}

type Viewer = { kind: string; guest_id?: string };

export async function currentViewer(token?: string): Promise<Viewer | null> {
  if (!token) return null;
  const response = await upstream("identity", "/me", { token });
  return response.ok ? response.json() : null;
}

export async function completeLogin(response: Response, prior: Viewer | null) {
  const data = await response.json();
  if (typeof data.session_token !== "string" || typeof data.expires_at !== "string") {
    throw problem(503, "identity_unavailable");
  }
  await remember(data.session_token, data.expires_at);
  if (prior?.kind === "guest" && prior.guest_id && uuid.test(prior.guest_id) && uuid.test(data.account_id)) {
    const merged = await upstream("reading", "/internal/qa/merge", {
      method: "POST", json: { guest_id: prior.guest_id, account_id: data.account_id },
    }).then((result) => result.ok).catch(() => false);
    if (!merged) console.warn("Astrology Q&A guest history merge unavailable");
  }
  return data;
}
