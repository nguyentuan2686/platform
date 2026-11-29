"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { useEffect, useState } from "react";
import { isActive, NAV, TAB_KEYS } from "@/lib/nav";

const TABS = NAV.filter((n) => TAB_KEYS.includes(n.key));
const MORE = NAV.filter((n) => !TAB_KEYS.includes(n.key));

/** Phones: four tabs plus "Thêm", which opens the other sections. Hidden on desktop (SiteNav there). */
export function TabBar() {
  const pathname = usePathname();
  const [open, setOpen] = useState(false);
  useEffect(() => setOpen(false), [pathname]);
  const moreActive = MORE.some((n) => isActive(n, pathname));
  return (
    <nav className="tabbar" aria-label="Điều hướng chính">
      {TABS.map((t) => (
        <Link key={t.key} href={t.href} className="tab" aria-current={isActive(t, pathname) ? "page" : undefined}>
          <span className="tab-glyph" aria-hidden="true">
            {t.glyph}
          </span>
          <span className="tab-label">{t.label}</span>
        </Link>
      ))}
      <button
        type="button"
        className="tab"
        aria-expanded={open}
        aria-controls="tab-more"
        data-current={moreActive ? "true" : undefined}
        onClick={() => setOpen((o) => !o)}
      >
        <span className="tab-glyph" aria-hidden="true">
          多
        </span>
        <span className="tab-label">Thêm</span>
      </button>
      {open && (
        <div id="tab-more" className="tab-more">
          {MORE.map((n) => (
            <Link key={n.key} href={n.href} className="tab-more-item" aria-current={isActive(n, pathname) ? "page" : undefined}>
              <span className="tab-glyph" aria-hidden="true">
                {n.glyph}
              </span>
              {n.label}
            </Link>
          ))}
        </div>
      )}
    </nav>
  );
}
