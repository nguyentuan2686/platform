import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const m = vi.hoisted(() => ({
  getViewer: vi.fn(),
  clearSessionCookie: vi.fn(),
  changePassword: vi.fn(),
  regenerateRecoveryCode: vi.fn(),
  addCredential: vi.fn(),
  changeEmail: vi.fn(),
  unlinkIdentity: vi.fn(),
  verifyEmail: vi.fn(),
  setDisplayName: vi.fn(),
  setShownRecoveryCode: vi.fn(),
  rememberNext: vi.fn(),
  clientIp: vi.fn(),
  redirect: vi.fn((url: string) => {
    throw new Error(`REDIRECT:${url}`);
  }),
}));

vi.mock("next/navigation", () => ({ redirect: (u: string) => m.redirect(u) }));
vi.mock("@platform/web-core/session", () => ({
  getViewer: () => m.getViewer(),
  clearSessionCookie: () => m.clearSessionCookie(),
}));
vi.mock("@/lib/identity", () => ({
  changePassword: (...a: unknown[]) => m.changePassword(...a),
  regenerateRecoveryCode: (...a: unknown[]) => m.regenerateRecoveryCode(...a),
  addCredential: (...a: unknown[]) => m.addCredential(...a),
  changeEmail: (...a: unknown[]) => m.changeEmail(...a),
  unlinkIdentity: (...a: unknown[]) => m.unlinkIdentity(...a),
  verifyEmail: (...a: unknown[]) => m.verifyEmail(...a),
  setDisplayName: (...a: unknown[]) => m.setDisplayName(...a),
}));
vi.mock("@platform/web-core/loginCookies", () => ({
  RECOVERY_CODE_PATH: "/vi/dang-nhap/ma-khoi-phuc",
  setShownRecoveryCode: (c: string) => m.setShownRecoveryCode(c),
  rememberNext: (n: string) => m.rememberNext(n),
}));
vi.mock("@platform/web-core/clientIp", () => ({ clientIp: () => m.clientIp() }));
vi.mock("@/lib/qa", () => ({ deleteReadings: vi.fn() }));

import {
  addCredentialAction,
  changeEmailAction,
  changePasswordAction,
  displayNameAction,
  regenerateCodeAction,
  unlinkAction,
  verifyEmailAction,
} from "@/app/vi/tai-khoan/actions";
import { UpstreamProblem, UpstreamValidation } from "@/lib/http";

const ACCOUNT = { kind: "account", accountId: "acc-1", token: "acc-token", emailMasked: "", displayName: "", isAdmin: false };
const PW = "ngựa-ô-chạy-xa";
const CODE = "ABCDE-FGHJK-MNPQR-STVWX";

function fd(v: Record<string, string>): FormData {
  const f = new FormData();
  for (const [k, val] of Object.entries(v)) f.set(k, val);
  return f;
}

let out: ReturnType<typeof vi.spyOn>;
beforeEach(() => {
  for (const f of Object.values(m)) f.mockReset();
  m.redirect.mockImplementation((url: string) => {
    throw new Error(`REDIRECT:${url}`);
  });
  m.getViewer.mockResolvedValue(ACCOUNT);
  out = vi.spyOn(process.stdout, "write").mockReturnValue(true);
});
afterEach(() => out.mockRestore());

describe("account login-method actions", () => {
  it("a guest is sent to login", async () => {
    m.getViewer.mockResolvedValue({ kind: "guest", guestId: "g", token: "t" });
    await expect(changePasswordAction(null, fd({}))).rejects.toThrow("REDIRECT:/vi/dang-nhap?next=/vi/tai-khoan");
  });

  it("changes the password and maps a wrong current password to its field", async () => {
    const f = fd({ current_password: "old-one", new_password: PW, new_password2: PW });
    expect((await changePasswordAction(null, f))?.done).toContain("Đã đổi mật khẩu");
    expect(m.changePassword).toHaveBeenCalledWith("acc-token", "old-one", PW);
    m.changePassword.mockRejectedValue(new UpstreamValidation({ current_password: "incorrect" }, "identity-svc"));
    expect((await changePasswordAction(null, f))?.errors?.current_password).toBe("Mật khẩu hiện tại chưa đúng.");
    expect((await changePasswordAction(null, fd({ current_password: "x", new_password: PW, new_password2: "y" })))?.errors?.new_password2).toBeTruthy();
  });

  it("a new recovery code or a new credential is shown once on the code page", async () => {
    m.regenerateRecoveryCode.mockResolvedValue({ recovery_code: CODE });
    await expect(regenerateCodeAction(null, fd({ current_password: "pw" }))).rejects.toThrow(
      "REDIRECT:/vi/dang-nhap/ma-khoi-phuc",
    );
    expect(m.setShownRecoveryCode).toHaveBeenCalledWith(CODE);
    expect(m.rememberNext).toHaveBeenCalledWith("/vi/tai-khoan");

    m.addCredential.mockResolvedValue({ recovery_code: CODE });
    await expect(addCredentialAction(null, fd({ username: "tuan", password: PW, password2: PW }))).rejects.toThrow(
      "REDIRECT:/vi/dang-nhap/ma-khoi-phuc",
    );
    m.addCredential.mockRejectedValue(new UpstreamProblem(409, "username_taken", "identity-svc"));
    expect((await addCredentialAction(null, fd({ username: "tuan", password: PW, password2: PW })))?.errors?.username).toBeTruthy();
  });

  it("an email change says whether the verification mail went out", async () => {
    m.changeEmail.mockResolvedValue({ email_verification: "not_sent" });
    expect((await changeEmailAction(null, fd({ email: "a@b.co" })))?.done).toContain("chưa gửi được");
    expect((await changeEmailAction(null, fd({ email: "nope" })))?.errors?.email).toBeTruthy();
  });

  it("unlink refuses the last way in with a notice", async () => {
    await expect(unlinkAction(fd({ provider: "google" }))).rejects.toThrow("REDIRECT:/vi/tai-khoan");
    expect(m.unlinkIdentity).toHaveBeenCalledWith("google", "acc-token");
    m.unlinkIdentity.mockRejectedValue(new UpstreamProblem(409, "last_login_method", "identity-svc"));
    await expect(unlinkAction(fd({ provider: "facebook" }))).rejects.toThrow("REDIRECT:/vi/tai-khoan?loi=cach-cuoi");
    await expect(unlinkAction(fd({ provider: "github" }))).rejects.toThrow("REDIRECT:/vi/tai-khoan");
  });

  it("verifies an email link by POST and explains each outcome", async () => {
    const token = "t".repeat(43);
    await expect(verifyEmailAction(fd({ token }))).rejects.toThrow("ket-qua=ok");
    m.verifyEmail.mockRejectedValue(new UpstreamProblem(409, "email_in_use", "identity-svc"));
    await expect(verifyEmailAction(fd({ token }))).rejects.toThrow("ket-qua=da-dung");
    m.verifyEmail.mockRejectedValue(new UpstreamProblem(401, undefined, "identity-svc"));
    await expect(verifyEmailAction(fd({ token }))).rejects.toThrow("ket-qua=het-han");
    await expect(verifyEmailAction(fd({ token: "short" }))).rejects.toThrow("ket-qua=het-han");
  });

  it("saves, trims or clears the display name (Họ tên)", async () => {
    expect(await displayNameAction(null, fd({ display_name: "  Nguyễn   An " }))).toEqual({ done: "Đã lưu họ tên.", value: "Nguyễn An" });
    expect(m.setDisplayName).toHaveBeenCalledWith("acc-token", "Nguyễn An");
    expect((await displayNameAction(null, fd({ display_name: "" })))?.done).toBe("Đã xóa họ tên.");
    expect((await displayNameAction(null, fd({ display_name: "a".repeat(61) })))?.errors?.display_name).toBeTruthy();
  });
});
