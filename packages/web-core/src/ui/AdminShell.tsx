import Link from "next/link";
import type { ReactNode } from "react";
import type { AdminIconName } from "./AdminIcon";
import { AdminNav } from "./AdminNav";

/** One section of the admin area the app plugs in (dashboard, payments queue, Q&A review...). */
export type AdminSection = {
  key: string;
  label: string;
  href: string;
  /** Sidebar icon. */
  icon?: AdminIconName;
  /** Open items in the section (e.g. unanswered questions); 0 or absent shows nothing. */
  badge?: number;
};

/**
 * The frame of every admin page: a sidebar with the brand and the section links (a top bar with a menu button on a
 * phone), then the page with its optional title. `current` is the section shown (a span with aria-current, not a link);
 * `extra` links sit above the title (e.g. "‹ back to the list"); `footer` goes under the links (e.g. a Grafana link).
 * Call requireAdmin() (@platform/web-core/admin) before rendering it: the shell itself checks nothing.
 */
export function AdminShell({
  sections,
  current,
  extra = [],
  title,
  label = "Admin sections",
  menuLabel = "Menu",
  brand,
  footer,
  children,
}: {
  sections: readonly AdminSection[];
  current?: string;
  extra?: readonly { label: string; href: string }[];
  title?: string;
  /** Accessible name of the section links, in the site's language. */
  label?: string;
  /** Accessible name of the phone menu button. */
  menuLabel?: string;
  /** The console's name at the top of the sidebar, linking to its home. */
  brand?: { label: string; href: string; mark?: string };
  footer?: ReactNode;
  children?: ReactNode;
}) {
  return (
    <div className="adm">
      <AdminNav sections={sections} current={current} label={label} menuLabel={menuLabel} brand={brand} footer={footer} />
      <main className="admin adm-main">
        {extra.length > 0 && (
          <p className="adm-crumbs">
            {extra.map((x) => (
              <Link key={x.href} href={x.href}>
                {x.label}
              </Link>
            ))}
          </p>
        )}
        {title && <h1 className="adm-title">{title}</h1>}
        {children}
      </main>
    </div>
  );
}
