"use server";

import { redirect } from "next/navigation";
import { authFormError, MSG, str, turnstileToken, type AuthFormResult } from "@/lib/authErrors";
import { clientIp } from "@/lib/clientIp";
import {
  passwordLogin,
  passwordRecover,
  passwordSignup,
  requestPasswordReset,
  resetPassword,
} from "@/lib/identity";
import { completeLogin } from "@/lib/login";
import {
  clearShownRecoveryCode,
  RECOVERY_CODE_PATH,
  rememberNext,
  setShownRecoveryCode,
  takeNext,
} from "@/lib/loginCookies";
import { safeNext } from "@/lib/safeNext";
import { loginGuest } from "@/lib/session";

/** `username` is echoed back so a failed form keeps it; passwords never are. */
export type PasswordFormState = (AuthFormResult & { username?: string; sent?: boolean }) | null;

const MAX_PW = 128;
const NAME = /^[A-Za-z0-9._-]{1,64}$/;
/** A name that can be created (identity-svc has the full rule: 3-30, letter or digit at both ends). */
const NEW_NAME = /^[A-Za-z0-9._-]{3,30}$/;

const cleanName = (raw: string) => raw.trim();

/**
 * Login with username and password, in one request of this browser: the guest of this session is
 * merged (no binding cookie needed, unlike a mailed link or a provider redirect).
 */
export async function passwordLoginAction(_prev: PasswordFormState, fd: FormData): Promise<PasswordFormState> {
  const username = cleanName(str(fd, "username"));
  const password = str(fd, "password");
  if (!username || !password) {
    return {
      username,
      errors: {
        ...(username ? {} : { username: "Con nhập tên đăng nhập." }),
        ...(password ? {} : { password: "Con nhập mật khẩu." }),
      },
    };
  }
  if (!NAME.test(username) || password.length > MAX_PW) return { username, alert: MSG.wrongLogin };
  try {
    const guest = await loginGuest({ create: false });
    const login = await passwordLogin(
      { username, password, turnstile_token: turnstileToken(fd) },
      guest?.token,
      await clientIp(),
    );
    await completeLogin(login, guest);
  } catch (e) {
    return { username, ...authFormError(e, "password-login") };
  }
  redirect(safeNext(str(fd, "next")));
}

/** Sign-up: the account is created and logged in, then the one-time recovery code is shown. */
export async function signupAction(_prev: PasswordFormState, fd: FormData): Promise<PasswordFormState> {
  const username = cleanName(str(fd, "username"));
  const password = str(fd, "password");
  const email = str(fd, "email").trim();
  if (password !== str(fd, "password2")) return { username, errors: { password2: MSG.password2 } };
  if (!NEW_NAME.test(username)) return { username, errors: { username: MSG.username } };
  if (password.length < 10 || password.length > MAX_PW) return { username, errors: { password: MSG.password } };
  if (email && (email.length > 254 || !email.includes("@"))) return { username, errors: { email: MSG.email } };
  try {
    const guest = await loginGuest({ create: false });
    const signup = await passwordSignup(
      { username, password, email: email || undefined, turnstile_token: turnstileToken(fd) },
      guest?.token,
      await clientIp(),
    );
    await completeLogin(signup, guest);
    await setShownRecoveryCode(signup.recovery_code);
  } catch (e) {
    return { username, ...authFormError(e, "password-signup") };
  }
  await rememberNext(str(fd, "next"));
  redirect(RECOVERY_CODE_PATH);
}

/** "Quên mật khẩu" with the recovery code: a new password, then the new code is shown. */
export async function recoverAction(_prev: PasswordFormState, fd: FormData): Promise<PasswordFormState> {
  const username = cleanName(str(fd, "username"));
  const code = str(fd, "recovery_code").trim();
  const password = str(fd, "new_password");
  if (password !== str(fd, "new_password2")) return { username, errors: { new_password2: MSG.password2 } };
  if (!NAME.test(username) || !code || code.length > 64) return { username, alert: MSG.wrongCode };
  if (password.length < 10 || password.length > MAX_PW) return { username, errors: { new_password: MSG.password } };
  try {
    const guest = await loginGuest({ create: false });
    const recovered = await passwordRecover(
      { username, recovery_code: code, new_password: password, turnstile_token: turnstileToken(fd) },
      guest?.token,
      await clientIp(),
    );
    await completeLogin(recovered, guest);
    await setShownRecoveryCode(recovered.recovery_code);
  } catch (e) {
    return { username, ...authFormError(e, "password-recover", MSG.wrongCode) };
  }
  await rememberNext("/vi/tai-khoan");
  redirect(RECOVERY_CODE_PATH);
}

/** "Gửi link đặt lại mật khẩu": identity answers 202 whatever the login, so does the page. */
export async function resetRequestAction(_prev: PasswordFormState, fd: FormData): Promise<PasswordFormState> {
  const login = str(fd, "login").trim();
  if (!login || login.length > 254) return { errors: { login: "Con nhập tên đăng nhập hoặc email." } };
  try {
    await requestPasswordReset(login, turnstileToken(fd), await clientIp());
  } catch (e) {
    return authFormError(e, "password-reset-request");
  }
  return { sent: true };
}

/** The page of the mailed reset link (POST only: a GET of the page does nothing). */
export async function resetPasswordAction(_prev: PasswordFormState, fd: FormData): Promise<PasswordFormState> {
  const token = str(fd, "token");
  const password = str(fd, "new_password");
  if (password !== str(fd, "new_password2")) return { errors: { new_password2: MSG.password2 } };
  if (password.length < 10 || password.length > MAX_PW) return { errors: { new_password: MSG.password } };
  if (!token || token.length > 128) return { alert: EXPIRED_RESET };
  try {
    const guest = await loginGuest({ create: false });
    const login = await resetPassword(token, password, guest?.token);
    await completeLogin(login, guest);
  } catch (e) {
    return authFormError(e, "password-reset", EXPIRED_RESET);
  }
  redirect("/vi/tai-khoan?mat-khau=moi");
}

const EXPIRED_RESET = "Link đặt lại mật khẩu đã hết hạn hoặc đã dùng. Con xin link mới nhé.";

/** "Tôi đã lưu mã": the shown code is forgotten and the user goes on to where they were going. */
export async function ackRecoveryCode(): Promise<void> {
  await clearShownRecoveryCode();
  redirect(await takeNext());
}
