/**
 * Response headers every page and asset of a site sends (each app's next.config.ts `headers()`).
 *
 * The CSP is static, so pages stay prerenderable: Next's inline bootstrap scripts need
 * 'unsafe-inline' (a nonce would force every page to render per request). It still stops
 * scripts, frames and connections to foreign hosts, plugins, a foreign <base>, and framing.
 * form-action is left open: the Google/Facebook login form posts to the app, which redirects to
 * the provider, and browsers apply form-action to that redirect too.
 */

export type HeaderPair = { key: string; value: string };

/** The bank-QR hosts payment-svc may return (VIETQR_IMAGE_URL_TEMPLATE); the UI allowlists the same two. */
const QR_HOSTS = ["https://qr.sepay.vn", "https://img.vietqr.io"];
const TURNSTILE = "https://challenges.cloudflare.com";
/** Cloudflare Web Analytics: the edge injects its beacon script, which reports to cloudflareinsights.com. */
const CF_INSIGHTS_SCRIPT = "https://static.cloudflareinsights.com";
const CF_INSIGHTS_REPORT = "https://cloudflareinsights.com";

export function contentSecurityPolicy({ dev }: { dev: boolean }): string {
  const script = ["'self'", "'unsafe-inline'", TURNSTILE, CF_INSIGHTS_SCRIPT, ...(dev ? ["'unsafe-eval'"] : [])];
  return [
    "default-src 'self'",
    `script-src ${script.join(" ")}`,
    "style-src 'self' 'unsafe-inline'",
    `img-src 'self' data: blob: ${QR_HOSTS.join(" ")}`,
    "font-src 'self' data:",
    `connect-src 'self' ${CF_INSIGHTS_REPORT}`,
    `frame-src ${TURNSTILE}`,
    "object-src 'none'",
    "base-uri 'self'",
    "frame-ancestors 'none'",
  ].join("; ");
}

export function securityHeaders({ dev }: { dev: boolean }): HeaderPair[] {
  return [
    { key: "Content-Security-Policy", value: contentSecurityPolicy({ dev }) },
    // No includeSubDomains: other hosts under the domain (Grafana behind Cloudflare Access) are not ours to pin.
    { key: "Strict-Transport-Security", value: "max-age=31536000" },
    { key: "X-Frame-Options", value: "DENY" },
    { key: "X-Content-Type-Options", value: "nosniff" },
    { key: "Referrer-Policy", value: "strict-origin-when-cross-origin" },
    { key: "Permissions-Policy", value: "camera=(), microphone=(), geolocation=(), payment=(), usb=()" },
  ];
}
