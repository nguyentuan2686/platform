// payment-svc stub: products, SePay orders with VietQR instructions, order status, refund requests,
// the SePay webhook (Apikey auth; a matching transfer marks the order PAID and grants the credits or
// pass at the identity stub, like PaymentSucceeded) and the admin API: queue (unmatched transfers, refund requests) with
// its actions, seeded stats and the order list. In memory.
// When STUB_INTERNAL_TOKEN is set, every call but the webhook must carry it (else 401).
// Test control: POST /__admin-pay-seed {amount, content} adds one unmatched transfer.
import { randomUUID } from "node:crypto";
import { series, wave, windowOf } from "./adminData.mjs";
import * as identity from "./identity.mjs";

export const NAME = "payment-svc";
const WINDOW_MS = 30 * 60_000;
const PRODUCTS = [
  { code: "CREDIT_1", amount: "29000.00", currency: "VND" },
  { code: "CREDIT_5", amount: "119000.00", currency: "VND" },
  { code: "PASS_MONTH", amount: "49000.00", currency: "VND" },
  { code: "PASS_YEAR", amount: "399000.00", currency: "VND" },
  { code: "FAMILY_MONTH", amount: "89000.00", currency: "VND" },
  { code: "FAMILY_YEAR", amount: "699000.00", currency: "VND" },
];
// A tiny inline image stands in for the VietQR service (no network in e2e).
const QR =
  "data:image/svg+xml;utf8," +
  encodeURIComponent('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 4 4"><rect width="2" height="2"/><rect x="2" y="2" width="2" height="2"/></svg>');

/** order_id -> order (+ account_id) */
const orders = new Map();
const seenTx = new Set();
/** id -> unmatched transfer (admin queue) */
const unmatched = new Map();
/** id -> refund request */
const refundRequests = new Map();
let nextTx = 9001;

export function reset() {
  orders.clear();
  seenTx.clear();
  unmatched.clear();
  refundRequests.clear();
  nextTx = 9001;
}

const problem = (status, extra = {}) => ({ type: "urn:problem:stub", title: "stub", status, trace_id: "", ...extra });
const newCode = () => `TV${randomUUID().replace(/-/g, "").slice(0, 6).toUpperCase()}`;

function view(o) {
  const { account_id, ...rest } = o;
  void account_id;
  const status = rest.status === "PENDING" && Date.parse(rest.expires_at) <= Date.now() ? "EXPIRED" : rest.status;
  return { ...rest, status };
}

function webhook(req, res, body, send) {
  const want = process.env.STUB_SEPAY_SECRET ?? "";
  if (!want || req.headers.authorization !== `Apikey ${want}`) {
    send(res, 401, problem(401), "application/problem+json");
    return;
  }
  if (!body || body.id === undefined || typeof body.transferAmount !== "number") {
    send(res, 400, problem(400, { errors: [{ field: "body", message: "invalid" }] }), "application/problem+json");
    return;
  }
  if (body.transferType === "in" && !seenTx.has(String(body.id))) {
    seenTx.add(String(body.id));
    const content = String(body.content ?? "").toUpperCase();
    const o = [...orders.values()].find((x) => content.includes(x.code));
    if (o && (o.status === "PENDING") && body.transferAmount >= Number(o.amount)) {
      o.status = "PAID";
      o.paid_at = new Date().toISOString();
      identity.grant(o.account_id, o.product_code);
    }
  }
  send(res, 200, { success: true });
}

export function handle(req, res, body, send) {
  const url = new URL(req.url ?? "/", "http://stub");
  const route = `${req.method} ${url.pathname}`;
  if (route === "POST /__admin-pay-seed") {
    send(res, 200, seedUnmatched(body));
    return true;
  }
  if (route === "POST /webhooks/sepay") {
    webhook(req, res, body, send);
    return true;
  }
  const want = process.env.STUB_INTERNAL_TOKEN;
  if (want && req.headers["x-internal-token"] !== want) {
    send(res, 401, problem(401), "application/problem+json");
    return true;
  }
  if (route === "GET /products") {
    send(res, 200, PRODUCTS);
    return true;
  }
  if (route === "POST /orders") {
    const product = PRODUCTS.find((p) => p.code === body?.product_code);
    if (!product || body?.adult_confirmed !== true || typeof body?.account_id !== "string") {
      send(res, 400, problem(400, { errors: [{ field: product ? "adult_confirmed" : "product_code", message: "invalid" }] }), "application/problem+json");
      return true;
    }
    const now = Date.now();
    const o = {
      order_id: randomUUID(),
      code: newCode(),
      status: "PENDING",
      amount: product.amount,
      currency: "VND",
      provider: "SEPAY",
      product_code: product.code,
      created_at: new Date(now).toISOString(),
      expires_at: new Date(now + WINDOW_MS).toISOString(),
      account_id: body.account_id,
    };
    orders.set(o.order_id, o);
    send(res, 201, {
      ...view(o),
      payment: {
        kind: "VIETQR",
        bank_code: "TEST BANK",
        account_number: "0000000000",
        account_name: "TEST BANK",
        amount: o.amount,
        content: o.code,
        qr_image_url: QR,
      },
    });
    return true;
  }
  const accountId = url.searchParams.get("account_id");
  if (route === "GET /orders") {
    const mine = [...orders.values()].filter((o) => o.account_id === accountId).reverse();
    send(res, 200, mine.map(view));
    return true;
  }
  const one = /^\/orders\/([^/]+)(\/refund-requests)?$/.exec(url.pathname);
  if (one) {
    const o = orders.get(decodeURIComponent(one[1]));
    const owner = one[2] ? body?.account_id : accountId;
    if (!o || o.account_id !== owner) {
      send(res, 404, problem(404), "application/problem+json");
      return true;
    }
    if (req.method === "GET" && !one[2]) {
      send(res, 200, view(o));
      return true;
    }
    if (req.method === "POST" && one[2]) {
      if (o.status !== "PAID" || !o.product_code.startsWith("CREDIT_")) {
        send(res, 409, problem(409, { reason: "not_refundable" }), "application/problem+json");
        return true;
      }
      if (!identity.reverse(o.account_id, o.product_code)) {
        send(res, 409, problem(409, { reason: "credits_used" }), "application/problem+json");
        return true;
      }
      o.status = "REFUND_REQUESTED";
      const rr = {
        id: randomUUID(),
        order_id: o.order_id,
        provider: "SEPAY",
        amount: o.amount,
        currency: "VND",
        status: "OPEN",
        created_at: new Date().toISOString(),
      };
      refundRequests.set(rr.id, rr);
      send(res, 201, rr);
      return true;
    }
    return false;
  }
  if (url.pathname.startsWith("/admin/")) {
    if (req.headers["x-admin-token"] !== process.env.STUB_ADMIN_TOKEN) {
      send(res, 401, problem(401), "application/problem+json");
      return true;
    }
    return admin(req, res, body, send, url);
  }
  return false;
}

/** Demo orders of nobody, shown after the test's own in the admin order list. */
function demoOrders() {
  const now = Date.now();
  const codes = ["CREDIT_5", "PASS_MONTH", "CREDIT_1", "CREDIT_5", "PASS_YEAR", "CREDIT_1", "CREDIT_5", "PASS_MONTH", "CREDIT_5", "CREDIT_1", "CREDIT_5", "CREDIT_1"];
  return codes.map((code, i) => {
    const p = PRODUCTS.find((x) => x.code === code);
    const at = new Date(now - (i * 7 + 2) * 3600_000).toISOString();
    const status = i === 2 ? "EXPIRED" : i === 5 ? "REFUNDED" : "PAID";
    return {
      id: `00000000-0000-4000-9000-0000000000${String(i + 10)}`,
      code: `TVD${String(4821 - i * 37).padStart(4, "0")}`,
      account_id: `00000000-0000-4000-8000-00000000000${(i % 6) + 1}`,
      product_code: code,
      amount: p.amount,
      currency: "VND",
      status,
      created_at: at,
      paid_at: status === "EXPIRED" ? null : at,
    };
  });
}

function paymentStats() {
  const revenue = series(wave(1_150_000, 18_000, 420_000, 3));
  const paid = series(wave(14, 0.2, 5, 3));
  const live = [...orders.values()].filter((o) => o.status !== "PENDING");
  const liveRevenue = live.reduce((s, o) => s + Number(o.amount), 0);
  revenue[29].value += liveRevenue;
  paid[29].value += live.length;
  return {
    revenue_vnd: windowOf(revenue, { total: 182_430_000, prev_d7: 7_400_000, prev_d30: 29_800_000 }),
    paid_orders: windowOf(paid, { total: 2391, prev_d7: 88, prev_d30: 372 }),
    pending_orders: [...orders.values()].filter((o) => view(o).status === "PENDING").length + 3,
    expired_orders_d30: 41,
    refunds: windowOf(series(wave(0.4, 0, 0.6, 2)), { total: 18, prev_d7: 1, prev_d30: 5 }),
    by_product_d30: [
      { product_code: "CREDIT_5", orders: 214, revenue_vnd: 25_466_000 },
      { product_code: "PASS_MONTH", orders: 96, revenue_vnd: 4_704_000 },
      { product_code: "CREDIT_1", orders: 71, revenue_vnd: 2_059_000 },
      { product_code: "PASS_YEAR", orders: 9, revenue_vnd: 3_591_000 },
    ],
    series: { revenue_vnd: revenue, paid_orders: paid },
  };
}

function admin(req, res, body, send, url) {
  const route = `${req.method} ${url.pathname}`;
  if (route === "GET /admin/stats") {
    send(res, 200, paymentStats());
    return true;
  }
  if (route === "GET /admin/orders") {
    const acc = url.searchParams.get("account_id");
    const page = Math.max(1, Number(url.searchParams.get("page") ?? 1) || 1);
    const live = [...orders.values()].reverse().map((o) => {
      const v = view(o);
      return { id: o.order_id, code: o.code, account_id: o.account_id, product_code: o.product_code, amount: o.amount, currency: o.currency, status: v.status, created_at: o.created_at, paid_at: o.paid_at ?? null };
    });
    const all = [...live, ...demoOrders()].filter((o) => !acc || o.account_id === acc);
    send(res, 200, { items: all.slice((page - 1) * 20, page * 20), page, has_more: all.length > page * 20 });
    return true;
  }
  if (route === "GET /admin/unmatched-transactions") {
    send(res, 200, [...unmatched.values()]);
    return true;
  }
  if (route === "GET /admin/refund-requests") {
    send(res, 200, [...refundRequests.values()].filter((r) => r.status === "OPEN"));
    return true;
  }
  const tx = /^\/admin\/unmatched-transactions\/(\d+)\/(assign|resolve)$/.exec(url.pathname);
  if (req.method === "POST" && tx) {
    const t = unmatched.get(Number(tx[1]));
    if (!t) {
      send(res, 404, problem(404), "application/problem+json");
      return true;
    }
    if (tx[2] === "assign") {
      const o = [...orders.values()].find((x) => x.code === body?.order_code);
      if (!o) {
        send(res, 404, problem(404), "application/problem+json");
        return true;
      }
      if (o.status !== "PENDING") {
        send(res, 409, problem(409, { reason: "order_not_pending" }), "application/problem+json");
        return true;
      }
      if (Number(t.amount) < Number(o.amount)) {
        send(res, 409, problem(409, { reason: "amount_low" }), "application/problem+json");
        return true;
      }
      o.status = "PAID";
      o.paid_at = new Date().toISOString();
      identity.grant(o.account_id, o.product_code);
    }
    unmatched.delete(t.id);
    send(res, 200, { ok: true });
    return true;
  }
  const rr = /^\/admin\/refund-requests\/([^/]+)\/complete$/.exec(url.pathname);
  if (req.method === "POST" && rr) {
    const r = refundRequests.get(decodeURIComponent(rr[1]));
    if (!r) {
      send(res, 404, problem(404), "application/problem+json");
      return true;
    }
    r.status = "DONE";
    const o = orders.get(r.order_id);
    if (o) o.status = "REFUNDED";
    send(res, 200, r);
    return true;
  }
  return false;
}

/** Test control: one unmatched transfer in the admin queue. */
export function seedUnmatched(body) {
  const t = {
    id: nextTx++,
    provider: "SEPAY",
    amount: `${Number(body?.amount ?? 119000)}.00`,
    currency: "VND",
    occurred_at: new Date().toISOString(),
    content: String(body?.content ?? "CK chuyen tien"),
    unmatched_reason: String(body?.reason ?? "NO_CODE"),
    candidate_codes: [],
  };
  unmatched.set(t.id, t);
  return t;
}
