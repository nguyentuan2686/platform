import type { Metadata } from "next";
import { VerifyForm } from "@/components/auth-forms";

export const metadata: Metadata = { title: "Xác nhận đăng nhập" };

/** Mail link target (identity-svc SiteMail path for site find). */
export default async function MagicLinkPage({ searchParams }: { searchParams: Promise<{ token?: string | string[] }> }) {
  const { token } = await searchParams;
  return <VerifyForm mode="magic-link/verify" token={typeof token === "string" ? token.slice(0, 256) : ""} />;
}
