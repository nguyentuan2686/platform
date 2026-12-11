"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { useEffect, useId, useState, type ReactNode } from "react";
import { AdminIcon } from "./AdminIcon";
import type { AdminSection } from "./AdminShell";

/**
 * The admin sidebar. On a wide screen it is always shown; on a phone (CSS, ≤ 768 px) a top bar holds the brand and a
 * menu button that opens the same links as a drawer, closed again by Escape, a second press or a navigation.
 */
export function AdminNav({
  sections,
  current,
  label,
  menuLabel,
  brand,
  footer,
}: {
  sections: readonly AdminSection[];
  current?: string;
  label: string;
  menuLabel: string;
  brand?: { label: string; href: string; mark?: string };
  footer?: ReactNode;
}) {
  const pathname = usePathname();
  const [open, setOpen] = useState(false);
  const panelId = useId();
  useEffect(() => setOpen(false), [pathname]);
  useEffect(() => {
    if (!open) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") setOpen(false);
    };
    document.addEventListener("keydown", onKey);
    return () => document.removeEventListener("keydown", onKey);
  }, [open]);

  return (
    <aside className="adm-side" data-open={open ? "true" : "false"}>
      <div className="adm-bar">
        {brand && (
          <Link href={brand.href} className="adm-brand">
            <span className="adm-seal" aria-hidden="true">
              {brand.mark ?? "印"}
            </span>
            <span className="adm-brand-name">{brand.label}</span>
          </Link>
        )}
        <button
          type="button"
          className="adm-menu"
          aria-label={menuLabel}
          aria-expanded={open}
          aria-controls={panelId}
          onClick={() => setOpen((o) => !o)}
        >
          <AdminIcon name={open ? "close" : "menu"} />
        </button>
      </div>
      <div id={panelId} className="adm-panel" data-open={open ? "true" : "false"}>
        <nav className="adm-nav" aria-label={label}>
          {sections.map((s) => {
            const inner = (
              <>
                {s.icon && <AdminIcon name={s.icon} />}
                <span className="adm-nav-label">{s.label}</span>
                {s.badge !== undefined && s.badge > 0 && (
                  <span className="adm-badge" aria-label={`${s.badge} việc cần xử lý`}>
                    {s.badge}
                  </span>
                )}
              </>
            );
            return s.key === current ? (
              <span key={s.key} className="adm-nav-item" aria-current="page">
                {inner}
              </span>
            ) : (
              <Link key={s.key} href={s.href} className="adm-nav-item">
                {inner}
              </Link>
            );
          })}
        </nav>
        {footer && <div className="adm-side-foot">{footer}</div>}
      </div>
    </aside>
  );
}
