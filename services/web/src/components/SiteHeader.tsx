import Link from "next/link";
import { AskLink } from "@/components/AskLink";
import { BalanceChip } from "@/components/BalanceChip";

export function SiteHeader() {
  return (
    <header className="site-header">
      <Link href="/vi" className="brand">
        Tử Vi Đẩu Số
      </Link>
      <span className="header-actions">
        <BalanceChip />
        <AskLink />
      </span>
    </header>
  );
}
