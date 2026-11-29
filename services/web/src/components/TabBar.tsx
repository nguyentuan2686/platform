"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";

type Tab = { key: string; label: string; glyph: string; href: string; also?: string[] };

const TABS: Tab[] = [
  { key: "today", label: "Hôm nay", glyph: "今", href: "/vi/hom-nay" },
  { key: "chart", label: "Lá số", glyph: "命", href: "/vi/la-so" },
  { key: "ask", label: "Hỏi thầy", glyph: "問", href: "/vi/hoi", also: ["/vi/lich-su"] },
  { key: "account", label: "Tài khoản", glyph: "我", href: "/vi/tai-khoan" },
];

export function TabBar() {
  const pathname = usePathname();
  // A tab also owns the pages below it (a reading under /vi/hoi, transactions under /vi/tai-khoan).
  const own = (p: string) => pathname === p || pathname.startsWith(`${p}/`);
  const isActive = (t: Tab) => own(t.href) || (t.also?.some(own) ?? false);
  return (
    <nav className="tabbar" aria-label="Điều hướng chính">
      {TABS.map((t) => (
        <Link key={t.key} href={t.href} className="tab" aria-current={isActive(t) ? "page" : undefined}>
          <span className="tab-glyph" aria-hidden="true">
            {t.glyph}
          </span>
          <span className="tab-label">{t.label}</span>
        </Link>
      ))}
    </nav>
  );
}
