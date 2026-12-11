import "server-only";
import { callJson } from "@/lib/http";

// Types mirror the /tuvi/admin/qa operations of contracts/openapi/reading-tuvi.yaml. Server code only: every call carries
// ADMIN_API_TOKEN (X-Admin-Token) and the admin's account id (X-Admin-Account, for reading-tuvi's audit log).
export const ADMIN_SOURCES = ["llm", "extractive", "facts", "refused", "failed", "pending"] as const;
export const ADMIN_KINDS = ["free", "paid", "admin"] as const;
export type AdminSource = (typeof ADMIN_SOURCES)[number];
export type AdminKind = (typeof ADMIN_KINDS)[number];
export type Rating = "good" | "bad";

export type AdminQaItem = {
  reading_id: string;
  created_at: string;
  topic: string;
  kind: AdminKind;
  source: AdminSource;
  provider: string | null;
  turns: number;
  first_question: string | null;
  rating: Rating | null;
};
export type AdminQaList = {
  from: string;
  to: string;
  page: number;
  size: number;
  total: number;
  has_more: boolean;
  search: { scanned: number; limit: number; truncated: boolean } | null;
  items: AdminQaItem[];
};
export type AdminQaReview = { rating: Rating; note: string | null; reviewed_at: string };
export type AdminQaTurn = {
  seq: number;
  question: string | null;
  answer: string | null;
  source: AdminSource | null;
  provider: string | null;
  created_at: string;
  answered_at: string | null;
};
export type AdminQaThread = {
  reading_id: string;
  created_at: string;
  topic: string;
  kind: AdminKind;
  source: AdminSource;
  status: string;
  refusal_reason: string | null;
  prompt_version: number | null;
  turns: AdminQaTurn[];
  review: AdminQaReview | null;
};
export type AdminQaWindow = {
  total: number;
  by_source: Record<AdminSource, number>;
  refusal_rate: number;
  avg_latency_ms: number | null;
  p95_latency_ms: number | null;
};
export type AdminQaStats = { today: AdminQaWindow; week: AdminQaWindow };

/** The list filters as the page reads them from its URL; empty strings are left out of the upstream query. */
export type AdminQaFilter = {
  from?: string;
  to?: string;
  topic?: string;
  source?: string;
  kind?: string;
  q?: string;
  /** "unanswered": PENDING, RETRYING, FAILED or REFUND_PENDING readings only. */
  status?: string;
  page?: number;
};

const seg = encodeURIComponent;
const opts = (adminId: string) => ({ admin: true, headers: { "x-admin-account": adminId } });

export function listAdminQa(adminId: string, f: AdminQaFilter): Promise<AdminQaList> {
  const qs = new URLSearchParams();
  for (const k of ["from", "to", "topic", "source", "kind", "status", "q"] as const) {
    const v = f[k]?.trim();
    if (v) qs.set(k, v);
  }
  if (f.page && f.page > 1) qs.set("page", String(f.page));
  const query = qs.toString();
  return callJson<AdminQaList>("reading", `/tuvi/admin/qa${query ? `?${query}` : ""}`, opts(adminId));
}

export function adminQaStats(adminId: string): Promise<AdminQaStats> {
  return callJson<AdminQaStats>("reading", "/tuvi/admin/qa/stats", opts(adminId));
}

export function adminQaThread(adminId: string, readingId: string): Promise<AdminQaThread> {
  return callJson<AdminQaThread>("reading", `/tuvi/admin/qa/${seg(readingId)}`, opts(adminId));
}

export function saveAdminQaReview(adminId: string, readingId: string, rating: Rating, note: string | null): Promise<AdminQaReview> {
  return callJson<AdminQaReview>("reading", `/tuvi/admin/qa/${seg(readingId)}/review`, {
    ...opts(adminId),
    method: "PUT",
    body: { rating, note },
  });
}
