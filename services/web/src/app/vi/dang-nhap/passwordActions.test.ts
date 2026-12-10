import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const m = vi.hoisted(() => ({
  loginGuest: vi.fn(),
  setSessionCookie: vi.fn(),
  passwordLogin: vi.fn(),
  passwordSignup: vi.fn(),
  passwordRecover: vi.fn(),
  requestPasswordReset: vi.fn(),
  resetPassword: vi.fn(),
  mergeGuest: vi.fn(),
  clientIp: vi.fn(),
  rememberNext: vi.fn(),
  takeNext: vi.fn(),
  setShownRecoveryCode: vi.fn(),
  clearShownRecoveryCode: vi.fn(),
  redirect: vi.fn((url: string) => {
    throw new Error(`REDIRECT:${url}`);
  }),
}));

vi.mock("next/navigation", () => ({ redirect: (u: string) => m.redirect(u) }));
vi.mock("@platform/web-core/session", () => ({
  loginGuest: (o: unknown) => m.loginGuest(o),
  setSessionCookie: (t: string, e: string) => m.setSessionCookie(t, e),
}));
vi.mock("@platform/web-core/loginCookies", () => ({
  RECOVERY_CODE_PATH: "/vi/dang-nhap/ma-khoi-phuc",
  rememberNext: (n: unknown) => m.rememberNext(n),
  takeNext: () => m.takeNext(),
  setShownRecoveryCode: (c: string) => m.setShownRecoveryCode(c),
  clearShownRecoveryCode: () => m.clearShownRecoveryCode(),
}));
vi.mock("@/lib/identity", () => ({
  passwordLogin: (...a: unknown[]) => m.passwordLogin(...a),
  passwordSignup: (...a: unknown[]) => m.passwordSignup(...a),
  passwordRecover: (...a: unknown[]) => m.passwordRecover(...a),
  requestPasswordReset: (...a: unknown[]) => m.requestPasswordReset(...a),
  resetPassword: (...a: unknown[]) => m.resetPassword(...a),
}));
vi.mock("@platform/web-core/qaMerge", () => ({ mergeGuest: (g: string, a: string) => m.mergeGuest(g, a) }));
vi.mock("@platform/web-core/clientIp", () => ({ clientIp: () => m.clientIp() }));

import {
  ackRecoveryCode,
  passwordLoginAction,
  recoverAction,
  resetPasswordAction,
  resetRequestAction,
  signupAction,
} from "@/app/vi/dang-nhap/passwordActions";
import { UpstreamError, UpstreamProblem, UpstreamThrottled, UpstreamValidation } from "@/lib/http";

const LOGIN = { session_token: "acc-session", account_id: "acc-1", expires_at: "2099-01-01T00:00:00Z", created: false };
const PW = "ngựa-ô-chạy-xa";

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
  m.loginGuest.mockResolvedValue({ guestId: "guest-1", token: "guest-token" });
  m.clientIp.mockResolvedValue("203.0.113.7");
  m.passwordLogin.mockResolvedValue(LOGIN);
  m.mergeGuest.mockResolvedValue({ moved: 0 });
  m.takeNext.mockResolvedValue("/vi/mua");
  out = vi.spyOn(process.stdout, "write").mockReturnValue(true);
});
afterEach(() => out.mockRestore());

describe("passwordLoginAction", () => {
  it("logs in with the guest bearer, the Turnstile token and the client IP, then goes to next", async () => {
    const f = fd({ username: " tuan ", password: PW, next: "/vi/mua", "cf-turnstile-response": "tt" });
    await expect(passwordLoginAction(null, f)).rejects.toThrow("REDIRECT:/vi/mua");
    expect(m.passwordLogin).toHaveBeenCalledWith(
      { username: "tuan", password: PW, turnstile_token: "tt" },
      "guest-token",
      "203.0.113.7",
    );
    expect(m.setSessionCookie).toHaveBeenCalledWith("acc-session", "2099-01-01T00:00:00Z");
    expect(m.mergeGuest).toHaveBeenCalledWith("guest-1", "acc-1");
  });

  it("an unsafe next lands on the default page", async () => {
    await expect(passwordLoginAction(null, fd({ username: "tuan", password: PW, next: "//evil" }))).rejects.toThrow(
      "REDIRECT:/vi/la-so",
    );
  });

  it("asks for missing fields without calling identity", async () => {
    const s = await passwordLoginAction(null, fd({ username: "", password: "" }));
    expect(s?.errors?.username).toBeTruthy();
    expect(s?.errors?.password).toBeTruthy();
    expect(m.passwordLogin).not.toHaveBeenCalled();
  });

  it("shows one generic message for a wrong password, keeps the username, never the password", async () => {
    m.passwordLogin.mockRejectedValue(new UpstreamProblem(401, undefined, "identity-svc"));
    const s = await passwordLoginAction(null, fd({ username: "tuan", password: PW }));
    expect(s).toEqual({ username: "tuan", alert: "Tên đăng nhập hoặc mật khẩu chưa đúng." });
    expect(JSON.stringify(s)).not.toContain(PW);
    const garbage = await passwordLoginAction(null, fd({ username: "tên có dấu", password: PW }));
    expect(garbage?.alert).toBe("Tên đăng nhập hoặc mật khẩu chưa đúng.");
  });

  it("maps a throttle, a failed bot check and an outage", async () => {
    m.passwordLogin.mockRejectedValue(new UpstreamThrottled("login_throttled", 90));
    expect((await passwordLoginAction(null, fd({ username: "tuan", password: PW })))?.alert).toContain("2 phút");
    m.passwordLogin.mockRejectedValue(new UpstreamValidation({}, "identity-svc", "challenge_failed"));
    expect((await passwordLoginAction(null, fd({ username: "tuan", password: PW })))?.alert).toContain("xác minh");
    m.passwordLogin.mockRejectedValue(new UpstreamError());
    expect((await passwordLoginAction(null, fd({ username: "tuan", password: PW })))?.alert).toContain("thử lại");
  });

  it("logs an unexpected refusal without the username or password, and rethrows a bug", async () => {
    m.passwordLogin.mockRejectedValue(new UpstreamProblem(403, undefined, "identity-svc"));
    await passwordLoginAction(null, fd({ username: "tuan", password: PW }));
    const logged = out.mock.calls.map((c: unknown[]) => String(c[0])).join("");
    expect(logged).toContain("password-login");
    expect(logged).not.toContain("tuan");
    expect(logged).not.toContain(PW);
    m.passwordLogin.mockRejectedValue(new TypeError("bug"));
    await expect(passwordLoginAction(null, fd({ username: "tuan", password: PW }))).rejects.toThrow("bug");
  });
});

describe("signupAction", () => {
  const SIGNUP = { ...LOGIN, created: true, recovery_code: "ABCDE-FGHJK-MNPQR-STVWX", email_verification: "none" };

  it("creates the account, stores the code to show once and goes to the code page", async () => {
    m.passwordSignup.mockResolvedValue(SIGNUP);
    const f = fd({ username: "tuan", password: PW, password2: PW, email: "", next: "/vi/mua" });
    await expect(signupAction(null, f)).rejects.toThrow("REDIRECT:/vi/dang-nhap/ma-khoi-phuc");
    expect(m.passwordSignup).toHaveBeenCalledWith(
      { username: "tuan", password: PW, email: undefined, turnstile_token: undefined },
      "guest-token",
      "203.0.113.7",
    );
    expect(m.setShownRecoveryCode).toHaveBeenCalledWith("ABCDE-FGHJK-MNPQR-STVWX");
    expect(m.rememberNext).toHaveBeenCalledWith("/vi/mua");
    expect(m.mergeGuest).toHaveBeenCalledWith("guest-1", "acc-1");
  });

  it("checks the form before calling identity", async () => {
    expect((await signupAction(null, fd({ username: "tuan", password: PW, password2: "x" })))?.errors?.password2).toBeTruthy();
    expect((await signupAction(null, fd({ username: "a", password: PW, password2: PW })))?.errors?.username).toBeTruthy();
    expect((await signupAction(null, fd({ username: "tuan", password: "short", password2: "short" })))?.errors?.password).toBeTruthy();
    expect(
      (await signupAction(null, fd({ username: "tuan", password: PW, password2: PW, email: "nope" })))?.errors?.email,
    ).toBeTruthy();
    expect(m.passwordSignup).not.toHaveBeenCalled();
  });

  it("maps a taken username and identity's field errors to the fields", async () => {
    m.passwordSignup.mockRejectedValue(new UpstreamProblem(409, "username_taken", "identity-svc"));
    const taken = await signupAction(null, fd({ username: "tuan", password: PW, password2: PW }));
    expect(taken?.errors?.username).toContain("đã có người dùng");
    m.passwordSignup.mockRejectedValue(new UpstreamValidation({ password: "password is too common" }, "identity-svc"));
    const weak = await signupAction(null, fd({ username: "tuan", password: PW, password2: PW }));
    expect(weak?.errors?.password).toContain("ít nhất 10 ký tự");
    expect(m.setShownRecoveryCode).not.toHaveBeenCalled();
  });
});

describe("recovery", () => {
  it("sets a new password with the code and shows the new code", async () => {
    m.passwordRecover.mockResolvedValue({ ...LOGIN, recovery_code: "BBBBB-CCCCC-DDDDD-EEEEE" });
    const f = fd({ username: "tuan", recovery_code: "abcde-fghjk", new_password: PW, new_password2: PW });
    await expect(recoverAction(null, f)).rejects.toThrow("REDIRECT:/vi/dang-nhap/ma-khoi-phuc");
    expect(m.setShownRecoveryCode).toHaveBeenCalledWith("BBBBB-CCCCC-DDDDD-EEEEE");
    expect(m.rememberNext).toHaveBeenCalledWith("/vi/tai-khoan");
  });

  it("answers the same for an unknown user and a wrong code", async () => {
    m.passwordRecover.mockRejectedValue(new UpstreamProblem(401, undefined, "identity-svc"));
    const s = await recoverAction(null, fd({ username: "tuan", recovery_code: "x", new_password: PW, new_password2: PW }));
    expect(s?.alert).toBe("Tên đăng nhập hoặc mã khôi phục chưa đúng.");
    const mismatch = await recoverAction(null, fd({ username: "tuan", recovery_code: "x", new_password: PW, new_password2: "y" }));
    expect(mismatch?.errors?.new_password2).toBeTruthy();
  });

  it("the reset-mail form always says the same", async () => {
    m.requestPasswordReset.mockResolvedValue({ status: "sent_if_allowed" });
    expect(await resetRequestAction(null, fd({ login: "tuan" }))).toEqual({ sent: true });
    expect(m.requestPasswordReset).toHaveBeenCalledWith("tuan", undefined, "203.0.113.7");
    expect((await resetRequestAction(null, fd({ login: "" })))?.errors?.login).toBeTruthy();
  });

  it("a reset link sets the password and logs in; a dead link says so", async () => {
    m.resetPassword.mockResolvedValue(LOGIN);
    const token = "t".repeat(43);
    await expect(resetPasswordAction(null, fd({ token, new_password: PW, new_password2: PW }))).rejects.toThrow(
      "REDIRECT:/vi/tai-khoan?mat-khau=moi",
    );
    expect(m.resetPassword).toHaveBeenCalledWith(token, PW, "guest-token");
    m.resetPassword.mockRejectedValue(new UpstreamProblem(401, undefined, "identity-svc"));
    const dead = await resetPasswordAction(null, fd({ token, new_password: PW, new_password2: PW }));
    expect(dead?.alert).toContain("hết hạn");
  });

  it("acknowledging the code forgets it and goes on", async () => {
    await expect(ackRecoveryCode()).rejects.toThrow("REDIRECT:/vi/mua");
    expect(m.clearShownRecoveryCode).toHaveBeenCalled();
  });
});
