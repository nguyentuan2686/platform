import "server-only";
import { cache } from "react";
import { cookies } from "next/headers";
import { coreConfig } from "./config";
import { site } from "./site";
import { UpstreamProblem } from "./http";
import { createGuest, entitlements, me, type Entitlements } from "./identity";

export type Viewer =
  | { kind: "anon" }
  | { kind: "guest"; guestId: string; token: string }
  | {
      kind: "account";
      accountId: string;
      emailMasked: string;
      /** The account's own name (from Google/Facebook or typed): the only source that may prefill Họ tên. */
      displayName: string;
      /** The login name of an account with a password ("" otherwise); the header shows it when displayName is empty. */
      username: string;
      token: string;
      entitlements: Entitlements;
      isAdmin: boolean;
    };

const ONE_DAY_S = 86400;

/** `__Host-` (Secure, Path=/, no Domain) in prod; a plain name for local http. */
export function sessionCookieName(): string {
  const name = `${site().cookiePrefix}_sid`;
  return coreConfig().cookieSecure ? `__Host-${name}` : name;
}

export async function readSessionToken(): Promise<string | undefined> {
  const v = (await cookies()).get(sessionCookieName())?.value;
  return v ? v : undefined;
}

/** HttpOnly; SameSite=Lax; Path=/ (+ Secure), living until the session's expires_at. */
export async function setSessionCookie(token: string, expiresAt: string): Promise<void> {
  const ms = Date.parse(expiresAt) - Date.now();
  // Unparsable expires_at (never expected): one day rather than a cookie deleted at once.
  const maxAge = Number.isFinite(ms) ? Math.max(0, Math.floor(ms / 1000)) : ONE_DAY_S;
  (await cookies()).set(sessionCookieName(), token, {
    httpOnly: true,
    sameSite: "lax",
    path: "/",
    secure: coreConfig().cookieSecure,
    maxAge,
  });
}

export async function clearSessionCookie(): Promise<void> {
  (await cookies()).delete({ name: sessionCookieName(), path: "/", secure: coreConfig().cookieSecure, httpOnly: true, sameSite: "lax" });
}

/**
 * The session token, creating a guest (and its cookie) when there is none. `renew` replaces a
 * cookie identity no longer accepts. Call only from server actions or route handlers (sets a cookie).
 */
export async function ensureSession(opts: { renew?: boolean } = {}): Promise<string> {
  if (!opts.renew) {
    const existing = await readSessionToken();
    if (existing) return existing;
  }
  const g = await createGuest();
  await setSessionCookie(g.session_token, g.expires_at);
  return g.session_token;
}

/** Who is browsing, once per request. A cookie identity rejects (401) reads as anonymous. */
export const getViewer = cache(async (): Promise<Viewer> => {
  const token = await readSessionToken();
  if (!token) return { kind: "anon" };
  try {
    const who = await me(token);
    if (who.kind === "guest") return { kind: "guest", guestId: who.guest_id, token };
    const ent = await entitlements(token);
    return {
      kind: "account",
      accountId: who.account_id,
      emailMasked: who.email_masked ?? "",
      displayName: who.display_name ?? "",
      username: who.username ?? "",
      token,
      entitlements: ent,
      // ADMIN_ACCOUNT_IDS here, or identity-svc's own admin list (ADMIN_EMAILS / ADMIN_USERNAMES): both server-side only.
      isAdmin: coreConfig().adminIds.has(who.account_id) || ent.admin === true,
    };
  } catch (e) {
    if (e instanceof UpstreamProblem && e.status === 401) return { kind: "anon" };
    throw e;
  }
});

export type LoginGuest = { guestId?: string; token: string };

/**
 * The guest whose data should follow the user into the account being logged into.
 * - guest cookie → that guest and its bearer;
 * - account cookie → null (no guest bearer: an account is never "merged");
 * - none or rejected → a fresh guest when `create` (a login start creates the session lazily), else null.
 */
export async function loginGuest(opts: { create: boolean }): Promise<LoginGuest | null> {
  const viewer = await getViewer();
  if (viewer.kind === "guest") return { guestId: viewer.guestId, token: viewer.token };
  if (viewer.kind === "account" || !opts.create) return null;
  const g = await createGuest();
  await setSessionCookie(g.session_token, g.expires_at);
  return { guestId: g.guest_id, token: g.session_token };
}
