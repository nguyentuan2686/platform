"use client";

import Link from "next/link";
import { useActionState, useEffect, useState } from "react";
import {
  passwordLoginAction,
  signupAction,
  type PasswordFormState,
} from "@/app/vi/dang-nhap/passwordActions";
import { Turnstile } from "@platform/web-core/ui/Turnstile";

function FieldError({ id, msg }: { id: string; msg?: string }) {
  if (!msg) return null;
  return (
    <p id={id} className="field-error" role="alert">
      {msg}
    </p>
  );
}

function Alert({ state }: { state: PasswordFormState }) {
  if (!state?.alert) return null;
  return (
    <p role="alert" className="form-alert">
      {state.alert}
    </p>
  );
}

const invalid = (msg?: string, id?: string) =>
  msg ? { "aria-invalid": true as const, "aria-describedby": id } : {};

/**
 * False until React has hydrated the form: a submit before that would post without the client action and come
 * back with the typed fields wiped (FB9), so the button waits for it.
 */
export function useHydrated(): boolean {
  const [ready, setReady] = useState(false);
  useEffect(() => setReady(true), []);
  return ready;
}

/** "Đăng nhập" with a username and password. */
export function PasswordLoginForm({ next, siteKey }: { next: string; siteKey: string }) {
  const [state, action, pending] = useActionState<PasswordFormState, FormData>(passwordLoginAction, null);
  const e = state?.errors ?? {};
  const ready = useHydrated();
  return (
    <form action={action} className="slip" noValidate>
      <Alert state={state} />
      <input type="hidden" name="next" value={next} />
      <div className="field">
        <label htmlFor="login-username">Tên đăng nhập</label>
        <input
          id="login-username"
          name="username"
          autoComplete="username"
          autoCapitalize="none"
          spellCheck={false}
          required
          maxLength={30}
          className="in"
          defaultValue={state?.username ?? ""}
          {...invalid(e.username, "err-login-username")}
        />
        <FieldError id="err-login-username" msg={e.username} />
      </div>
      <div className="field">
        <label htmlFor="login-password">Mật khẩu</label>
        <input
          id="login-password"
          name="password"
          type="password"
          autoComplete="current-password"
          required
          maxLength={128}
          className="in"
          {...invalid(e.password, "err-login-password")}
        />
        <FieldError id="err-login-password" msg={e.password} />
      </div>
      <Turnstile siteKey={siteKey} resetKey={state} />
      <button type="submit" className="btn" disabled={!ready || pending} aria-busy={pending || undefined}>
        {pending ? "Đang đăng nhập…" : "Đăng nhập"}
      </button>
      <p className="fine">
        <Link href="/vi/dang-nhap/khoi-phuc">Quên mật khẩu?</Link>
      </p>
    </form>
  );
}

/** "Đăng ký": username, password (twice) and, when mail works, an optional email. */
export function SignupForm({ next, siteKey, withEmail }: { next: string; siteKey: string; withEmail: boolean }) {
  const [state, action, pending] = useActionState<PasswordFormState, FormData>(signupAction, null);
  const e = state?.errors ?? {};
  const ready = useHydrated();
  return (
    <form action={action} className="slip" noValidate>
      <Alert state={state} />
      <input type="hidden" name="next" value={next} />
      <div className="field">
        <label htmlFor="signup-username">Tên đăng nhập</label>
        <input
          id="signup-username"
          name="username"
          autoComplete="username"
          autoCapitalize="none"
          spellCheck={false}
          required
          minLength={3}
          maxLength={30}
          className="in"
          defaultValue={state?.username ?? ""}
          {...invalid(e.username, "err-signup-username")}
        />
        <FieldError id="err-signup-username" msg={e.username} />
        {/* the hint once: an error under the field replaces it */}
        {!e.username && <p className="fine">3–30 ký tự: chữ thường không dấu, số, dấu chấm, gạch ngang, gạch dưới.</p>}
      </div>
      <div className="field">
        <label htmlFor="signup-password">Mật khẩu</label>
        <input
          id="signup-password"
          name="password"
          type="password"
          autoComplete="new-password"
          required
          minLength={10}
          maxLength={128}
          className="in"
          {...invalid(e.password, "err-signup-password")}
        />
        <FieldError id="err-signup-password" msg={e.password} />
        {!e.password && <p className="fine">Ít nhất 10 ký tự. Một câu ngắn dễ nhớ là mật khẩu tốt.</p>}
      </div>
      <div className="field">
        <label htmlFor="signup-password2">Nhập lại mật khẩu</label>
        <input
          id="signup-password2"
          name="password2"
          type="password"
          autoComplete="new-password"
          required
          maxLength={128}
          className="in"
          {...invalid(e.password2, "err-signup-password2")}
        />
        <FieldError id="err-signup-password2" msg={e.password2} />
      </div>
      {withEmail && (
        <div className="field">
          <label htmlFor="signup-email">Email (không bắt buộc, để lấy lại mật khẩu)</label>
          <input
            id="signup-email"
            name="email"
            type="email"
            autoComplete="email"
            inputMode="email"
            maxLength={254}
            className="in"
            {...invalid(e.email, "err-signup-email")}
          />
          <FieldError id="err-signup-email" msg={e.email} />
        </div>
      )}
      <Turnstile siteKey={siteKey} resetKey={state} />
      <button type="submit" className="btn" disabled={!ready || pending} aria-busy={pending || undefined}>
        {pending ? "Đang tạo tài khoản…" : "Tạo tài khoản"}
      </button>
      <p className="fine">Sau khi tạo, con sẽ nhận một mã khôi phục dùng khi quên mật khẩu. Tặng 1 lượt cho tài khoản mới.</p>
    </form>
  );
}
