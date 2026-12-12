import type { Metadata } from "next";
import Link from "next/link";
import { formatCount, formatVndInt } from "@platform/web-core/adminFormat";
import { BarChart } from "@platform/web-core/ui/BarChart";
import { DataTable } from "@platform/web-core/ui/DataTable";
import { StatCard } from "@platform/web-core/ui/StatCard";
import { listAdminOrders, paymentStats, settle } from "@/lib/adminStats";
import { formatDateTimeVn, formatVnd } from "@/lib/format";
import { listRefundRequests, listUnmatched } from "@/lib/payment";
import { unmatchedReasonLabel } from "@/lib/products";
import { AdminFrame } from "../AdminFrame";
import { AssignForm, CompleteRefundForm, ResolveForm } from "../AdminForms";
import { ChartError, OrdersTable, d30, parts } from "../ConsoleParts";
import { requireAdmin } from "../admin";
import { productLabel } from "../consoleLabels";

export const dynamic = "force-dynamic";
export const metadata: Metadata = { title: "Thanh toán · Quản trị", robots: { index: false, follow: false } };

const PAGE = "/vi/quan-tri/thanh-toan";
type Search = Promise<Record<string, string | string[] | undefined>>;

function pageOf(v: string | string[] | undefined): number {
  const n = Number(typeof v === "string" ? v : "");
  return Number.isInteger(n) && n > 1 && n < 10_000 ? n : 1;
}

/** Revenue, the operator queues (unmatched transfers, refund requests) with their actions, and every order. */
export default async function AdminPaymentsPage({ searchParams }: { searchParams: Search }) {
  await requireAdmin();
  const page = pageOf((await searchParams).page);
  const [stats, unmatched, refunds, orders] = await Promise.all([
    settle(paymentStats(), "admin-payment-stats"),
    settle(listUnmatched(), "admin-unmatched"),
    settle(listRefundRequests(), "admin-refunds"),
    settle(listAdminOrders({ page }), "admin-orders"),
  ]);
  const todo = unmatched.ok && refunds.ok ? unmatched.data.length + refunds.data.length : undefined;

  return (
    <AdminFrame current="payments" title="Thanh toán" badges={{ payments: todo }}>
      <section className="kpis" aria-label="Chỉ số thanh toán">
        {stats.ok ? (
          <>
            <StatCard
              label="Doanh thu"
              value={formatVndInt(stats.data.revenue_vnd.d30)}
              caption="30 ngày"
              delta={d30(stats.data.revenue_vnd)}
              parts={parts(stats.data.revenue_vnd, formatVndInt, true)}
            />
            <StatCard
              label="Đơn đã trả"
              value={formatCount(stats.data.paid_orders.d30)}
              caption="30 ngày"
              delta={d30(stats.data.paid_orders)}
              parts={parts(stats.data.paid_orders, formatCount, true)}
            />
            <StatCard
              label="Đơn đang chờ"
              value={formatCount(stats.data.pending_orders)}
              caption="chưa hết hạn"
              parts={[{ label: "Quá hạn 30 ngày", value: formatCount(stats.data.expired_orders_d30) }]}
            />
            <StatCard
              label="Hoàn tiền"
              value={formatCount(stats.data.refunds.d30)}
              caption="30 ngày"
              delta={{ ...d30(stats.data.refunds), goodWhen: "down" }}
              parts={parts(stats.data.refunds, formatCount, true)}
            />
          </>
        ) : (
          <StatCard label="Doanh thu" error={stats.error} />
        )}
      </section>

      <div className="adm-grid">
        <section className="adm-card">
          {stats.ok ? (
            <BarChart title="Doanh thu 30 ngày" points={stats.data.series.revenue_vnd} format={formatVndInt} total={formatVndInt(stats.data.revenue_vnd.d30)} />
          ) : (
            <ChartError title="Doanh thu 30 ngày" />
          )}
        </section>
        <section className="adm-card" aria-labelledby="by-product-h">
          <h2 id="by-product-h" className="adm-h2">
            Theo gói <span className="adm-note">30 ngày</span>
          </h2>
          {stats.ok ? (
            <DataTable
              caption="Doanh thu theo gói, 30 ngày"
              hideCaption
              rowKey={(r) => r.product_code}
              rows={stats.data.by_product_d30}
              empty="Chưa có đơn nào được trả trong 30 ngày."
              columns={[
                { key: "p", label: "Gói", render: (r) => productLabel(r.product_code) },
                { key: "n", label: "Đơn", align: "end", render: (r) => formatCount(r.orders) },
                { key: "v", label: "Doanh thu", align: "end", render: (r) => formatVndInt(r.revenue_vnd) },
              ]}
            />
          ) : (
            <p className="adm-error">{stats.error}</p>
          )}
        </section>

        <section className="adm-card" aria-labelledby="unmatched-h">
          <h2 id="unmatched-h" className="adm-h2">
            Chưa khớp
          </h2>
          {!unmatched.ok ? (
            <p className="adm-error">{unmatched.error}</p>
          ) : unmatched.data.length === 0 ? (
            <p className="adm-empty">Không có giao dịch chưa khớp.</p>
          ) : (
            <ul className="admin-list">
              {unmatched.data.map((t) => (
                <li key={t.id} className="admin-item">
                  <p className="t">
                    #{t.id} · {formatVnd(t.amount)} · {formatDateTimeVn(t.occurred_at)} · <b>{unmatchedReasonLabel(t.unmatched_reason)}</b>
                  </p>
                  {t.candidate_codes.length > 0 && <p className="s">Mã: {t.candidate_codes.join(", ")}</p>}
                  {t.content && <p className="s admin-content">{t.content}</p>}
                  <AssignForm id={t.id} />
                  <ResolveForm id={t.id} />
                </li>
              ))}
            </ul>
          )}
        </section>
        <section className="adm-card" aria-labelledby="refunds-h">
          <h2 id="refunds-h" className="adm-h2">
            Yêu cầu hoàn tiền
          </h2>
          {!refunds.ok ? (
            <p className="adm-error">{refunds.error}</p>
          ) : refunds.data.length === 0 ? (
            <p className="adm-empty">Không có yêu cầu đang mở.</p>
          ) : (
            <ul className="admin-list">
              {refunds.data.map((r) => (
                <li key={r.id} className="admin-item">
                  <p className="t">
                    {formatVnd(r.amount)} · {formatDateTimeVn(r.created_at)} · đơn {r.order_id}
                  </p>
                  <CompleteRefundForm id={r.id} />
                </li>
              ))}
            </ul>
          )}
        </section>

        <section className="adm-card adm-span" aria-labelledby="orders-h">
          <h2 id="orders-h" className="adm-h2">
            Đơn hàng <span className="adm-note">mới nhất trước, 20 đơn một trang</span>
          </h2>
          {orders.ok ? (
            <>
              <OrdersTable caption="Đơn hàng" orders={orders.data.items} />
              <p className="adm-pager">
                {page > 1 ? <Link href={page === 2 ? PAGE : `${PAGE}?page=${page - 1}`}>‹ Trang trước</Link> : <span />}
                {orders.data.has_more && <Link href={`${PAGE}?page=${page + 1}`}>Trang sau ›</Link>}
              </p>
            </>
          ) : (
            <p className="adm-error">{orders.error}</p>
          )}
        </section>
      </div>
    </AdminFrame>
  );
}
