import type { Metadata, Viewport } from "next";
import Link from "next/link";
import type { ReactNode } from "react";
import { AccountLink } from "@/components/account-link";
import { appName, publicIndex } from "@/lib/site";
import "./globals.css";

export const dynamic = "force-dynamic";

export function generateMetadata(): Metadata {
  const name = appName();
  return {
    title: { default: name, template: "%s · " + name },
    description: "Tìm đồ thất lạc, thú cưng đi lạc, bạn cùng mục đích và người ở ghép.",
    applicationName: name,
    manifest: "/manifest.webmanifest",
    icons: { icon: "/icons/icon-192.png", apple: "/icons/icon-192.png" },
    robots: publicIndex() ? { index: true, follow: true } : { index: false, follow: false },
  };
}

export const viewport: Viewport = { themeColor: "#1f6f5c", width: "device-width", initialScale: 1 };

export default function RootLayout({ children }: { children: ReactNode }) {
  return (
    <html lang="vi">
      <body>
        <header className="site-header">
          <Link className="brand" href="/">{appName()}</Link>
          <nav className="header-actions" aria-label="Tài khoản">
            <button type="button" className="bell" aria-label="Thông báo (sắp có)" title="Thông báo (sắp có)" disabled>
              <svg viewBox="0 0 24 24" width="22" height="22" aria-hidden="true"><path fill="currentColor" d="M12 22a2.5 2.5 0 0 0 2.45-2h-4.9A2.5 2.5 0 0 0 12 22Zm7-6V11a7 7 0 0 0-5.5-6.84V3a1.5 1.5 0 0 0-3 0v1.16A7 7 0 0 0 5 11v5l-2 2v1h18v-1l-2-2Z" /></svg>
            </button>
            <Link className="account" href="/cua-toi">Của tôi</Link>
            <AccountLink />
          </nav>
        </header>
        <main className="site-main">{children}</main>
        <footer className="site-footer">
          <nav aria-label="Chân trang">
            <Link href="/chinh-sach">Chính sách quyền riêng tư</Link>
            <Link href="/dieu-khoan">Điều khoản</Link>
            <Link href="/cam-on">Cảm ơn</Link>
          </nav>
        </footer>
      </body>
    </html>
  );
}
