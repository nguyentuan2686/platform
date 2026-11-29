"use client";

import { useActionState } from "react";
import {
  addCredentialAction,
  changeEmailAction,
  changePasswordAction,
  displayNameAction,
  regenerateCodeAction,
  type SecurityState,
} from "@/app/vi/tai-khoan/actions";

type Errors = NonNullable<NonNullable<SecurityState>["errors"]>;

function Input(props: { id: string; name: keyof Errors; label: string; type?: string; autoComplete: string; e: Errors }) {
  const msg = props.e[props.name];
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
        aria-invalid={msg ? true : undefined}
        aria-describedby={msg ? `err-${props.id}` : undefined}
      />
      {msg && (
        <p id={`err-${props.id}`} className="field-error" role="alert">
          {msg}
        </p>
      )}
    </div>
  );
}

function Outcome({ state }: { state: SecurityState }) {
  if (state?.alert) {
    return (
      <p role="alert" className="form-alert">
        {state.alert}
      </p>
    );
  }
  return state?.done ? (
    <p role="status" className="auth-note">
      {state.done}
    </p>
  ) : null;
}

export function ChangePasswordForm() {
  const [state, action, pending] = useActionState<SecurityState, FormData>(changePasswordAction, null);
  const e = state?.errors ?? {};
  return (
    <details>
      <summary>Đổi mật khẩu</summary>
      <form action={action} className="slip" noValidate>
        <Outcome state={state} />
        <Input id="cp-current" name="current_password" label="Mật khẩu hiện tại" type="password" autoComplete="current-password" e={e} />
        <Input id="cp-new" name="new_password" label="Mật khẩu mới (ít nhất 10 ký tự)" type="password" autoComplete="new-password" e={e} />
        <Input id="cp-new2" name="new_password2" label="Nhập lại mật khẩu mới" type="password" autoComplete="new-password" e={e} />
        <button type="submit" className="btn" disabled={pending}>
          Đổi mật khẩu
        </button>
      </form>
    </details>
  );
}

export function RegenerateCodeForm() {
  const [state, action, pending] = useActionState<SecurityState, FormData>(regenerateCodeAction, null);
  const e = state?.errors ?? {};
  return (
    <details>
      <summary>Tạo mã khôi phục mới</summary>
      <form action={action} className="slip" noValidate>
        <Outcome state={state} />
        <p className="fine">Mã cũ sẽ không dùng được nữa.</p>
        <Input id="rg-current" name="current_password" label="Mật khẩu hiện tại" type="password" autoComplete="current-password" e={e} />
        <button type="submit" className="btn" disabled={pending}>
          Tạo mã mới
        </button>
      </form>
    </details>
  );
}

export function AddCredentialForm() {
  const [state, action, pending] = useActionState<SecurityState, FormData>(addCredentialAction, null);
  const e = state?.errors ?? {};
  return (
    <details>
      <summary>Tạo tên đăng nhập và mật khẩu</summary>
      <form action={action} className="slip" noValidate>
        <Outcome state={state} />
        <Input id="ac-username" name="username" label="Tên đăng nhập" autoComplete="username" e={e} />
        <Input id="ac-password" name="password" label="Mật khẩu (ít nhất 10 ký tự)" type="password" autoComplete="new-password" e={e} />
        <Input id="ac-password2" name="password2" label="Nhập lại mật khẩu" type="password" autoComplete="new-password" e={e} />
        <button type="submit" className="btn" disabled={pending}>
          Tạo
        </button>
      </form>
    </details>
  );
}

export function EmailForm({ label }: { label: string }) {
  const [state, action, pending] = useActionState<SecurityState, FormData>(changeEmailAction, null);
  const e = state?.errors ?? {};
  return (
    <details>
      <summary>{label}</summary>
      <form action={action} className="slip" noValidate>
        <Outcome state={state} />
        <Input id="em-email" name="email" label="Email (để lấy lại mật khẩu)" type="email" autoComplete="email" e={e} />
        <button type="submit" className="btn" disabled={pending}>
          Gửi link xác minh
        </button>
      </form>
    </details>
  );
}

/** "Họ tên" of the account (from Google/Facebook or typed); blank clears it. */
export function DisplayNameForm({ current }: { current: string }) {
  const [state, action, pending] = useActionState<SecurityState, FormData>(displayNameAction, null);
  const msg = state?.errors?.display_name;
  // React resets an action form after it runs, back to defaultValue: show what was just saved (or typed and refused),
  // not the name the page was rendered with. The key remounts the input so the new default applies.
  const shown = state?.value ?? current;
  return (
    <form action={action} className="slip" noValidate>
      <Outcome state={state} />
      <div className="field">
        <label htmlFor="dn-name">Họ tên</label>
        <input
          key={shown}
          id="dn-name"
          name="display_name"
          defaultValue={shown}
          autoComplete="off"
          maxLength={60}
          className="in"
          aria-invalid={msg ? true : undefined}
          aria-describedby={msg ? "err-dn-name" : undefined}
        />
        {msg && (
          <p id="err-dn-name" className="field-error" role="alert">
            {msg}
          </p>
        )}
        <p className="fine">Chỉ dùng để điền sẵn ô Họ tên khi lập lá số. Để trống để xóa.</p>
      </div>
      <button type="submit" className="btn btn-ghost" disabled={pending}>
        Lưu họ tên
      </button>
    </form>
  );
}
