import Link from "next/link";
import { KINDS, XEM_SO_PATH, type XemSoSlug } from "@/content/xemSo";

/**
 * SIM / Số tài khoản / Biển số xe as segmented tabs. Each tab is a real link to its own page (kept for
 * search engines); the page opens with that tab selected and its form right below.
 */
export function XemSoTabs({ current }: { current: XemSoSlug }) {
  return (
    <nav className="seg-tabs" aria-label="Loại số">
      {KINDS.map((k) => (
        <Link
          key={k.slug}
          href={`${XEM_SO_PATH}/${k.slug}`}
          scroll={false}
          className="seg-tab"
          aria-current={k.slug === current ? "page" : undefined}
        >
          {k.name}
        </Link>
      ))}
    </nav>
  );
}
