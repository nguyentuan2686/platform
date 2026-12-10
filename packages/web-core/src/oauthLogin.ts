import "server-only";
import { timingSafeEqual } from "node:crypto";
import { coreConfig } from "./config";
import {
  completeIdentityLink,
  facebookAuthorization,
  facebookCallback,
  googleAuthorization,
  googleCallback,
  startIdentityLink,
  type GoogleAuthorization,
  type LoginProvider,
  type LoginSession,
} from "./identity";
import { completeLogin } from "./login";
import { bindLoginToSession, rememberNext, setOidcState, takeLoginBinding, takeNext, takeOidcState } from "./loginCookies";
import { notFound, seeOther } from "./responses";
import { assertSameOrigin, forbidden, ForbiddenOrigin } from "./sameOrigin";
import { getViewer, loginGuest, readSessionToken } from "./session";
import { site } from "./site";
import { logRefusalOrThrow } from "./degrade";
import { log } from "./log";
import { svcName, UpstreamProblem } from "./http";

type Provider = {
  name: string;
  /** The only origin identity-svc may send the browser to for this provider. */
  origin: string;
  enabled: () => boolean;
  callbackPath: () => string;
  errorPath: () => string;
  authorize: (redirectUri: string, guestBearer?: string) => Promise<GoogleAuthorization>;
  callback: (code: string, state: string, guestBearer?: string) => Promise<LoginSession>;
};

// Lazy references: a test may mock only one provider's identity calls; paths come from the configured site.
const PROVIDERS: Record<LoginProvider, Provider> = {
  google: {
    name: "Google",
    origin: "https://accounts.google.com",
    enabled: () => coreConfig().googleLogin,
    callbackPath: () => site().routes.google.callbackPath,
    errorPath: () => site().routes.google.errorPath,
    authorize: (r, b) => googleAuthorization(r, b),
    callback: (c, s, b) => googleCallback(c, s, b),
  },
  facebook: {
    name: "Facebook",
    origin: "https://www.facebook.com",
    enabled: () => coreConfig().facebookLogin,
    callbackPath: () => site().routes.facebook.callbackPath,
    errorPath: () => site().routes.facebook.errorPath,
    authorize: (r, b) => facebookAuthorization(r, b),
    callback: (c, s, b) => facebookCallback(c, s, b),
  },
};

/** The state cookie of a link started from the account page carries this prefix. */
const LINK_PREFIX = "link:";
const MAX_PARAM = 2048;

export function isProvider(v: string): v is LoginProvider {
  return v === "google" || v === "facebook";
}

/** The provider logins switched on for this deployment, in display order (the login buttons). */
export function enabledProviders(): { id: LoginProvider; name: string }[] {
  return (["google", "facebook"] as const).filter((id) => PROVIDERS[id].enabled()).map((id) => ({ id, name: PROVIDERS[id].name }));
}

/** The redirect URI registered with identity-svc (OIDC_REDIRECT_URIS / OIDC_FACEBOOK_REDIRECT_URIS). */
export function redirectUri(name: LoginProvider): string {
  return coreConfig().webOrigin + PROVIDERS[name].callbackPath();
}

function sameState(a: string, b: string): boolean {
  const x = Buffer.from(a);
  const y = Buffer.from(b);
  return x.length === y.length && timingSafeEqual(x, y);
}

/** The provider URL, refusing anything but https on the provider's own host without userinfo (logged without the URL). */
function safeProviderUrl(raw: string, p: Provider): URL | null {
  let url: URL;
  try {
    url = new URL(raw);
  } catch (e) {
    if (!(e instanceof TypeError)) throw e;
    log("error", "oauth authorization url refused", { upstream: svcName("identity"), reason: "unparsable" });
    return null;
  }
  if (url.protocol !== "https:") {
    log("error", "oauth authorization url refused", { upstream: svcName("identity"), reason: "not_https" });
    return null;
  }
  if (url.origin !== p.origin || url.username || url.password) {
    log("error", "oauth authorization url refused", { upstream: svcName("identity"), reason: "foreign_host" });
    return null;
  }
  return url;
}

async function formNext(req: Request): Promise<string | null> {
  try {
    const v = (await req.formData()).get("next");
    return typeof v === "string" ? v : null;
  } catch {
    /* catch-ok: no form body, so the default landing page */
    return null;
  }
}

/**
 * Starts a login ("Tiếp tục với Google/Facebook"). identity-svc owns the state (and for Google the
 * nonce and PKCE); the web keeps the state in a short cookie scoped to the callback, binding it to
 * this browser.
 */
export async function startLogin(req: Request, name: LoginProvider): Promise<Response> {
  try {
    assertSameOrigin(req);
  } catch (e) {
    if (e instanceof ForbiddenOrigin) return forbidden();
    throw e;
  }
  const p = PROVIDERS[name];
  if (!p.enabled()) return notFound();
  const next = await formNext(req);
  let url: URL | null;
  let session: string | undefined;
  try {
    const guest = await loginGuest({ create: true });
    const auth = await p.authorize(redirectUri(name), guest?.token);
    url = safeProviderUrl(auth.authorization_url, p);
    if (!url) return seeOther(p.errorPath());
    await setOidcState(auth.state, p.callbackPath());
    session = guest?.token ?? (await readSessionToken());
  } catch (e) {
    logRefusalOrThrow(e, `${name}-start`); // down: logged by http.ts; any refusal: logged here
    return seeOther(p.errorPath());
  }
  if (session) await bindLoginToSession(session);
  await rememberNext(next);
  return seeOther(url.toString());
}

/** Starts linking the provider to the logged-in account (the "Liên kết" button). */
export async function startLink(req: Request, name: LoginProvider): Promise<Response> {
  try {
    assertSameOrigin(req);
  } catch (e) {
    if (e instanceof ForbiddenOrigin) return forbidden();
    throw e;
  }
  const p = PROVIDERS[name];
  if (!p.enabled()) return notFound();
  const viewer = await getViewer();
  if (viewer.kind !== "account") return seeOther(`${site().routes.loginPath}?next=${site().routes.accountPath}`);
  try {
    const auth = await startIdentityLink(name, viewer.token, redirectUri(name));
    const url = safeProviderUrl(auth.authorization_url, p);
    if (!url) return seeOther(site().routes.linkErrorPath);
    await setOidcState(LINK_PREFIX + auth.state, p.callbackPath());
    return seeOther(url.toString());
  } catch (e) {
    logRefusalOrThrow(e, `${name}-link-start`);
    return seeOther(site().routes.linkErrorPath);
  }
}

/**
 * The provider's redirect back (the only GET that changes state). Bound to this browser by the
 * <prefix>_oidc cookie: a missing or different state never reaches identity-svc. A `link:` state
 * completes a link with the account session; any other logs in. Code and state are never logged.
 */
export async function finishOAuth(req: Request, name: LoginProvider): Promise<Response> {
  const p = PROVIDERS[name];
  if (!p.enabled()) return notFound();
  const q = new URL(req.url).searchParams;
  const code = q.get("code");
  const state = q.get("state");
  const stored = await takeOidcState(p.callbackPath());
  const link = stored?.startsWith(LINK_PREFIX) ?? false;
  const expected = link ? stored!.slice(LINK_PREFIX.length) : stored;
  const bad = link ? site().routes.linkErrorPath : p.errorPath();
  if (!code || !state || !expected || code.length > MAX_PARAM || !sameState(state, expected)) {
    return seeOther(bad);
  }
  if (link) return finishLink(name, code, state);
  try {
    const guest = await loginGuest({ create: false });
    // Merge only into a login this browser started with this same session (<prefix>_login, set at start).
    const bound = await takeLoginBinding(guest?.token ?? (await readSessionToken()));
    const login = await p.callback(code, state, bound ? guest?.token : undefined);
    await completeLogin(login, bound ? guest : null);
  } catch (e) {
    // A 401 is a stale or replayed code/state (the user reloaded the callback): expected.
    if (e instanceof UpstreamProblem && e.status === 401) return seeOther(p.errorPath());
    logRefusalOrThrow(e, `${name}-callback`);
    return seeOther(p.errorPath());
  }
  return seeOther(await takeNext());
}

async function finishLink(name: LoginProvider, code: string, state: string): Promise<Response> {
  const viewer = await getViewer();
  if (viewer.kind !== "account") return seeOther(site().routes.linkErrorPath);
  try {
    await completeIdentityLink(name, viewer.token, code, state);
  } catch (e) {
    if (e instanceof UpstreamProblem && e.status === 409) {
      return seeOther(`${site().routes.linkErrorPath}&ly-do=${e.reason === "identity_in_use" ? "da-dung" : "da-co"}`);
    }
    if (e instanceof UpstreamProblem && e.status === 401) return seeOther(site().routes.linkErrorPath);
    logRefusalOrThrow(e, `${name}-link`);
    return seeOther(site().routes.linkErrorPath);
  }
  return seeOther(site().routes.linkDonePath + name);
}
