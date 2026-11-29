import type { Metadata } from "next";
import Link from "next/link";
import { RecoverForm, ResetMailForm } from "@/components/RecoveryForms";
import { cfg } from "@/lib/config";
import "@/styles/auth.css";

export const dynamic = "force-dynamic";
export const metadata: Metadata = { title: "Quên mật khẩu", robots: { index: false, follow: false } };

/**
 * The only email flow: an account with a verified email gets a reset link (when mail works, EMAIL_RESET=1);
 * without one, the recovery code from sign-up sets the new password.
 */
export default function ForgotPasswordPage() {
  const c = cfg();
  return (
    <main className="login">
      <h1 className="h-display">Quên mật khẩu</h1>
      {c.emailReset ? (
        <>
          <p className="lead">Nếu tài khoản có email đã xác minh, ta gửi link đặt lại mật khẩu vào email đó.</p>
          <section aria-label="Đặt lại qua thư">
            <ResetMailForm siteKey={c.turnstileSiteKey} />
          </section>
          <p className="auth-or">Tài khoản không có email? Dùng mã khôi phục con nhận lúc đăng ký:</p>
        </>
      ) : (
        <p className="lead">Dùng mã khôi phục con nhận lúc đăng ký để đặt mật khẩu mới.</p>
      )}
      <RecoverForm siteKey={c.turnstileSiteKey} />
      <p className="fine">
        Mất cả mã khôi phục? Nếu con đã liên kết Google hoặc Facebook, hãy{" "}
        <Link href="/vi/dang-nhap">đăng nhập bằng cách đó</Link> rồi đổi mật khẩu trong Tài khoản.
      </p>
    </main>
  );
}
