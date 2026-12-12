const SHAPE = /^[0-9A-Fa-f:.]{2,45}$/;

/**
 * The end user's IP as Cloudflare saw it (`Cf-Connecting-IP`: Cloudflare's edge always sets it and
 * only cloudflared reaches the cluster, so a client cannot spoof it in prod), for identity-svc's
 * per-client caps. Undefined when absent (local runs) or not shaped like an IP literal. Never
 * logged. Same rule as services/web/src/lib/clientIp.ts, reading the BFF request's headers.
 */
export function clientIp(headers: Headers): string | undefined {
  const v = headers.get("cf-connecting-ip")?.trim();
  return v && SHAPE.test(v) ? v : undefined;
}
