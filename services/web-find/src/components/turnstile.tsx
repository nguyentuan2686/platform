"use client";

import Script from "next/script";
import { useEffect } from "react";

declare global {
  interface Window {
    turnstile?: { reset: (widget?: string) => void };
  }
}

/**
 * Cloudflare Turnstile (implicit render): the widget adds a hidden `cf-turnstile-response` input to
 * the surrounding form. A token is single use, so the widget is reset whenever `resetKey` changes
 * (a failed attempt). Renders nothing without a site key.
 */
export function Turnstile({ siteKey, resetKey }: { siteKey: string; resetKey?: unknown }) {
  useEffect(() => {
    if (resetKey !== undefined && resetKey !== null) {
      try {
        window.turnstile?.reset();
      } catch {
        /* catch-ok: browser code; a widget that is not ready yet resets itself on load */
      }
    }
  }, [resetKey]);
  if (!siteKey) return null;
  return (
    <>
      <Script src="https://challenges.cloudflare.com/turnstile/v0/api.js" strategy="afterInteractive" />
      <div className="cf-turnstile auth-turnstile" data-sitekey={siteKey} data-language="vi" data-theme="light" />
    </>
  );
}
