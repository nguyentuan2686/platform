import "server-only";
import { site } from "./site";

/** Server configuration the core needs, read from the environment at call time (12-factor). Never sent to the browser. */
export type CoreConfig = Readonly<{
  /** Empty: the X-Internal-Token header is omitted. */
  internalToken: string;
  /** Empty: the admin pages answer 404. */
  adminToken: string;
  adminIds: ReadonlySet<string>;
  /** Scheme + host (+ port) of the site, without a trailing slash. */
  webOrigin: string;
  cookieSecure: boolean;
  googleLogin: boolean;
  facebookLogin: boolean;
  /** EMAIL_RESET=1: an SMTP relay works, so the optional email fields and the reset mail are offered. Email is never a way to log in. */
  emailReset: boolean;
  /** Cloudflare Turnstile site key (public); empty = no widget (identity-svc then skips the check). */
  turnstileSiteKey: string;
  deployEnv: string;
  /** DEV_PAYMENT_SIMULATOR=1, never in prod. */
  simulatorEnabled: boolean;
  sepayWebhookAuth: "apikey" | "hmac-sha256";
  sepayWebhookSecret: string;
}>;

/** The env var, or `dflt` when it is unset or empty. */
export const env = (k: string, dflt = ""): string => {
  const v = process.env[k];
  return v === undefined || v === "" ? dflt : v;
};

/** A positive integer env value, else `dflt`. */
export function positiveInt(raw: string, dflt: number): number {
  const n = Number(raw);
  return Number.isInteger(n) && n > 0 ? n : dflt;
}

/** COOKIE_SECURE: "1" on, "0" off, anything else the site's default. */
function cookieSecure(dflt: boolean): boolean {
  const v = env("COOKIE_SECURE");
  return v === "1" ? true : v === "0" ? false : dflt;
}

export function coreConfig(): CoreConfig {
  const s = site();
  const deployEnv = env("DEPLOY_ENV", "local");
  return Object.freeze({
    internalToken: env("INTERNAL_API_TOKEN"),
    adminToken: env("ADMIN_API_TOKEN"),
    adminIds: new Set(
      env("ADMIN_ACCOUNT_IDS")
        .split(",")
        .map((x) => x.trim())
        .filter(Boolean),
    ),
    webOrigin: env(s.env.origin, s.env.originFallback).replace(/\/+$/, ""),
    cookieSecure: cookieSecure(s.env.cookieSecureDefault),
    googleLogin: env(s.env.googleLogin, "0") === "1",
    facebookLogin: env(s.env.facebookLogin, "0") === "1",
    emailReset: env("EMAIL_RESET", "0") === "1",
    turnstileSiteKey: env("TURNSTILE_SITE_KEY"),
    deployEnv,
    simulatorEnabled: env("DEV_PAYMENT_SIMULATOR", "0") === "1" && deployEnv !== "prod",
    sepayWebhookAuth: env("SEPAY_WEBHOOK_AUTH", "apikey") === "hmac-sha256" ? "hmac-sha256" : "apikey",
    sepayWebhookSecret: env("SEPAY_WEBHOOK_SECRET"),
  });
}

/** Base URL of an upstream the site declared (its env var, else the local default). */
export function upstreamUrl(name: string): string {
  const spec = site().upstreams[name];
  if (!spec) throw new Error(`web-core: unknown upstream "${name}"`);
  return env(spec.env, spec.fallback);
}
