import "server-only";
import { createHash, randomBytes, timingSafeEqual } from "node:crypto";
import { cookies } from "next/headers";
import { coreConfig } from "./config";
import { siteSafeNext } from "./safeNext";
import { site } from "./site";

/** `<prefix>_<name>` (tv_next, astro_oidc...). */
const named = (name: string) => `${site().cookiePrefix}_${name}`;
const NEXT_MAX_AGE_S = 15 * 60;
const OIDC_MAX_AGE_S = 10 * 60;

const base = (path: string) => ({ httpOnly: true, sameSite: "lax" as const, path, secure: coreConfig().cookieSecure });

/** Remembers where to land after login (validated now and again when taken), for 15 minutes. */
export async function rememberNext(raw: string | null | undefined): Promise<void> {
  (await cookies()).set(named("next"), siteSafeNext(raw), { ...base("/"), maxAge: NEXT_MAX_AGE_S });
}

/** The post-login path (default: the site's routes.defaultNext); the cookie is cleared. */
export async function takeNext(): Promise<string> {
  const jar = await cookies();
  const name = named("next");
  const v = jar.get(name)?.value;
  if (v !== undefined) jar.delete({ name, ...base("/") });
  return siteSafeNext(v);
}

/** `path` is the provider callback the state cookie is scoped to (Google's by default). */
export async function setOidcState(state: string, path: string = site().routes.google.callbackPath): Promise<void> {
  (await cookies()).set(named("oidc"), state, { ...base(path), maxAge: OIDC_MAX_AGE_S });
}

/** The OIDC state stored at start, if any; single use (the cookie is cleared). */
export async function takeOidcState(path: string = site().routes.google.callbackPath): Promise<string | undefined> {
  const jar = await cookies();
  const name = named("oidc");
  const v = jar.get(name)?.value;
  if (v !== undefined) jar.delete({ name, ...base(path) });
  return v || undefined;
}

// ---- Login binding: merge guest data only into a login started in this browser ----

const LOGIN_MAX_AGE_S = 15 * 60; // longer than a Google/Facebook round trip
const B64URL_43 = /^[A-Za-z0-9_-]{43}$/;

const prefixed = (name: string) => (coreConfig().cookieSecure ? `__Host-${name}` : name);
const loginCookie = () => prefixed(named("login"));

/** sha256(nonce:session) - ties the nonce to the session token without storing the token. */
const tag = (nonce: string, session: string) =>
  createHash("sha256").update(`${named("login")}:${nonce}:${session}`).digest("base64url");

/**
 * When a provider login starts (Google, Facebook): a random nonce bound to this browser's
 * session token, so the callback can tell a login this browser asked for from a forwarded one.
 */
export async function bindLoginToSession(session: string): Promise<void> {
  const nonce = randomBytes(32).toString("base64url");
  (await cookies()).set(loginCookie(), `${nonce}.${tag(nonce, session)}`, { ...base("/"), maxAge: LOGIN_MAX_AGE_S });
}

/**
 * True only when this browser started the login with this very session (constant time). Does not
 * consume the binding: a confirmation that fails transiently (identity down, a timeout) must be able
 * to retry and still merge the guest. Call clearLoginBinding() once the link is verified or dead.
 */
export async function peekLoginBinding(session: string | undefined): Promise<boolean> {
  const v = (await cookies()).get(loginCookie())?.value;
  if (v === undefined || !session) return false;
  const [nonce, got, ...rest] = v.split(".");
  if (rest.length > 0 || !B64URL_43.test(nonce ?? "") || !B64URL_43.test(got ?? "")) return false;
  return timingSafeEqual(Buffer.from(got), Buffer.from(tag(nonce, session)));
}

/** Consumes the binding (single use): after a verified login, a dead link or an explicit cancel. */
export async function clearLoginBinding(): Promise<void> {
  const jar = await cookies();
  const name = loginCookie();
  if (jar.get(name) !== undefined) jar.delete({ name, ...base("/") });
}

/** peekLoginBinding then clearLoginBinding, for a flow that cannot be retried (the OIDC callback). */
export async function takeLoginBinding(session: string | undefined): Promise<boolean> {
  const bound = await peekLoginBinding(session);
  await clearLoginBinding();
  return bound;
}

// ---- The recovery code, shown once after sign-up, recovery or regeneration ----

/** Scoped to the page that shows it; 10 minutes; cleared by "Tôi đã lưu". */
const recoveryCodePath = () => site().routes.recoveryCodePath;
const rcCookie = () => named("rc");
const RC_MAX_AGE_S = 10 * 60;
const RC_SHAPE = /^[0-9A-Z]{5}(-[0-9A-Z]{5}){3}$/;

export async function setShownRecoveryCode(code: string): Promise<void> {
  if (!RC_SHAPE.test(code)) return;
  (await cookies()).set(rcCookie(), code, { ...base(recoveryCodePath()), maxAge: RC_MAX_AGE_S });
}

/** The code to show, if any (read in a server component: not cleared here). */
export async function readShownRecoveryCode(): Promise<string | undefined> {
  const v = (await cookies()).get(rcCookie())?.value;
  return v && RC_SHAPE.test(v) ? v : undefined;
}

export async function clearShownRecoveryCode(): Promise<void> {
  const jar = await cookies();
  if (jar.get(rcCookie()) !== undefined) jar.delete({ name: rcCookie(), ...base(recoveryCodePath()) });
}
