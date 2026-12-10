import type { Metadata } from "next";
import Link from "next/link";
import { CopyButton } from "@platform/web-core/ui/CopyButton";
import { readShownRecoveryCode } from "@/lib/loginCookies";
import { ackRecoveryCode } from "../passwordActions";
import "@/styles/auth.css";

export const dynamic = "force-dynamic";
export const metadata: Metadata = { title: "Mã khôi phục", robots: { index: false, follow: false } };

/** Shows the one-time recovery code (from a 10-minute cookie scoped to this page) until "Tôi đã lưu". */
export default async function RecoveryCodePage() {
  const code = await readShownRecoveryCode();
  if (!code) {
    return (
      <main className="login">
        <h1 className="h-display">Mã khôi phục</h1>
        <p className="lead">Mã chỉ hiện một lần và đã được ẩn. Con có thể tạo mã mới trong Tài khoản.</p>
        <Link href="/vi/tai-khoan" className="btn">
          Về Tài khoản
        </Link>
      </main>
    );
  }
  return (
    <main className="login">
      <h1 className="h-display">Lưu mã khôi phục</h1>
      <p className="lead">
        Khi quên mật khẩu, mã này giúp con đặt mật khẩu mới. Mã chỉ hiện <b>một lần</b>: chép lại hoặc chụp màn hình và
        cất ở nơi an toàn. Mỗi mã dùng được một lần, sau đó con nhận mã mới.
      </p>
      <p className="recovery-code">{code}</p>
      <CopyButton value={code} label="mã khôi phục" />
      <form action={ackRecoveryCode} className="logout">
        <button type="submit" className="btn">
          Tôi đã lưu mã
        </button>
      </form>
    </main>
  );
}
