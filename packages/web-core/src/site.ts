/**
 * The site an app plugs into the core: which upstreams it calls, its cookie prefix, its login routes and the copy of
 * its auth forms. Each app calls configureSite() once, in its `src/lib/site.ts`, and imports the core through modules
 * that import that file first. Values that change per deployment (URLs, tokens, flags) are not here: the core reads
 * them from the environment at call time (see config.ts), under the env names this config gives.
 */

/** One upstream service the site calls. */
export type UpstreamSpec = Readonly<{
  /** Env var holding the base URL. */
  env: string;
  /** Base URL when the env var is unset or empty (local runs). */
  fallback: string;
  /** The service name in logs (the `upstream` field). */
  name: string;
}>;

/** Where a provider login (Google, Facebook) comes back to, and where it lands on failure. */
export type ProviderRoutes = Readonly<{ callbackPath: string; errorPath: string }>;

/** The messages a password form shows (authErrors.ts). Written in the site's voice. */
export type AuthMessages = Readonly<{
  username: string;
  password: string;
  password2: string;
  email: string;
  currentPassword: string;
  wrongLogin: string;
  wrongCode: string;
  taken: string;
  challenge: string;
  unavailable: string;
  /** Too many attempts; `minutes` is undefined when identity gave no retry time. */
  throttled: (minutes?: number) => string;
}>;

export type SiteConfig = Readonly<{
  /** The site key: payment-svc `site` of products and orders, and the namespace of problem types. */
  key: string;
  /** The `service` field of every log line. */
  service: string;
  /** Sent as `X-Site` on every upstream call when set; unset = the upstreams' default site (tử vi). */
  siteHeader?: string;
  /** Language of mails identity sends (reset, verification). */
  lang: string;
  /** Upstreams by short name; the core itself calls `identity` and `payment`. */
  upstreams: Readonly<Record<string, UpstreamSpec>>;
  /** Env names and local defaults of the settings that differ per site. */
  env: Readonly<{
    /** Public origin env var (WEB_ORIGIN); `originFallback` when unset. */
    origin: string;
    originFallback: string;
    /** COOKIE_SECURE unset or not 0/1: this value. */
    cookieSecureDefault: boolean;
    /** Env vars that turn the provider logins on ("1"). */
    googleLogin: string;
    facebookLogin: string;
  }>;
  /** Cookie names are `<prefix>_sid`, `<prefix>_next`, `<prefix>_oidc`, `<prefix>_login`, `<prefix>_rc`. */
  cookiePrefix: string;
  routes: Readonly<{
    /** A post-login `next` must be a plain lowercase path under this prefix (no open redirect). */
    nextPrefix: string;
    /** Where a login lands when nothing (or nothing safe) was asked for. */
    defaultNext: string;
    loginPath: string;
    accountPath: string;
    /** The page that shows a new recovery code once; its cookie is scoped to it. */
    recoveryCodePath: string;
    /** A provider link from the account page ends here: done (+ provider) or failed. */
    linkDonePath: string;
    linkErrorPath: string;
    google: ProviderRoutes;
    facebook: ProviderRoutes;
  }>;
  /** After a login, the guest's history at this upstream path is moved to the account (idempotent). */
  guestMerge?: Readonly<{ upstream: string; path: string }>;
  authMessages: AuthMessages;
}>;

// One registry per process, on globalThis: Next bundles pages, route handlers and server actions in separate webpack
// layers, each with its own module instances, so a module-level variable set in one layer would be unset in another.
const KEY = Symbol.for("platform.web-core.site");
const g = globalThis as typeof globalThis & { [KEY]?: SiteConfig };

/** Registers the app's site. Idempotent for the same config; a second, different site is a bug. */
export function configureSite(site: SiteConfig): SiteConfig {
  const current = g[KEY];
  if (current && current !== site && current.key !== site.key) {
    throw new Error(`web-core: site already configured as "${current.key}", not "${site.key}"`);
  }
  g[KEY] = Object.freeze(site);
  return site;
}

/** The configured site; throws when the app has not called configureSite() (a wiring bug, never a runtime state). */
export function site(): SiteConfig {
  const s = g[KEY];
  if (!s) throw new Error("web-core: configureSite() was not called (import the app's src/lib/site.ts first)");
  return s;
}

/** For tests: forget the configured site. */
export function resetSiteForTests(): void {
  delete g[KEY];
}
