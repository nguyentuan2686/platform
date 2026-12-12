"use client";
import Link from "next/link";
import { useState, type FormEvent } from "react";
import { errorText, sendJson } from "@/lib/api";
import { Turnstile } from "./turnstile";

type SignedIn = { signedIn?: boolean; recoveryCode?: string };

/** Form fields minus empty values, with the Turnstile proof renamed to turnstile_token. */
function fields(form: HTMLFormElement, drop: string[] = []) {
  const data = new FormData(form);
  const proof = data.get("cf-turnstile-response");
  data.delete("cf-turnstile-response");
  for (const name of drop) data.delete(name);
  const body: Record<string, string> = {};
  for (const [name, value] of data.entries()) if (typeof value === "string" && value !== "") body[name] = value;
  if (typeof proof === "string" && proof) body.turnstile_token = proof;
  return { body, proof: typeof proof === "string" ? proof : "" };
}

function useAction() {
  const [busy, setBusy] = useState(false), [error, setError] = useState(""), [notice, setNotice] = useState("");
  async function run(action: () => Promise<void>) {
    setBusy(true); setError(""); setNotice("");
    try { await action(); } catch (failure) {
      /* catch-ok: browser code; the error is shown to the user */
      setError(errorText(failure));
    } finally { setBusy(false); }
  }
  return { busy, error, notice, setError, setNotice, run };
}

function Messages({ error, notice }: { error: string; notice: string }) {
  return <>
    {notice && <p className="notice" role="status">{notice}</p>}
    {error && <p className="form-error" role="alert">{error}</p>}
  </>;
}

type Mode = "password" | "magic-link" | "reset-request";

export function LoginForm({ turnstileSiteKey }: { turnstileSiteKey: string }) {
  const [mode, setMode] = useState<Mode>("password"), [attempt, setAttempt] = useState(0);
  const { busy, error, notice, setError, setNotice, run } = useAction();
  const needsProof = mode !== "magic-link";

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const { body, proof } = fields(event.currentTarget);
    if (needsProof && turnstileSiteKey && !proof) { setError("Hoàn thành bước xác minh trước khi tiếp tục."); return; }
    void run(async () => {
      if (mode === "password") {
        await sendJson<SignedIn>("auth/login", "POST", body).finally(() => setAttempt((n) => n + 1));
        window.location.assign("/");
        return;
      }
      await sendJson(mode === "magic-link" ? "auth/magic-link" : "auth/reset-request", "POST", body)
        .finally(() => setAttempt((n) => n + 1));
      setNotice("Nếu thông tin hợp lệ, chúng tôi đã gửi email. Hãy kiểm tra hộp thư để tiếp tục.");
    });
  }

  return <section className="panel">
    <h1>Đăng nhập</h1>
    <div className="tabs" role="group" aria-label="Cách đăng nhập">
      <button type="button" aria-pressed={mode === "password"} onClick={() => setMode("password")}>Mật khẩu</button>
      <button type="button" aria-pressed={mode === "magic-link"} onClick={() => setMode("magic-link")}>Liên kết qua email</button>
      <button type="button" aria-pressed={mode === "reset-request"} onClick={() => setMode("reset-request")}>Quên mật khẩu</button>
    </div>
    <form className="form-stack" onSubmit={submit} key={mode}>
      {mode === "password" && <>
        <label>Tên đăng nhập<input name="username" required maxLength={64} autoComplete="username" /></label>
        <label>Mật khẩu<input name="password" type="password" required maxLength={256} autoComplete="current-password" /></label>
      </>}
      {mode === "magic-link" && <label>Địa chỉ email<input name="email" type="email" required maxLength={254} autoComplete="email" /></label>}
      {mode === "reset-request" && <label>Email hoặc tên đăng nhập<input name="login" required maxLength={254} autoComplete="username" /></label>}
      {needsProof && <Turnstile siteKey={turnstileSiteKey} resetKey={attempt} />}
      <button className="button" disabled={busy}>
        {busy ? "Đang xử lý…" : mode === "password" ? "Đăng nhập" : "Gửi email"}
      </button>
    </form>
    <Messages error={error} notice={notice} />
    <p>Chưa có tài khoản? <Link href="/dang-ky">Tạo tài khoản</Link></p>
  </section>;
}

export function SignupForm({ turnstileSiteKey }: { turnstileSiteKey: string }) {
  const [attempt, setAttempt] = useState(0), [recovery, setRecovery] = useState<string>();
  const { busy, error, notice, setError, run } = useAction();

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const { body, proof } = fields(event.currentTarget, ["agree"]);
    if (turnstileSiteKey && !proof) { setError("Hoàn thành bước xác minh trước khi tiếp tục."); return; }
    void run(async () => {
      const result = await sendJson<SignedIn>("auth/signup", "POST", body).finally(() => setAttempt((n) => n + 1));
      setRecovery(result?.recoveryCode ?? "");
    });
  }

  if (recovery !== undefined) {
    return <section className="panel">
      <h1>Đã tạo tài khoản</h1>
      {recovery && <p className="notice">Mã khôi phục (chỉ hiện một lần, hãy lưu ở nơi riêng tư): <code>{recovery}</code></p>}
      <p>Bước tiếp theo: hoàn tất hồ sơ để đăng tin.</p>
      {/* eslint-disable-next-line @next/next/no-html-link-for-pages -- a full load so the header shows the new account */}
      <a className="button" href="/ho-so">Hoàn tất hồ sơ</a>
    </section>;
  }

  return <section className="panel">
    <h1>Tạo tài khoản</h1>
    <form className="form-stack" onSubmit={submit}>
      <label>Tên đăng nhập<input name="username" required minLength={3} maxLength={30} pattern="[A-Za-z0-9._\-]+" autoComplete="username" /></label>
      <label>Mật khẩu (ít nhất 10 ký tự)<input name="password" type="password" required minLength={10} maxLength={128} autoComplete="new-password" /></label>
      <label>Email (không bắt buộc)<input name="email" type="email" maxLength={254} autoComplete="email" /></label>
      <label className="checkbox"><input type="checkbox" name="agree" required /> Tôi đồng ý với <Link href="/chinh-sach">chính sách quyền riêng tư</Link> và <Link href="/dieu-khoan">điều khoản sử dụng</Link></label>
      <Turnstile siteKey={turnstileSiteKey} resetKey={attempt} />
      <button className="button" disabled={busy}>{busy ? "Đang xử lý…" : "Tạo tài khoản"}</button>
    </form>
    <Messages error={error} notice={notice} />
    <p>Đã có tài khoản? <Link href="/dang-nhap">Đăng nhập</Link></p>
  </section>;
}

type VerifyMode = "magic-link/verify" | "verify-email" | "reset";
const verifyText: Record<VerifyMode, { title: string; button: string; done: string }> = {
  "magic-link/verify": { title: "Xác nhận đăng nhập", button: "Đăng nhập", done: "Đã đăng nhập." },
  "verify-email": { title: "Xác minh email", button: "Xác minh email", done: "Email đã được xác minh." },
  reset: { title: "Đặt lại mật khẩu", button: "Đặt mật khẩu mới", done: "Đã đặt mật khẩu mới và đăng nhập." },
};

/** Redeems a mailed link: the token is sent only when the user presses the button (mail scanners do not burn it). */
export function VerifyForm({ token, mode }: { token: string; mode: VerifyMode }) {
  const [done, setDone] = useState(false);
  const { busy, error, run } = useAction();
  const text = verifyText[mode];

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const { body } = fields(event.currentTarget);
    void run(async () => {
      await sendJson("auth/" + mode, "POST", { ...body, token });
      setDone(true);
      window.history.replaceState(null, "", window.location.pathname);
    });
  }

  return <section className="panel">
    <h1>{text.title}</h1>
    {!token ? <p>Liên kết thiếu mã xác nhận. Hãy mở lại liên kết trong email.</p>
      : done ? <p className="notice" role="status">{text.done}</p>
      : <form className="form-stack" onSubmit={submit}>
        {mode === "reset" && <label>Mật khẩu mới<input type="password" name="new_password" required minLength={10} maxLength={128} autoComplete="new-password" /></label>}
        <button className="button" disabled={busy}>{busy ? "Đang xác nhận…" : text.button}</button>
      </form>}
    <Messages error={error} notice="" />
    <p><Link href="/">Về trang chủ</Link></p>
  </section>;
}
