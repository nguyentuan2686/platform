import type { Metadata } from "next";
import { VerifyForm } from "@/components/auth-forms";

export const metadata: Metadata = { title: "Đặt lại mật khẩu" };

/** Mail link target (identity-svc SiteMail path for site find). */
export default async function ResetPasswordPage({ searchParams }: { searchParams: Promise<{ token?: string | string[] }> }) {
  const { token } = await searchParams;
  return <VerifyForm mode="reset" token={typeof token === "string" ? token.slice(0, 256) : ""} />;
}
