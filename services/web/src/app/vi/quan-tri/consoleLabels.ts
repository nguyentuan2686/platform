// Vietnamese labels of the admin console (owner-facing). Client-safe.
import { isProductCode, productCopy, statusLabel } from "@/lib/products";
import type { OrderStatus } from "@/lib/payment";
import { KIND_LABEL, statusLabel as qaStatusLabel } from "./hoi-dap/labels";

export type ChipState = "ok" | "wait" | "bad" | undefined;

const ORDER_STATUSES = ["PENDING", "EXPIRED", "PAID", "REFUND_REQUESTED", "REFUNDED"];

export function orderStatusLabel(s: string): string {
  return ORDER_STATUSES.includes(s) ? statusLabel(s as OrderStatus) : s;
}

export function orderState(s: string): ChipState {
  if (s === "PAID") return "ok";
  if (s === "PENDING") return "wait";
  if (s === "REFUND_REQUESTED" || s === "REFUNDED") return "bad";
  return undefined;
}

export function productLabel(code: string): string {
  return isProductCode(code) ? productCopy(code).title : code;
}

const METHOD: Record<string, string> = { google: "Google", facebook: "Facebook", password: "Mật khẩu", email_only: "Chỉ email" };
export function methodLabel(m: string): string {
  return METHOD[m] ?? m;
}

const SOURCE: Record<string, string> = {
  "(truc tiep)": "Vào thẳng",
  "(noi bo)": "Chuyển trang trong web",
  "(khac)": "Khác",
  google: "Google",
  facebook: "Facebook",
  zalo: "Zalo",
  bing: "Bing",
  youtube: "YouTube",
  tiktok: "TikTok",
};
export function sourceLabel(s: string): string {
  return SOURCE[s] ?? s;
}

export function pathLabel(p: string): string {
  return p === "/(khac)" ? "Trang khác" : p;
}

const DEVICE: Record<string, string> = { mobile: "Điện thoại", tablet: "Máy tính bảng", desktop: "Máy tính" };
export function deviceLabel(d: string): string {
  return DEVICE[d] ?? d;
}

export function qaKindLabel(k: string): string {
  const key = k.toLowerCase();
  return Object.hasOwn(KIND_LABEL, key) ? KIND_LABEL[key as keyof typeof KIND_LABEL] : k;
}

export { qaStatusLabel };

export function qaState(s: string): ChipState {
  if (s === "ANSWERED") return "ok";
  if (s === "PENDING" || s === "RETRYING" || s === "REFUND_PENDING") return "wait";
  if (s === "FAILED" || s === "REFUSED") return "bad";
  return undefined;
}

export function unansweredTotal(u: { pending: number; retrying: number; failed: number; refund_pending: number }): number {
  return u.pending + u.retrying + u.failed + u.refund_pending;
}

/** How an account is shown in lists: its display name, else login name, else email. */
export function who(a: { display_name: string | null; username: string | null; email: string | null }): string {
  return a.display_name || a.username || a.email || "(chưa có tên)";
}

/** Grafana of prod: https://giamsat.<public domain>; null for a local or IP origin (no Grafana there). */
export function grafanaUrl(webOrigin: string): string | null {
  let host: string;
  try {
    host = new URL(webOrigin).hostname;
  } catch {
    return null; // catch-ok: a malformed WEB_ORIGIN only hides the Grafana link
  }
  if (host === "localhost" || host.endsWith(".localhost") || /^[\d.]+$/.test(host) || host.includes(":")) return null;
  return `https://giamsat.${host.replace(/^www\./, "")}`;
}
