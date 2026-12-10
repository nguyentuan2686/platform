import Link from "next/link";
import type { ReactNode } from "react";

/** One tab of the admin area: a section the app plugs in (payments queue, Q&A review...). */
export type AdminSection = { key: string; label: string; href: string };

/**
 * The frame of every admin page: the section tabs, then an optional title, then the page. `current` is the section
 * shown (a span with aria-current, not a link); `extra` links follow the tabs (e.g. "‹ back to the list"). Call
 * requireAdmin() (@platform/web-core/admin) before rendering it: the shell itself checks nothing.
 */
export function AdminShell({
  sections,
  current,
  extra = [],
  title,
  label = "Admin sections",
  children,
}: {
  sections: readonly AdminSection[];
  current?: string;
  extra?: readonly { label: string; href: string }[];
  title?: string;
  /** Accessible name of the tab list, in the site's language. */
  label?: string;
  children?: ReactNode;
}) {
  return (
    <main className="admin">
      <nav className="admin-tabs" aria-label={label}>
        {sections.map((s) =>
          s.key === current ? (
            <span key={s.key} aria-current="page">
              {s.label}
            </span>
          ) : (
            <Link key={s.key} href={s.href}>
              {s.label}
            </Link>
          ),
        )}
        {extra.map((x) => (
          <Link key={x.href} href={x.href}>
            {x.label}
          </Link>
        ))}
      </nav>
      {title && <h1 className="h-display">{title}</h1>}
      {children}
    </main>
  );
}
