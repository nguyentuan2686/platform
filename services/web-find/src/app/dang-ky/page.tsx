import type { Metadata } from "next";
import { SignupForm } from "@/components/auth-forms";

export const dynamic = "force-dynamic";
export const metadata: Metadata = { title: "Tạo tài khoản" };

export default function SignupPage() {
  return <SignupForm turnstileSiteKey={process.env.TURNSTILE_SITE_KEY ?? ""} />;
}
