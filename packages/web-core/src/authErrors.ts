import "server-only";
import { logRefusalOrThrow } from "./degrade";
import { UpstreamProblem, UpstreamThrottled, UpstreamValidation } from "./http";
import { site } from "./site";

export type AuthField =
  | "username"
  | "password"
  | "password2"
  | "email"
  | "new_password"
  | "new_password2"
  | "current_password"
  | "recovery_code"
  | "login"
  | "display_name";

/** What a password form shows: field messages and/or one alert. Never the typed secret. */
export type AuthFormResult = { errors?: Partial<Record<AuthField, string>>; alert?: string };

/** The site's form messages (SiteConfig.authMessages). */
const msg = () => site().authMessages;

const fieldMsg = (field: string): string | undefined => {
  const m = msg();
  return (
    { username: m.username, password: m.password, new_password: m.password, email: m.email, current_password: m.currentPassword } as Partial<
      Record<string, string>
    >
  )[field];
};

/** "Too many attempts", with the wait in whole minutes when identity gave one. */
export function throttledMessage(retryAfterS?: number): string {
  const min = retryAfterS && retryAfterS > 0 ? Math.max(1, Math.ceil(retryAfterS / 60)) : undefined;
  return msg().throttled(min);
}

/**
 * Maps an identity-svc refusal of a password form to what the form shows. Field messages come
 * from the field name only (identity's English messages are not shown). `unauthenticated` is the
 * message for a 401 (wrong credentials); a refusal nobody expects is logged, then shown as
 * "thử lại sau"; a bug rethrows.
 */
export function authFormError(e: unknown, part: string, unauthenticated: string = msg().wrongLogin): AuthFormResult {
  if (e instanceof UpstreamValidation) {
    if (e.reason === "challenge_failed") return { alert: msg().challenge };
    const errors: AuthFormResult["errors"] = {};
    for (const f of Object.keys(e.fields)) {
      const m = fieldMsg(f);
      if (m) errors[f as AuthField] = m;
    }
    if (Object.keys(errors).length > 0) return { errors };
    logRefusalOrThrow(e, part);
    return { alert: msg().unavailable };
  }
  if (e instanceof UpstreamThrottled) return { alert: throttledMessage(e.retryAfterS) };
  if (e instanceof UpstreamProblem && e.status === 401) return { alert: unauthenticated };
  if (e instanceof UpstreamProblem && e.status === 409 && e.reason === "username_taken") {
    return { errors: { username: msg().taken } };
  }
  logRefusalOrThrow(e, part);
  return { alert: msg().unavailable };
}

/** The Turnstile token the widget put into the form (absent without a site key). */
export function turnstileToken(fd: FormData): string | undefined {
  const v = fd.get("cf-turnstile-response");
  return typeof v === "string" && v.length > 0 && v.length <= 2048 ? v : undefined;
}

export function str(fd: FormData, k: string): string {
  const v = fd.get(k);
  return typeof v === "string" ? v : "";
}
