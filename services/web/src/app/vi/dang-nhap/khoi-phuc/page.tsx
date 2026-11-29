import type { Metadata } from "next";
import Link from "next/link";
import { RecoverForm, ResetMailForm } from "@/components/RecoveryForms";
import { cfg } from "@/lib/config";
import "@/styles/auth.css";

export const dynamic = "force-dynamic";
export const metadata: Metadata = { title: "Quên mật khẩu", robots: { index: false, follow: false } };

export default function ForgotPasswordPage() {
  const c = cfg();
  return (
    <main className="login">
      <h1 className="h-display">Quên mật khẩu</h1>
      <p className="lead">Dùng mã khôi phục con nhận lúc đăng ký để đặt mật khẩu mới.</p>
      <RecoverForm siteKey={c.turnstileSiteKey} />
      {c.emailLogin && (
        <section aria-label="Đặt lại bằng email">
          <p className="auth-or">hoặc, nếu tài khoản có email đã xác minh</p>
          <ResetMailForm siteKey={c.turnstileSiteKey} />
        </section>
      )}
      <p className="fine">
        Mất cả mã khôi phục? Nếu con đã liên kết Google hoặc Facebook, hãy{" "}
        <Link href="/vi/dang-nhap">đăng nhập bằng cách đó</Link> rồi đổi mật khẩu trong Tài khoản.
      </p>
    </main>
  );
}
