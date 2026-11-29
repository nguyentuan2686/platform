import "server-only";
import { timingSafeEqual } from "node:crypto";
import { cfg } from "@/lib/config";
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
} from "@/lib/identity";
import {
  FACEBOOK_CALLBACK_PATH,
  FACEBOOK_ERROR_PATH,
  GOOGLE_ERROR_PATH,
  LINK_DONE_PATH,
  LINK_ERROR_PATH,
  OIDC_CALLBACK_PATH,
  facebookRedirectUri,
  googleRedirectUri,
  notFound,
  seeOther,
} from "@/lib/googleLogin";
import { completeLogin } from "@/lib/login";
import { bindLoginToSession, rememberNext, setOidcState, takeLoginBinding, takeNext, takeOidcState } from "@/lib/loginCookies";
import { assertSameOrigin, forbidden, ForbiddenOrigin } from "@/lib/sameOrigin";
import { getViewer, loginGuest, readSessionToken } from "@/lib/session";
import { logRefusalOrThrow } from "@/lib/degrade";
import { log } from "@/lib/log";
import { UpstreamProblem } from "@/lib/upstream";

type Provider = {
  enabled: () => boolean;
  callbackPath: string;
  errorPath: string;
  redirectUri: () => string;
  authorize: (redirectUri: string, guestBearer?: string) => Promise<GoogleAuthorization>;
  callback: (code: string, state: string, guestBearer?: string) => Promise<LoginSession>;
};

// Lazy references: a test may mock only one provider's identity calls.
const PROVIDERS: Record<LoginProvider, Provider> = {
  google: {
    enabled: () => cfg().googleLogin,
    callbackPath: OIDC_CALLBACK_PATH,
    errorPath: GOOGLE_ERROR_PATH,
    redirectUri: () => googleRedirectUri(),
    authorize: (r, b) => googleAuthorization(r, b),
    callback: (c, s, b) => googleCallback(c, s, b),
  },
  facebook: {
    enabled: () => cfg().facebookLogin,
    callbackPath: FACEBOOK_CALLBACK_PATH,
    errorPath: FACEBOOK_ERROR_PATH,
    redirectUri: () => facebookRedirectUri(),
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

function sameState(a: string, b: string): boolean {
  const x = Buffer.from(a);
  const y = Buffer.from(b);
  return x.length === y.length && timingSafeEqual(x, y);
}

/** The provider URL, refusing anything that is not https (logged without the URL). */
function safeProviderUrl(raw: string): URL | null {
  let url: URL;
  try {
    url = new URL(raw);
  } catch (e) {
    if (!(e instanceof TypeError)) throw e;
    log("error", "oauth authorization url refused", { upstream: "identity-svc", reason: "unparsable" });
    return null;
  }
  if (url.protocol !== "https:") {
    log("error", "oauth authorization url refused", { upstream: "identity-svc", reason: "not_https" });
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
    const auth = await p.authorize(p.redirectUri(), guest?.token);
    url = safeProviderUrl(auth.authorization_url);
    if (!url) return seeOther(p.errorPath);
    if (name === "google") await setOidcState(auth.state);
    else await setOidcState(auth.state, p.callbackPath);
    session = guest?.token ?? (await readSessionToken());
  } catch (e) {
    logRefusalOrThrow(e, `${name}-start`); // down: logged by http.ts; any refusal: logged here
    return seeOther(p.errorPath);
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
  if (viewer.kind !== "account") return seeOther("/vi/dang-nhap?next=/vi/tai-khoan");
  try {
    const auth = await startIdentityLink(name, viewer.token, p.redirectUri());
    const url = safeProviderUrl(auth.authorization_url);
    if (!url) return seeOther(LINK_ERROR_PATH);
    await setOidcState(LINK_PREFIX + auth.state, p.callbackPath);
    return seeOther(url.toString());
  } catch (e) {
    logRefusalOrThrow(e, `${name}-link-start`);
    return seeOther(LINK_ERROR_PATH);
  }
}

/**
 * The provider's redirect back (the only GET that changes state). Bound to this browser by the
 * tv_oidc cookie: a missing or different state never reaches identity-svc. A `link:` state
 * completes a link with the account session; any other logs in. Code and state are never logged.
 */
export async function finishOAuth(req: Request, name: LoginProvider): Promise<Response> {
  const p = PROVIDERS[name];
  if (!p.enabled()) return notFound();
  const q = new URL(req.url).searchParams;
  const code = q.get("code");
  const state = q.get("state");
  const stored = name === "google" ? await takeOidcState() : await takeOidcState(p.callbackPath);
  const link = stored?.startsWith(LINK_PREFIX) ?? false;
  const expected = link ? stored!.slice(LINK_PREFIX.length) : stored;
  const bad = link ? LINK_ERROR_PATH : p.errorPath;
  if (!code || !state || !expected || code.length > MAX_PARAM || !sameState(state, expected)) {
    return seeOther(bad);
  }
  if (link) return finishLink(name, code, state);
  try {
    const guest = await loginGuest({ create: false });
    // Merge only into a login this browser started with this same session (tv_login, set at start).
    const bound = await takeLoginBinding(guest?.token ?? (await readSessionToken()));
    const login = await p.callback(code, state, bound ? guest?.token : undefined);
    await completeLogin(login, bound ? guest : null);
  } catch (e) {
    // A 401 is a stale or replayed code/state (the user reloaded the callback): expected.
    if (e instanceof UpstreamProblem && e.status === 401) return seeOther(p.errorPath);
    logRefusalOrThrow(e, `${name}-callback`);
    return seeOther(p.errorPath);
  }
  return seeOther(await takeNext());
}

async function finishLink(name: LoginProvider, code: string, state: string): Promise<Response> {
  const viewer = await getViewer();
  if (viewer.kind !== "account") return seeOther(LINK_ERROR_PATH);
  try {
    await completeIdentityLink(name, viewer.token, code, state);
  } catch (e) {
    if (e instanceof UpstreamProblem && e.status === 409) {
      return seeOther(`${LINK_ERROR_PATH}&ly-do=${e.reason === "identity_in_use" ? "da-dung" : "da-co"}`);
    }
    if (e instanceof UpstreamProblem && e.status === 401) return seeOther(LINK_ERROR_PATH);
    logRefusalOrThrow(e, `${name}-link`);
    return seeOther(LINK_ERROR_PATH);
  }
  return seeOther(LINK_DONE_PATH + name);
}
