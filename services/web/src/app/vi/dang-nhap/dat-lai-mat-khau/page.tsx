import type { Metadata } from "next";
import Link from "next/link";
import { ResetPasswordForm } from "@/components/RecoveryForms";
import "@/styles/auth.css";

export const dynamic = "force-dynamic";
export const metadata: Metadata = { title: "Đặt lại mật khẩu", robots: { index: false, follow: false } };

type Search = Promise<{ token?: string | string[] }>;
const TOKEN = /^[A-Za-z0-9_-]{43}$/;

/** The mailed reset link lands here; the token is redeemed only by the form's POST. */
export default async function ResetPasswordPage({ searchParams }: { searchParams: Search }) {
  const raw = (await searchParams).token;
  const token = typeof raw === "string" && TOKEN.test(raw) ? raw : null;
  return (
    <main className="login">
      <h1 className="h-display">Đặt lại mật khẩu</h1>
      {token ? (
        <ResetPasswordForm token={token} />
      ) : (
        <p className="lead">
          Link không đúng hoặc đã hết hạn. <Link href="/vi/dang-nhap/khoi-phuc">Xin link mới</Link>.
        </p>
      )}
    </main>
  );
}
