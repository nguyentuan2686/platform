import Link from "next/link";
import { AskLink } from "@/components/AskLink";
import { BalanceChip } from "@/components/BalanceChip";
import { SiteNav } from "@/components/SiteNav";

export function SiteHeader() {
  return (
    <header className="site-header">
      <Link href="/vi" className="brand">
        Tử Vi Đẩu Số
      </Link>
      <SiteNav />
      <span className="header-actions">
        <BalanceChip />
        <AskLink />
      </span>
    </header>
  );
}
