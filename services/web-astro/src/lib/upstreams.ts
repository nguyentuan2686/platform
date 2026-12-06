import "server-only";
import { cookies } from "next/headers";

export type Service = "identity" | "chart" | "reading" | "payment";
const settings: Record<Service, [string, string]> = {
  identity: ["IDENTITY_SVC_URL", "http://127.0.0.1:8084"],
  chart: ["ASTRO_CHART_SVC_URL", "http://127.0.0.1:8086"],
  reading: ["READING_ASTRO_URL", "http://127.0.0.1:8087"],
  payment: ["PAYMENT_SVC_URL", "http://127.0.0.1:8085"],
};

export async function upstream(service: Service, path: string, options: {
  method?: string; token?: string; json?: unknown; timing?: number;
} = {}) {
  const [key, local] = settings[service];
  const headers = new Headers({ "X-Site": "astro", "Accept": "application/json, text/event-stream" });
  const internalToken = process.env.INTERNAL_API_TOKEN;
  if (internalToken) headers.set("X-Internal-Token", internalToken);
  if (options.token) headers.set("Authorization", "Bearer " + options.token);
  if (options.json !== undefined) headers.set("Content-Type", "application/json");
  return fetch(new URL(path, process.env[key] || local), {
    method: options.method ?? "GET", headers, cache: "no-store", redirect: "error",
    signal: AbortSignal.timeout(options.timing ?? 8000),
    body: options.json === undefined ? undefined : JSON.stringify(options.json),
  });
}

export function forwarded(response: Response) {
  const type = response.headers.get("content-type");
  const headers = new Headers({ "Cache-Control": "private, no-store", "X-Content-Type-Options": "nosniff" });
  if (type) headers.set("Content-Type", type);
  if (type?.includes("text/event-stream")) headers.set("X-Accel-Buffering", "no");
  return new Response(response.body, { status: response.status, headers });
}

const secure = () => process.env.COOKIE_SECURE !== "0";
const name = () => secure() ? "__Host-astro_sid" : "astro_sid";
export const session = async () => (await cookies()).get(name())?.value;
export async function remember(token: string, expiresAt: string) {
  const duration = Math.floor((Date.parse(expiresAt) - Date.now()) / 1000);
  if (!token || !Number.isFinite(duration) || duration <= 0) throw new Error("Invalid session");
  (await cookies()).set(name(), token, { httpOnly: true, secure: secure(), sameSite: "lax", path: "/", maxAge: duration });
}

export async function forget() {
  (await cookies()).set(name(), "", { httpOnly: true, secure: secure(), sameSite: "lax", path: "/", maxAge: 0 });
}

export async function guest() {
  const response = await upstream("identity", "/guests", { method: "POST" });
  if (!response.ok) throw new Error("Identity guest unavailable");
  const result = await response.json();
  await remember(result.session_token, result.expires_at);
  return String(result.session_token);
}

export function problem(status: number, reason: string) {
  return Response.json({ type: "urn:astro:" + reason, title: reason, status, reason }, {
    status, headers: { "Content-Type": "application/problem+json", "Cache-Control": "private, no-store" },
  });
}
