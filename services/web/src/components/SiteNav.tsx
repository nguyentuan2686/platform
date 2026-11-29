"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { isActive, NAV } from "@/lib/nav";

/** Desktop top menu: every section on one line (phones use the TabBar instead). */
export function SiteNav() {
  const pathname = usePathname();
  return (
    <nav className="site-nav" aria-label="Mục chính">
      {NAV.map((n) => (
        <Link
          key={n.key}
          href={n.href}
          className={`site-nav-item${n.key === "ask" ? " site-nav-ask" : ""}`}
          aria-current={isActive(n, pathname) ? "page" : undefined}
        >
          {n.label}
        </Link>
      ))}
    </nav>
  );
}
