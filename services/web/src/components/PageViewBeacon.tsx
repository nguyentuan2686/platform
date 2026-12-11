"use client";

import { usePathname } from "next/navigation";
import { useEffect, useRef } from "react";

const SKIP = /^\/(?:vi\/quan-tri|api)(?:\/|$)/;

/**
 * Counts page views for the owner's dashboard: on first load and on every client-side navigation it posts
 * {path, ref} to /api/pv (same origin, no cookie read or set). path = location.pathname (never the query);
 * ref = document.referrer on first load, the previous page afterwards. Skipped for the admin console, the API,
 * automated browsers and prerendering.
 */
export function PageViewBeacon() {
  const pathname = usePathname();
  const prev = useRef<string | null>(null);
  useEffect(() => {
    const path = window.location.pathname;
    const ref = prev.current === null ? document.referrer : `${window.location.origin}${prev.current}`;
    prev.current = path;
    if (SKIP.test(path) || navigator.webdriver || (document.visibilityState as string) === "prerender") return;
    const body = JSON.stringify({ path, ref });
    try {
      if (typeof navigator.sendBeacon === "function") navigator.sendBeacon("/api/pv", body);
      else void fetch("/api/pv", { method: "POST", body, keepalive: true, credentials: "omit" }).catch(() => undefined);
    } catch {
      // catch-ok: counting is best effort; a browser that refuses the beacon just is not counted
    }
  }, [pathname]);
  return null;
}
