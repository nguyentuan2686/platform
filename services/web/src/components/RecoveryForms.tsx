"use client";

import { useActionState } from "react";
import {
  recoverAction,
  resetPasswordAction,
  resetRequestAction,
  type PasswordFormState,
} from "@/app/vi/dang-nhap/passwordActions";
import { Turnstile } from "@platform/web-core/ui/Turnstile";

type Errors = NonNullable<NonNullable<PasswordFormState>["errors"]>;

function Field(props: {
  id: string;
  name: keyof Errors;
  label: string;
  type?: string;
  autoComplete: string;
  errors: Errors;
  defaultValue?: string;
  hint?: string;
}) {
  const msg = props.errors[props.name];
  return (
    <div className="field">
      <label htmlFor={props.id}>{props.label}</label>
      <input
        id={props.id}
        name={props.name}
        type={props.type ?? "text"}
        autoComplete={props.autoComplete}
        autoCapitalize="none"
        spellCheck={false}
        maxLength={props.type === "password" ? 128 : 254}
        className="in"
        defaultValue={props.defaultValue}
        aria-invalid={msg ? true : undefined}
        aria-describedby={msg ? `err-${props.id}` : undefined}
      />
      {msg && (
        <p id={`err-${props.id}`} className="field-error" role="alert">
          {msg}
        </p>
      )}
      {props.hint && <p className="fine">{props.hint}</p>}
    </div>
  );
}

function Alert({ state }: { state: PasswordFormState }) {
  return state?.alert ? (
    <p role="alert" className="form-alert">
      {state.alert}
    </p>
  ) : null;
}

/** "Quên mật khẩu" with the recovery code shown at sign-up. */
export function RecoverForm({ siteKey }: { siteKey: string }) {
  const [state, action, pending] = useActionState<PasswordFormState, FormData>(recoverAction, null);
  const e = state?.errors ?? {};
  return (
    <form action={action} className="slip" noValidate>
      <Alert state={state} />
      <Field id="rc-username" name="username" label="Tên đăng nhập" autoComplete="username" errors={e} defaultValue={state?.username} />
      <Field id="rc-code" name="recovery_code" label="Mã khôi phục" autoComplete="one-time-code" errors={e} hint="Dạng XXXXX-XXXXX-XXXXX-XXXXX, không phân biệt hoa thường." />
      <Field id="rc-new" name="new_password" label="Mật khẩu mới" type="password" autoComplete="new-password" errors={e} hint="Ít nhất 10 ký tự." />
      <Field id="rc-new2" name="new_password2" label="Nhập lại mật khẩu mới" type="password" autoComplete="new-password" errors={e} />
      <Turnstile siteKey={siteKey} resetKey={state} />
      <button type="submit" className="btn" disabled={pending}>
        Đặt mật khẩu mới
      </button>
    </form>
  );
}

/** "Gửi link đặt lại mật khẩu" to the verified email (only while mail works). */
export function ResetMailForm({ siteKey }: { siteKey: string }) {
  const [state, action, pending] = useActionState<PasswordFormState, FormData>(resetRequestAction, null);
  const e = state?.errors ?? {};
  return (
    <form action={action} className="slip" noValidate>
      <Alert state={state} />
      <p aria-live="polite" className="login-sent">
        {state?.sent && "Nếu tài khoản có email đã xác minh, ta đã gửi link đặt lại mật khẩu (hiệu lực 30 phút)."}
      </p>
      <Field id="rs-login" name="login" label="Tên đăng nhập hoặc email" autoComplete="username" errors={e} />
      <Turnstile siteKey={siteKey} resetKey={state} />
      <button type="submit" className="btn btn-ghost" disabled={pending}>
        Gửi link đặt lại mật khẩu
      </button>
    </form>
  );
}

/** The page of the mailed reset link: the token rides in a hidden field, sent by POST only. */
export function ResetPasswordForm({ token }: { token: string }) {
  const [state, action, pending] = useActionState<PasswordFormState, FormData>(resetPasswordAction, null);
  const e = state?.errors ?? {};
  return (
    <form action={action} className="slip" noValidate>
      <Alert state={state} />
      <input type="hidden" name="token" value={token} />
      <Field id="rp-new" name="new_password" label="Mật khẩu mới" type="password" autoComplete="new-password" errors={e} hint="Ít nhất 10 ký tự." />
      <Field id="rp-new2" name="new_password2" label="Nhập lại mật khẩu mới" type="password" autoComplete="new-password" errors={e} />
      <button type="submit" className="btn" disabled={pending}>
        Đặt mật khẩu mới
      </button>
    </form>
  );
}
