"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";

/** The always-visible way to Hỏi thầy, in the header of every page except the asking pages themselves. */
export function AskLink() {
  const pathname = usePathname();
  if (pathname === "/vi/hoi" || pathname.startsWith("/vi/hoi/")) return null;
  return (
    <Link href="/vi/hoi" className="ask-link">
      <span className="ask-link-glyph" aria-hidden="true">
        問
      </span>
      Hỏi thầy
    </Link>
  );
}
