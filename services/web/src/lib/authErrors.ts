import "server-only";
import { logRefusalOrThrow } from "@/lib/degrade";
import { UpstreamProblem, UpstreamThrottled, UpstreamValidation } from "@/lib/http";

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

export const MSG = {
  username: "Tên đăng nhập 3–30 ký tự: chữ thường không dấu, số, dấu chấm, gạch ngang, gạch dưới.",
  password: "Mật khẩu cần ít nhất 10 ký tự, không quá phổ biến và không chứa tên đăng nhập.",
  password2: "Hai lần nhập mật khẩu chưa giống nhau.",
  email: "Email chưa đúng.",
  currentPassword: "Mật khẩu hiện tại chưa đúng.",
  wrongLogin: "Tên đăng nhập hoặc mật khẩu chưa đúng.",
  wrongCode: "Tên đăng nhập hoặc mã khôi phục chưa đúng.",
  taken: "Tên đăng nhập này đã có người dùng, con chọn tên khác nhé.",
  challenge: "Bước xác minh chống máy chưa qua, con thử lại nhé.",
  unavailable: "Lão Thiên Cơ cần một lát. Con thử lại sau ít phút nhé.",
} as const;

const FIELD_MSG: Partial<Record<string, string>> = {
  username: MSG.username,
  password: MSG.password,
  new_password: MSG.password,
  email: MSG.email,
  current_password: MSG.currentPassword,
};

export function throttledMessage(retryAfterS?: number): string {
  const min = retryAfterS && retryAfterS > 0 ? Math.max(1, Math.ceil(retryAfterS / 60)) : undefined;
  return min
    ? `Thử quá nhiều lần. Con đợi khoảng ${min} phút rồi thử lại nhé.`
    : "Thử quá nhiều lần. Con đợi một lát rồi thử lại nhé.";
}

/**
 * Maps an identity-svc refusal of a password form to what the form shows. Field messages come
 * from the field name only (identity's English messages are not shown). `unauthenticated` is the
 * message for a 401 (wrong credentials); a refusal nobody expects is logged, then shown as
 * "thử lại sau"; a bug rethrows.
 */
export function authFormError(e: unknown, part: string, unauthenticated: string = MSG.wrongLogin): AuthFormResult {
  if (e instanceof UpstreamValidation) {
    if (e.reason === "challenge_failed") return { alert: MSG.challenge };
    const errors: AuthFormResult["errors"] = {};
    for (const f of Object.keys(e.fields)) {
      const msg = FIELD_MSG[f];
      if (msg) errors[f as AuthField] = msg;
    }
    if (Object.keys(errors).length > 0) return { errors };
    logRefusalOrThrow(e, part);
    return { alert: MSG.unavailable };
  }
  if (e instanceof UpstreamThrottled) return { alert: throttledMessage(e.retryAfterS) };
  if (e instanceof UpstreamProblem && e.status === 401) return { alert: unauthenticated };
  if (e instanceof UpstreamProblem && e.status === 409 && e.reason === "username_taken") {
    return { errors: { username: MSG.taken } };
  }
  logRefusalOrThrow(e, part);
  return { alert: MSG.unavailable };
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
