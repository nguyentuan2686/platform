import type { Metadata } from "next";
import Link from "next/link";
import { CopyButton } from "@platform/web-core/ui/CopyButton";
import { readShownRecoveryCode } from "@/lib/loginCookies";
import { ackRecoveryCode } from "../passwordActions";
import "@/styles/auth.css";

export const dynamic = "force-dynamic";
export const metadata: Metadata = { title: "Mã khôi phục", robots: { index: false, follow: false } };

/**
 * Shows the recovery code (from a 10-minute cookie scoped to this page) until "Tôi đã lưu mã". A reload within
 * those minutes shows it again, so the copy says exactly that instead of "chỉ hiện một lần" (FB9).
 */
export default async function RecoveryCodePage() {
  const code = await readShownRecoveryCode();
  if (!code) {
    return (
      <main className="login">
        <h1 className="h-display">Mã khôi phục</h1>
        <p className="lead">Mã khôi phục không còn hiện ở đây nữa. Nếu chưa kịp lưu, con tạo mã mới trong Tài khoản.</p>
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
        Khi quên mật khẩu, mã này giúp con đặt mật khẩu mới. <b>Lưu mã ngay</b>: chép lại hoặc chụp màn hình và cất ở
        nơi an toàn. Sau khi con bấm “Tôi đã lưu mã” (hoặc sau 10 phút), trang này không hiện lại mã nữa. Mỗi mã dùng
        được một lần, sau đó con nhận mã mới.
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
