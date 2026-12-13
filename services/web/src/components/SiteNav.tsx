"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { isActive, TOP_NAV } from "@/lib/nav";

/** Desktop top menu on one line (phones use the TabBar instead); the brand and the header name cover home and account. */
export function SiteNav() {
  const pathname = usePathname();
  return (
    <nav className="site-nav" aria-label="Mục chính">
      {TOP_NAV.map((n) => (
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
