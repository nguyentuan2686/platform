"use server";

import { revalidatePath } from "next/cache";
import { redirect } from "next/navigation";
import { parseBirthForm } from "@/lib/birthForm";
import * as identity from "@/lib/identity";
import { deleteReadings } from "@/lib/qa";
import { impliedGender, isRelation, LABEL_MAX, MAX_RELATIVES, RELATION_LABEL } from "@/lib/relatives";
import { clearSessionCookie, getViewer } from "@/lib/session";
import { getChart, UpstreamError, UpstreamProblem, UpstreamValidation } from "@/lib/upstream";
import { authFormError, MSG, str, type AuthFormResult } from "@/lib/authErrors";
import { clientIp } from "@/lib/clientIp";
import { logRefusalOrThrow } from "@/lib/degrade";
import { RECOVERY_CODE_PATH, rememberNext, setShownRecoveryCode } from "@/lib/loginCookies";

const ACCOUNT_PAGE = "/vi/tai-khoan";
/** Where "Thêm thông tin" of a Q&A choice comes from, and goes back to after the relative is added. */
const ASK_PAGE = "/vi/hoi";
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

// ---- Người thân (at most 2 saved relatives; birth and relation fixed after the first question about them) ----

/** What the relative form posted, given back so React's form reset never loses it. Never logged. */
export type RelativeValues = { relation: string; label: string; cal: string; date: string; leap: string; time: string; gender: string };
export type RelativeField = "relation" | "label" | "date" | "time" | "gender" | "consent";
export type RelativeState = {
  errors?: Partial<Record<RelativeField, string>>;
  alert?: string;
  done?: string;
  values?: Partial<RelativeValues>;
} | null;

const REL_MSG = {
  relation: "Con chọn quan hệ với người này nhé.",
  label: `Tên gọi cần từ 1 đến ${LABEL_MAX} ký tự.`,
  date: "Ngày giờ sinh này chưa lập được lá số. Con xem lại nhé.",
  full: `Mỗi tài khoản lưu được tối đa ${MAX_RELATIVES} người thân.`,
  birthLocked: "Ngày giờ sinh của người này đã khóa sau câu hỏi đầu tiên, không đổi được nữa.",
  relationLocked: "Quan hệ của người này đã khóa sau câu hỏi đầu tiên, không đổi được nữa.",
  mismatch: "Quan hệ và giới tính chưa khớp nhau. Con xem lại nhé.",
  gone: "Không tìm thấy người thân này nữa. Con tải lại trang nhé.",
} as const;

function relativeValues(fd: FormData): RelativeValues {
  return {
    relation: str(fd, "relation"),
    label: str(fd, "label"),
    cal: str(fd, "cal"),
    date: str(fd, "date"),
    leap: str(fd, "leap"),
    time: str(fd, "time"),
    gender: str(fd, "gender"),
  };
}

/** A label as identity takes it (trimmed, inner spaces folded), or null when it breaks the 1–40 rule. */
function cleanLabel(raw: string): string | null {
  const label = raw.trim().replace(/\s+/g, " ");
  return label.length >= 1 && label.length <= LABEL_MAX ? label : null;
}

/** identity's (or chart-svc's) expected refusal of a relative, as the form shows it; null for anything else (the caller logs it). */
function relativeRefusal(e: unknown): NonNullable<RelativeState> | null {
  if (e instanceof UpstreamValidation) {
    const fields = Object.keys(e.fields);
    const errors: NonNullable<RelativeState>["errors"] = {};
    if (fields.includes("relation")) errors.relation = REL_MSG.mismatch;
    if (fields.includes("label")) errors.label = REL_MSG.label;
    if (fields.some((f) => f !== "relation" && f !== "label")) errors.date = REL_MSG.date;
    return Object.keys(errors).length > 0 ? { errors } : null;
  }
  if (e instanceof UpstreamProblem && e.status === 401) redirect(LOGIN_FOR_ACCOUNT);
  if (e instanceof UpstreamProblem && e.status === 404) return { alert: REL_MSG.gone };
  if (e instanceof UpstreamProblem && e.status === 409) {
    if (e.reason === "relatives_full") return { alert: REL_MSG.full };
    if (e.reason === "profile_locked") return { errors: { date: REL_MSG.birthLocked } };
    if (e.reason === "relative_locked") return { errors: { relation: REL_MSG.relationLocked } };
  }
  return null;
}

/** "Thêm người thân" (no id) or "Sửa thông tin" of an unlocked relative (id): the whole form. */
export async function saveRelativeAction(_prev: RelativeState, fd: FormData): Promise<RelativeState> {
  const token = await accountToken();
  const values = relativeValues(fd);
  const id = str(fd, "id");
  const errors: NonNullable<RelativeState>["errors"] = {};
  const relation = isRelation(values.relation) ? values.relation : null;
  if (!relation) errors.relation = REL_MSG.relation;
  const label = cleanLabel(values.label);
  if (!label) errors.label = REL_MSG.label;
  const parsed = parseBirthForm(fd);
  if (!parsed.ok) Object.assign(errors, parsed.errors);
  const implied = relation ? impliedGender(relation) : null;
  if (relation && implied && parsed.ok && parsed.birth.gender !== implied) {
    errors.relation = `${RELATION_LABEL[relation]} là ${implied === "male" ? "Nam" : "Nữ"}. Con xem lại giới tính nhé.`;
  }
  if (!relation || !label || !parsed.ok || Object.keys(errors).length > 0) return { errors, values };

  const { birth, zone, gender } = parsed.birth;
  const calendar = str(fd, "calendar") === "CN" ? "CN" : "VN";
  const req: identity.RelativeRequest = { relation, label, birth: { birth, zone, gender }, calendar };
  try {
    // chart-svc first, so a birth it cannot cast (e.g. a daylight-saving gap) shows under the date
    await getChart({ birth, zone, gender, calendar });
    if (id) await identity.updateRelative(token, id, req);
    else await identity.createRelative(token, req);
  } catch (e) {
    const shown = relativeRefusal(e);
    if (shown) return { ...shown, values };
    logRefusalOrThrow(e, "account-relative"); // down: logged by http.ts; an unexpected refusal: logged here
    return { alert: MSG.unavailable, values };
  }
  revalidatePath(ACCOUNT_PAGE);
  // Added from the ask page ("Thêm thông tin"): back to the kept question. Only that one path, never a posted URL.
  if (!id && str(fd, "next") === ASK_PAGE) redirect(ASK_PAGE);
  return { done: `Đã lưu ${label}.`, values: { ...values, label } };
}

/** "Đổi tên gọi": the only change a locked relative allows (birth, relation and calendar resent as saved). */
export async function renameRelativeAction(_prev: RelativeState, fd: FormData): Promise<RelativeState> {
  const token = await accountToken();
  const typed = str(fd, "label");
  const label = cleanLabel(typed);
  if (!label) return { errors: { label: REL_MSG.label }, values: { label: typed } };
  try {
    const r = await identity.getRelative(token, str(fd, "id"));
    if (!r) return { alert: REL_MSG.gone, values: { label: typed } };
    await identity.updateRelative(token, r.id, { relation: r.relation, label, birth: r.birth, calendar: r.calendar });
  } catch (e) {
    const shown = relativeRefusal(e);
    if (shown) return { ...shown, values: { label: typed } };
    logRefusalOrThrow(e, "account-relative");
    return { alert: MSG.unavailable, values: { label: typed } };
  }
  revalidatePath(ACCOUNT_PAGE);
  return { done: "Đã đổi tên gọi.", values: { label } };
}

/** "Xóa" of an unlocked relative, from its confirmation dialog only (`confirm=1`). */
export async function deleteRelativeAction(fd: FormData): Promise<void> {
  const token = await accountToken();
  if (fd.get("confirm") !== "1") redirect(ACCOUNT_PAGE);
  try {
    await identity.deleteRelative(token, str(fd, "id"));
  } catch (e) {
    if (e instanceof UpstreamProblem && e.status === 409 && e.reason === "relative_locked") redirect(`${ACCOUNT_PAGE}?loi=nguoi-than-khoa`);
    // 404: already gone (another tab); the page shows the list as it is
    if (!(e instanceof UpstreamProblem && e.status === 404)) throw e;
  }
  redirect(ACCOUNT_PAGE);
}
