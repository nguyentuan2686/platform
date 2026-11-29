import type { Metadata } from "next";
import Link from "next/link";
import { redirect } from "next/navigation";
import { LoginForm } from "@/components/LoginForm";
import { PasswordLoginForm, SignupForm } from "@/components/PasswordForms";
import { ProviderButtons } from "@/components/ProviderButtons";
import { cfg } from "@/lib/config";
import { degradeOrThrow } from "@/lib/degrade";
import { safeNext } from "@/lib/safeNext";
import { getViewer } from "@/lib/session";
import "@/styles/auth.css";

export const dynamic = "force-dynamic";
export const metadata: Metadata = { title: "Đăng nhập", robots: { index: false, follow: false } };

type Search = Promise<{ next?: string | string[]; loi?: string | string[]; tab?: string | string[] }>;
const one = (v: string | string[] | undefined) => (typeof v === "string" ? v : undefined);

const PROVIDER_ERROR: Record<string, string> = {
  google: "Đăng nhập Google chưa thành, con thử lại hoặc dùng tên đăng nhập.",
  facebook: "Đăng nhập Facebook chưa thành, con thử lại hoặc dùng tên đăng nhập.",
};

async function isAccount(): Promise<boolean> {
  try {
    return (await getViewer()).kind === "account";
  } catch (e) {
    degradeOrThrow(e, "login-page");
    return false;
  }
}

export default async function LoginPage({ searchParams }: { searchParams: Search }) {
  const sp = await searchParams;
  const next = safeNext(one(sp.next));
  if (await isAccount()) redirect(next);
  const c = cfg();
  const signup = one(sp.tab) === "dang-ky";
  const error = PROVIDER_ERROR[one(sp.loi) ?? ""];
  const tabHref = (tab?: string) => {
    const q = new URLSearchParams();
    if (tab) q.set("tab", tab);
    if (next !== safeNext(undefined)) q.set("next", next);
    const s = q.toString();
    return s ? `/vi/dang-nhap?${s}` : "/vi/dang-nhap";
  };

  return (
    <main className="login">
      <span className="stamp stamp-lg" aria-hidden="true">
        命
      </span>
      <h1 className="h-display">Lưu lá số và nạp lượt</h1>
      <p className="lead">Tạo tài khoản để giữ lá số, lịch sử bài luận và số lượt. Tặng 1 lượt cho lần đầu.</p>
      {error && (
        <p role="alert" className="form-alert">
          {error}
        </p>
      )}
      <nav className="auth-tabs" aria-label="Đăng nhập hoặc đăng ký">
        <Link href={tabHref()} className="auth-tab" aria-current={signup ? undefined : "page"}>
          Đăng nhập
        </Link>
        <Link href={tabHref("dang-ky")} className="auth-tab" aria-current={signup ? "page" : undefined}>
          Đăng ký
        </Link>
      </nav>
      {signup ? (
        <SignupForm next={next} siteKey={c.turnstileSiteKey} withEmail={c.emailLogin} />
      ) : (
        <PasswordLoginForm next={next} siteKey={c.turnstileSiteKey} />
      )}
      <ProviderButtons next={next} google={c.googleLogin} facebook={c.facebookLogin} />
      {!signup && c.emailLogin && (
        <section className="auth-email" aria-label="Đăng nhập bằng email">
          <p className="auth-or">hoặc nhận link đăng nhập qua email</p>
          <LoginForm next={next} />
        </section>
      )}
    </main>
  );
}
