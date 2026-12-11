import type { Metadata } from "next";
import { LoginForm } from "@/components/auth-forms";

export const dynamic = "force-dynamic";
export const metadata: Metadata = { title: "Đăng nhập" };

export default function LoginPage() {
  return <LoginForm turnstileSiteKey={process.env.TURNSTILE_SITE_KEY ?? ""} />;
}
