import "server-only";
import type { SeriesPoint, StatWindow } from "@platform/web-core/adminFormat";
import { logRefusalOrThrow } from "@/lib/degrade";
import { callJson, logUpstream, UpstreamError } from "@/lib/http";

// Read-only admin stats of the tử vi site (docs/superpowers/specs/2026-12-11-admin-dashboard-design.md, "Backend
// contracts"). Server code only: every call carries ADMIN_API_TOKEN (X-Admin-Token) on top of the internal token.
const SITE = "tuvi";
const ADMIN = { admin: true } as const;

export type Series = SeriesPoint[];
/** Visitors are kept 35 days: no all-time total. */
export type VisitorWindow = Omit<StatWindow, "total">;

export type IdentityStats = {
  accounts: StatWindow;
  guests: StatWindow;
  sign_ins: StatWindow;
  accounts_by_method: { google: number; facebook: number; password: number; email_only: number };
  credits: { granted: StatWindow; consumed: StatWindow; outstanding: number; active_passes: number };
  admin_questions: StatWindow;
  shares: StatWindow;
  saved_profiles: number;
  series: { accounts: Series; guests: Series; sign_ins: Series };
};

export type AccountSummary = {
  id: string;
  email: string | null;
  username: string | null;
  display_name: string | null;
  methods: string[];
  created_at: string;
  last_sign_in_at: string | null;
  balance: number;
};
export type AccountPage = { items: AccountSummary[]; page: number; has_more: boolean };
export type LedgerRow = { delta: number; source: string; reason: string; topic: string | null; created_at: string };
export type PassRow = { kind: string; starts_at: string; ends_at: string; questions_included: number | null };
export type AccountDetail = AccountSummary & { ledger: LedgerRow[]; passes: PassRow[]; profiles: number; shares: number };

export type Traffic = {
  views: StatWindow;
  visitors: VisitorWindow;
  series: { views: Series; visitors: Series };
  top_pages_d30: { path: string; views: number }[];
  referrers_d30: { referrer: string; views: number }[];
  devices_d30: { mobile: number; tablet: number; desktop: number };
};

export type PaymentStats = {
  revenue_vnd: StatWindow;
  paid_orders: StatWindow;
  pending_orders: number;
  expired_orders_d30: number;
  refunds: StatWindow;
  by_product_d30: { product_code: string; orders: number; revenue_vnd: number }[];
  series: { revenue_vnd: Series; paid_orders: Series };
};
export type AdminOrder = {
  id: string;
  code: string;
  account_id: string;
  product_code: string;
  amount: string;
  currency: string;
  status: string;
  created_at: string;
  paid_at: string | null;
};
export type OrderPage = { items: AdminOrder[]; page: number; has_more: boolean };

export type ReadingDashboard = {
  questions: StatWindow;
  follow_ups: StatWindow;
  answered: StatWindow;
  unanswered: { pending: number; retrying: number; failed: number; refund_pending: number; refused_d30: number };
  by_kind_d30: { paid: number; free: number; admin: number };
  by_topic_d30: { topic: string; count: number }[];
  latency_ms_d7: { avg: number | null; p95: number | null };
  llm: {
    requests: StatWindow;
    cost_micro_usd: StatWindow;
    by_provider_d30: {
      provider: string;
      requests: number;
      prompt_tokens: number;
      completion_tokens: number;
      cost_micro_usd: number;
      exhausted_until: string | null;
    }[];
  };
  features: { chart: StatWindow; number_check: StatWindow; year: StatWindow; today: StatWindow };
  series: { questions: Series; answered: Series; unanswered: Series; llm_cost_micro_usd: Series };
  recent: { id: string; kind: string; topic: string; status: string; created_at: string; answered_at: string | null }[];
};


// Contract guards: a body of the wrong shape (an older service, a contract drift) is an upstream failure of that
// card, logged like any unreadable body, never a crash of the whole page.
type Obj = Record<string, unknown>;
const obj = (v: unknown): v is Obj => typeof v === "object" && v !== null && !Array.isArray(v);
const num = (v: unknown) => typeof v === "number" && Number.isFinite(v);
const win = (v: unknown) => obj(v) && num(v.today) && num(v.d7) && num(v.d30) && num(v.prev_d7) && num(v.prev_d30);
const ser = (v: unknown) => Array.isArray(v) && v.every((p) => obj(p) && typeof p.day === "string" && num(p.value));
const all = (o: unknown, keys: string[], f: (v: unknown) => boolean) => obj(o) && keys.every((k) => f(o[k]));
const pageOf = (d: unknown) => obj(d) && Array.isArray(d.items) && typeof d.has_more === "boolean";

const SHAPES = {
  identityStats: (d: unknown) =>
    obj(d) && all(d, ["accounts", "guests", "sign_ins", "shares"], win) && obj(d.credits) && win(d.credits.granted) && win(d.credits.consumed) &&
    all(d.accounts_by_method, ["google", "facebook", "password", "email_only"], num) && all(d.series, ["accounts", "guests", "sign_ins"], ser),
  traffic: (d: unknown) =>
    obj(d) && win(d.views) && win(d.visitors) && all(d.series, ["views", "visitors"], ser) && Array.isArray(d.top_pages_d30) &&
    Array.isArray(d.referrers_d30) && all(d.devices_d30, ["mobile", "tablet", "desktop"], num),
  paymentStats: (d: unknown) =>
    obj(d) && all(d, ["revenue_vnd", "paid_orders", "refunds"], win) && num(d.pending_orders) && Array.isArray(d.by_product_d30) &&
    all(d.series, ["revenue_vnd", "paid_orders"], ser),
  readingDashboard: (d: unknown) =>
    obj(d) && all(d, ["questions", "follow_ups", "answered"], win) && all(d.unanswered, ["pending", "retrying", "failed", "refund_pending"], num) &&
    obj(d.llm) && win(d.llm.requests) && win(d.llm.cost_micro_usd) && Array.isArray(d.llm.by_provider_d30) &&
    all(d.features, ["chart", "number_check", "year", "today"], win) && all(d.series, ["questions", "answered", "unanswered"], ser) &&
    Array.isArray(d.recent) && Array.isArray(d.by_topic_d30) && all(d.by_kind_d30, ["paid", "free", "admin"], num) && obj(d.latency_ms_d7),
  page: pageOf,
  account: (d: unknown) => obj(d) && typeof d.id === "string" && Array.isArray(d.methods) && Array.isArray(d.ledger) && Array.isArray(d.passes),
};

async function shaped<T>(svc: string, p: Promise<T>, ok: (d: unknown) => boolean): Promise<T> {
  const d = await p;
  if (!ok(d)) {
    logUpstream(svc, "bad_body");
    throw new UpstreamError("unavailable");
  }
  return d;
}
const qs = (params: Record<string, string | number | undefined>) => {
  const p = new URLSearchParams();
  for (const [k, v] of Object.entries(params)) if (v !== undefined && v !== "") p.set(k, String(v));
  return p.toString();
};

export function identityStats(): Promise<IdentityStats> {
  return shaped("identity", callJson<IdentityStats>("identity", `/admin/stats?${qs({ site: SITE })}`, ADMIN), SHAPES.identityStats);
}

export function traffic(): Promise<Traffic> {
  return shaped("identity", callJson<Traffic>("identity", `/admin/traffic?${qs({ site: SITE })}`, ADMIN), SHAPES.traffic);
}

/** Accounts matching `q` (trimmed, ≤ 100 chars; empty = all), 20 a page, newest first. */
export function listAccounts(q: string, page: number): Promise<AccountPage> {
  return shaped("identity", callJson<AccountPage>("identity", `/admin/accounts?${qs({ site: SITE, q: q.trim().slice(0, 100), page })}`, ADMIN), SHAPES.page);
}

export function accountDetail(id: string): Promise<AccountDetail> {
  return shaped("identity", callJson<AccountDetail>("identity", `/admin/accounts/${encodeURIComponent(id)}?${qs({ site: SITE })}`, ADMIN), SHAPES.account);
}

export function paymentStats(): Promise<PaymentStats> {
  return shaped("payment", callJson<PaymentStats>("payment", `/admin/stats?${qs({ site: SITE })}`, ADMIN), SHAPES.paymentStats);
}

export function listAdminOrders(f: { accountId?: string; page: number }): Promise<OrderPage> {
  return shaped("payment", callJson<OrderPage>("payment", `/admin/orders?${qs({ site: SITE, account_id: f.accountId, page: f.page })}`, ADMIN), SHAPES.page);
}

/** reading-tuvi wants the admin's account id too (X-Admin-Account, its audit log). */
export function readingDashboard(adminId: string): Promise<ReadingDashboard> {
  return shaped("reading", callJson<ReadingDashboard>("reading", "/tuvi/admin/dashboard", { ...ADMIN, headers: { "x-admin-account": adminId } }), SHAPES.readingDashboard);
}

export type Loaded<T> = { ok: true; data: T } | { ok: false; error: string };
export const NOT_LOADED = "Không tải được";

/**
 * One upstream's part of an admin page: its data, or "Không tải được" so only its own cards degrade. A refusal (a
 * wrong admin token, a 404 from an older service) is logged with the part name; a 5xx or timeout was logged by
 * http.ts; a bug rethrows to the error page.
 */
export async function settle<T>(p: Promise<T>, part: string): Promise<Loaded<T>> {
  try {
    return { ok: true, data: await p };
  } catch (e) {
    logRefusalOrThrow(e, part);
    return { ok: false, error: NOT_LOADED };
  }
}
