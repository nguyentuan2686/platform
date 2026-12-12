import "server-only";
import { cookies } from "next/headers";

export type Service = "identity" | "find";
const settings: Record<Service, [string, string]> = {
  identity: ["IDENTITY_SVC_URL", "http://127.0.0.1:8084"],
  find: ["FIND_SVC_URL", "http://127.0.0.1:8088"],
};

export type UpstreamOptions = {
  method?: string;
  token?: string;
  json?: unknown;
  /** A raw body (multipart image) sent with `contentType`. */
  body?: Uint8Array;
  contentType?: string;
  headers?: Record<string, string>;
  timing?: number;
};

export async function upstream(service: Service, path: string, options: UpstreamOptions = {}) {
  const [key, local] = settings[service];
  const headers = new Headers({ ...options.headers, "X-Site": "find", "Accept": "application/json" });
  const internalToken = process.env.INTERNAL_API_TOKEN;
  if (internalToken) headers.set("X-Internal-Token", internalToken);
  if (options.token) headers.set("Authorization", "Bearer " + options.token);
  if (options.json !== undefined) headers.set("Content-Type", "application/json");
  else if (options.body && options.contentType) headers.set("Content-Type", options.contentType);
  return fetch(new URL(path, process.env[key] || local), {
    method: options.method ?? "GET", headers, cache: "no-store", redirect: "error",
    signal: AbortSignal.timeout(options.timing ?? 8000),
    body: options.json !== undefined ? JSON.stringify(options.json) : options.body as BodyInit | undefined,
  });
}

const passed = ["content-type", "etag"];

/** The upstream status and body with a safe header set (no Location, no upstream cookies). */
export function forwarded(response: Response) {
  const headers = new Headers({ "Cache-Control": "private, no-store", "X-Content-Type-Options": "nosniff" });
  for (const name of passed) {
    const value = response.headers.get(name);
    if (value) headers.set(name, value);
  }
  const body = response.status === 204 || response.status === 304 ? null : response.body;
  return new Response(body, { status: response.status, headers });
}

const secure = () => process.env.COOKIE_SECURE !== "0";
export const sessionCookieName = () => secure() ? "__Host-find_sid" : "find_sid";
export const session = async () => (await cookies()).get(sessionCookieName())?.value || undefined;

export async function remember(token: string, expiresAt: string) {
  const duration = Math.floor((Date.parse(expiresAt) - Date.now()) / 1000);
  if (!token || !Number.isFinite(duration) || duration <= 0) throw new Error("Invalid session");
  (await cookies()).set(sessionCookieName(), token, { httpOnly: true, secure: secure(), sameSite: "lax", path: "/", maxAge: duration });
}

export async function forget() {
  (await cookies()).set(sessionCookieName(), "", { httpOnly: true, secure: secure(), sameSite: "lax", path: "/", maxAge: 0 });
}

export function problem(status: number, reason: string) {
  return Response.json({ type: "urn:find:" + reason, title: reason, status, reason }, {
    status, headers: { "Content-Type": "application/problem+json", "Cache-Control": "private, no-store" },
  });
}
