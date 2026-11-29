"use server";

import { redirect } from "next/navigation";
import * as identity from "@/lib/identity";
import { deleteReadings } from "@/lib/qa";
import { clearSessionCookie, getViewer } from "@/lib/session";
import { UpstreamError, UpstreamProblem, UpstreamValidation } from "@/lib/upstream";
import { authFormError, MSG, str, type AuthFormResult } from "@/lib/authErrors";
import { clientIp } from "@/lib/clientIp";
import { logRefusalOrThrow } from "@/lib/degrade";
import { RECOVERY_CODE_PATH, rememberNext, setShownRecoveryCode } from "@/lib/loginCookies";

const ACCOUNT_PAGE = "/vi/tai-khoan";
const LOGIN_FOR_ACCOUNT = "/vi/dang-nhap?next=/vi/tai-khoan";

/** The account bearer, or a redirect to login. */
async function accountToken(): Promise<string> {
  const viewer = await getViewer();
  if (viewer.kind !== "account") redirect(LOGIN_FOR_ACCOUNT);
  return viewer.token;
}

/** "Đổi lịch": the same label and birth, the other calendar (allowed even when the birth is locked). */
export async function changeCalendar(): Promise<void> {
  const token = await accountToken();
  const profile = await identity.getProfile(token);
  if (!profile) redirect("/vi");
  await identity.putProfile(token, {
    label: profile.label,
    birth: profile.birth,
    calendar: profile.calendar === "VN" ? "CN" : "VN",
  });
  redirect(ACCOUNT_PAGE);
}

/**
 * "Xóa lá số", from the confirmation dialog only (`confirm=1`): the Q&A history first, then the
 * chart, so a failure never leaves history without its chart.
 */
export async function deleteProfile(fd: FormData): Promise<void> {
  const token = await accountToken();
  if (fd.get("confirm") !== "1") redirect(ACCOUNT_PAGE);
  await deleteReadings(token);
  await identity.deleteProfile(token);
  redirect("/vi");
}

/** Revokes the session at identity (already revoked or identity down: still logged out here). */
export async function logoutAction(): Promise<void> {
  try {
    const viewer = await getViewer();
    if (viewer.kind !== "anon") await identity.logout(viewer.token);
  } catch (e) {
    const ignorable = (e instanceof UpstreamProblem && e.status === 401) || e instanceof UpstreamError;
    if (!ignorable) {
      await clearSessionCookie();
      throw e;
    }
  }
  await clearSessionCookie();
  redirect("/vi");
}

// ---- Login methods (username/password, recovery code, email, linked providers) ----

/** A form state of the account's password settings; never echoes a password. */
/** `value`: the Họ tên to show after the display-name form resets (saved, or typed and refused). */
export type SecurityState = (AuthFormResult & { done?: string; value?: string }) | null;

const MAX_PW = 128;

/** "Đổi mật khẩu": every other session of the account is logged out. */
export async function changePasswordAction(_prev: SecurityState, fd: FormData): Promise<SecurityState> {
  const token = await accountToken();
  const current = str(fd, "current_password");
  const next = str(fd, "new_password");
  if (next !== str(fd, "new_password2")) return { errors: { new_password2: MSG.password2 } };
  if (!current) return { errors: { current_password: MSG.currentPassword } };
  if (next.length < 10 || next.length > MAX_PW) return { errors: { new_password: MSG.password } };
  try {
    await identity.changePassword(token, current, next);
  } catch (e) {
    return authFormError(e, "account-password");
  }
  return { done: "Đã đổi mật khẩu. Các thiết bị khác đã được đăng xuất." };
}

/** "Tạo mã khôi phục mới" (needs the password); the new code is shown once. */
export async function regenerateCodeAction(_prev: SecurityState, fd: FormData): Promise<SecurityState> {
  const token = await accountToken();
  const current = str(fd, "current_password");
  if (!current) return { errors: { current_password: MSG.currentPassword } };
  try {
    const { recovery_code } = await identity.regenerateRecoveryCode(token, current);
    await setShownRecoveryCode(recovery_code);
  } catch (e) {
    return authFormError(e, "account-recovery-code");
  }
  await rememberNext(ACCOUNT_PAGE);
  redirect(RECOVERY_CODE_PATH);
}

/** A Google/Facebook account adds a username and password; its first recovery code is shown. */
export async function addCredentialAction(_prev: SecurityState, fd: FormData): Promise<SecurityState> {
  const token = await accountToken();
  const username = str(fd, "username").trim();
  const password = str(fd, "password");
  if (password !== str(fd, "password2")) return { errors: { password2: MSG.password2 } };
  if (!/^[A-Za-z0-9._-]{3,30}$/.test(username)) return { errors: { username: MSG.username } };
  if (password.length < 10 || password.length > MAX_PW) return { errors: { password: MSG.password } };
  try {
    const { recovery_code } = await identity.addCredential(token, username, password);
    await setShownRecoveryCode(recovery_code);
  } catch (e) {
    return authFormError(e, "account-credential");
  }
  await rememberNext(ACCOUNT_PAGE);
  redirect(RECOVERY_CODE_PATH);
}

/** "Thêm email" of a password account; it counts once its link is opened. */
export async function changeEmailAction(_prev: SecurityState, fd: FormData): Promise<SecurityState> {
  const token = await accountToken();
  const email = str(fd, "email").trim();
  if (!email || email.length > 254 || !email.includes("@")) return { errors: { email: MSG.email } };
  try {
    const r = await identity.changeEmail(token, email, await clientIp());
    return {
      done:
        r.email_verification === "sent"
          ? "Đã gửi link xác minh tới email (hiệu lực 24 giờ)."
          : "Đã lưu email nhưng chưa gửi được thư xác minh. Con thử lại sau nhé.",
    };
  } catch (e) {
    return authFormError(e, "account-email");
  }
}

/** "Gỡ liên kết": refused by identity when it is the last way in. */
export async function unlinkAction(fd: FormData): Promise<void> {
  const token = await accountToken();
  const provider = fd.get("provider");
  if (provider !== "google" && provider !== "facebook") redirect(ACCOUNT_PAGE);
  try {
    await identity.unlinkIdentity(provider, token);
  } catch (e) {
    if (e instanceof UpstreamProblem && e.status === 409) redirect(`${ACCOUNT_PAGE}?loi=cach-cuoi`);
    throw e;
  }
  redirect(ACCOUNT_PAGE);
}

/** The email verification link's button (POST only). */
export async function verifyEmailAction(fd: FormData): Promise<void> {
  const token = fd.get("token");
  let result = "ok";
  if (typeof token !== "string" || !/^[A-Za-z0-9_-]{43}$/.test(token)) {
    result = "het-han";
  } else {
    try {
      await identity.verifyEmail(token);
    } catch (e) {
      if (e instanceof UpstreamProblem && e.status === 409) result = "da-dung";
      else if ((e instanceof UpstreamProblem && e.status === 401) || e instanceof UpstreamValidation) result = "het-han";
      else {
        logRefusalOrThrow(e, "verify-email");
        result = "loi";
      }
    }
  }
  redirect(`/vi/tai-khoan/xac-minh-email?ket-qua=${result}`);
}

/** "Họ tên": the account's own name, the only thing that may prefill the name field of the birth form. */
export async function displayNameAction(_prev: SecurityState, fd: FormData): Promise<SecurityState> {
  const token = await accountToken();
  const name = str(fd, "display_name").trim().replace(/\s+/g, " ");
  if ([...name].length > 60) return { errors: { display_name: "Họ tên tối đa 60 ký tự." }, value: name };
  try {
    await identity.setDisplayName(token, name);
  } catch (e) {
    if (e instanceof UpstreamValidation) return { errors: { display_name: "Họ tên chưa đúng." }, value: name };
    return { ...authFormError(e, "account-display-name"), value: name };
  }
  return { done: name ? "Đã lưu họ tên." : "Đã xóa họ tên.", value: name };
}
