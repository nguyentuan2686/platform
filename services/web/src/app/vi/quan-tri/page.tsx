import type { Metadata } from "next";
import Link from "next/link";
import { formatCount, formatMicroUsd, formatShare, formatVndInt } from "@platform/web-core/adminFormat";
import { BarChart } from "@platform/web-core/ui/BarChart";
import { BarList } from "@platform/web-core/ui/BarList";
import { DataTable } from "@platform/web-core/ui/DataTable";
import { LineChart } from "@platform/web-core/ui/LineChart";
import { StatCard } from "@platform/web-core/ui/StatCard";
import {
  identityStats,
  listAdminOrders,
  paymentStats,
  readingDashboard,
  settle,
  traffic,
  type ReadingDashboard,
} from "@/lib/adminStats";
import { formatDateTimeVn } from "@/lib/format";
import { listRefundRequests, listUnmatched } from "@/lib/payment";
import { topicLabel } from "@/lib/topics";
import { AdminFrame } from "./AdminFrame";
import { ChartError, Chip, OrdersTable, d30, parts } from "./ConsoleParts";
import { requireAdmin } from "./admin";
import { qaKindLabel, qaState, qaStatusLabel, unansweredTotal } from "./consoleLabels";

export const dynamic = "force-dynamic";
export const metadata: Metadata = { title: "Tổng quan · Quản trị", robots: { index: false, follow: false } };

const QA_UNANSWERED = "/vi/quan-tri/hoi-dap?status=unanswered";
const PAYMENTS = "/vi/quan-tri/thanh-toan";

/** The owner's dashboard: KPIs, what needs doing, 30-day charts, the funnel, recent orders and questions. */
export default async function AdminDashboard() {
  const { accountId } = await requireAdmin();
  const [ids, pay, qa, tr, unmatched, refunds, orders] = await Promise.all([
    settle(identityStats(), "admin-identity-stats"),
    settle(paymentStats(), "admin-payment-stats"),
    settle(readingDashboard(accountId), "admin-reading-dashboard"),
    settle(traffic(), "admin-traffic"),
    settle(listUnmatched(), "admin-unmatched"),
    settle(listRefundRequests(), "admin-refunds"),
    settle(listAdminOrders({ page: 1 }), "admin-orders"),
  ]);
  const waiting = qa.ok ? unansweredTotal(qa.data.unanswered) : undefined;
  const payTodo = unmatched.ok && refunds.ok ? unmatched.data.length + refunds.data.length : undefined;

  return (
    <AdminFrame current="home" title="Tổng quan" badges={{ qa: waiting, payments: payTodo }}>
      <p className="adm-sub">Số liệu theo ngày giờ Việt Nam, tính lại mỗi lần mở trang.</p>

      <section className="kpis" aria-label="Chỉ số chính">
        {ids.ok ? (
          <StatCard
            label="Người dùng"
            href="/vi/quan-tri/nguoi-dung"
            value={formatCount(ids.data.accounts.total)}
            caption="tài khoản"
            delta={d30(ids.data.accounts, "tài khoản mới so với 30 ngày trước")}
            parts={parts(ids.data.accounts, (n) => `+${formatCount(n)}`)}
          />
        ) : (
          <StatCard label="Người dùng" error={ids.error} />
        )}
        {pay.ok ? (
          <StatCard
            label="Doanh thu"
            href={PAYMENTS}
            value={formatVndInt(pay.data.revenue_vnd.d30)}
            caption="30 ngày"
            delta={d30(pay.data.revenue_vnd)}
            parts={parts(pay.data.revenue_vnd, formatVndInt, true)}
          />
        ) : (
          <StatCard label="Doanh thu" error={pay.error} />
        )}
        {qa.ok ? (
          <StatCard
            label="Câu hỏi"
            href="/vi/quan-tri/hoi-dap"
            value={formatCount(qa.data.questions.d30)}
            caption="30 ngày"
            delta={d30(qa.data.questions)}
            parts={parts(qa.data.questions, formatCount, true)}
          />
        ) : (
          <StatCard label="Câu hỏi" error={qa.error} />
        )}
        {tr.ok ? (
          <StatCard
            label="Lượt truy cập"
            href="/vi/quan-tri/truy-cap"
            value={formatCount(tr.data.views.d30)}
            caption="lượt xem 30 ngày"
            delta={d30(tr.data.views)}
            parts={[
              { label: "Hôm nay", value: formatCount(tr.data.views.today) },
              { label: "Khách hôm nay", value: formatCount(tr.data.visitors.today) },
            ]}
          />
        ) : (
          <StatCard label="Lượt truy cập" error={tr.error} />
        )}
        {qa.ok ? (
          <StatCard
            label="Chi phí LLM"
            value={formatMicroUsd(qa.data.llm.cost_micro_usd.d30)}
            caption="30 ngày"
            delta={{ ...d30(qa.data.llm.cost_micro_usd), goodWhen: "down" }}
            parts={[
              { label: "Hôm nay", value: formatMicroUsd(qa.data.llm.cost_micro_usd.today) },
              { label: "Lượt gọi 30 ngày", value: formatCount(qa.data.llm.requests.d30) },
            ]}
          />
        ) : (
          <StatCard label="Chi phí LLM" error={qa.error} />
        )}
        {qa.ok ? (
          <StatCard
            label="Chưa trả lời"
            href={QA_UNANSWERED}
            value={formatCount(waiting)}
            caption="câu đang chờ"
            tone={waiting ? "alert" : undefined}
            parts={[
              { label: "Đang chờ", value: formatCount(qa.data.unanswered.pending + qa.data.unanswered.retrying) },
              { label: "Lỗi", value: formatCount(qa.data.unanswered.failed) },
              { label: "Chờ hoàn lượt", value: formatCount(qa.data.unanswered.refund_pending) },
            ]}
          />
        ) : (
          <StatCard label="Chưa trả lời" error={qa.error} />
        )}
      </section>

      <div className="adm-grid">
        <section className="adm-card" aria-labelledby="todo-h">
          <h2 id="todo-h" className="adm-h2">
            Cần xử lý
          </h2>
          <Todo qa={qa.ok ? qa.data : null} unmatched={unmatched.ok ? unmatched.data.length : null} refunds={refunds.ok ? refunds.data.length : null} pending={pay.ok ? pay.data.pending_orders : null} />
        </section>
        <section className="adm-card" aria-labelledby="funnel-h">
          <h2 id="funnel-h" className="adm-h2">
            Phễu 30 ngày <span className="adm-note">lập lá số đếm từ 11/12/2026</span>
          </h2>
          {ids.ok && qa.ok && pay.ok ? (
            <BarList
              label="Phễu 30 ngày"
              tone="red"
              rows={[
                { label: "Khách mới", value: ids.data.guests.d30 },
                { label: "Lập lá số", value: qa.data.features.chart.d30, note: formatShare(qa.data.features.chart.d30, ids.data.guests.d30) },
                { label: "Hỏi thầy", value: qa.data.questions.d30, note: formatShare(qa.data.questions.d30, ids.data.guests.d30) },
                { label: "Đơn đã trả", value: pay.data.paid_orders.d30, note: formatShare(pay.data.paid_orders.d30, ids.data.guests.d30) },
              ]}
            />
          ) : (
            <p className="adm-error">Không tải được</p>
          )}
        </section>

        <section className="adm-card">
          {pay.ok ? (
            <BarChart title="Doanh thu 30 ngày" points={pay.data.series.revenue_vnd} format={formatVndInt} total={formatVndInt(pay.data.revenue_vnd.d30)} />
          ) : (
            <ChartError title="Doanh thu 30 ngày" />
          )}
        </section>
        <section className="adm-card">
          {ids.ok ? (
            <LineChart
              title="Người dùng mới"
              series={[
                { name: "Tài khoản mới", tone: "gold", points: ids.data.series.accounts },
                { name: "Lượt đăng nhập", tone: "jade", points: ids.data.series.sign_ins },
              ]}
            />
          ) : (
            <ChartError title="Người dùng mới" />
          )}
        </section>
        <section className="adm-card">
          {qa.ok ? (
            <LineChart
              title="Câu hỏi và trả lời"
              series={[
                { name: "Câu hỏi", tone: "gold", points: qa.data.series.questions },
                { name: "Đã trả lời", tone: "jade", points: qa.data.series.answered },
                { name: "Chưa trả lời", tone: "red", points: qa.data.series.unanswered },
              ]}
            />
          ) : (
            <ChartError title="Câu hỏi và trả lời" />
          )}
        </section>
        <section className="adm-card">
          {tr.ok ? (
            <LineChart
              title="Lượt xem và khách"
              series={[
                { name: "Lượt xem", tone: "gold", points: tr.data.series.views },
                { name: "Khách", tone: "paper", points: tr.data.series.visitors },
              ]}
            />
          ) : (
            <ChartError title="Lượt xem và khách" />
          )}
        </section>

        <section className="adm-card adm-span" aria-labelledby="orders-h">
          <h2 id="orders-h" className="adm-h2">
            Đơn gần nhất <Link href={PAYMENTS}>Tất cả đơn</Link>
          </h2>
          {orders.ok ? <OrdersTable caption="Đơn gần nhất" orders={orders.data.items.slice(0, 6)} /> : <p className="adm-error">{orders.error}</p>}
        </section>
        <section className="adm-card" aria-labelledby="recent-qa-h">
          <h2 id="recent-qa-h" className="adm-h2">
            Câu hỏi gần nhất <Link href="/vi/quan-tri/hoi-dap">Xem danh sách</Link>
          </h2>
          {qa.ok ? <RecentQuestions recent={qa.data.recent} /> : <p className="adm-error">{qa.error}</p>}
        </section>

        <section className="adm-card" aria-labelledby="features-h">
          <h2 id="features-h" className="adm-h2">
            Tính năng được dùng <span className="adm-note">30 ngày, đếm từ 11/12/2026</span>
          </h2>
          {qa.ok ? (
            <BarList
              label="Tính năng được dùng 30 ngày"
              rows={[
                { label: "Lập lá số", value: qa.data.features.chart.d30 },
                { label: "Xem hôm nay", value: qa.data.features.today.d30 },
                { label: "Xem số", value: qa.data.features.number_check.d30 },
                { label: "Vận năm", value: qa.data.features.year.d30 },
              ]}
            />
          ) : (
            <p className="adm-error">{qa.error}</p>
          )}
        </section>
      </div>
    </AdminFrame>
  );
}

function Todo({ qa, unmatched, refunds, pending }: { qa: ReadingDashboard | null; unmatched: number | null; refunds: number | null; pending: number | null }) {
  const rows: { n: number | null; title: string; hint: string; href: string; hot: boolean }[] = [
    {
      n: qa ? unansweredTotal(qa.unanswered) : null,
      title: "Câu hỏi chưa trả lời",
      hint: qa ? `${formatCount(qa.unanswered.failed)} lỗi, ${formatCount(qa.unanswered.refund_pending)} chờ hoàn lượt` : "Không tải được",
      href: QA_UNANSWERED,
      hot: true,
    },
    { n: unmatched, title: "Giao dịch chưa khớp", hint: "Chuyển khoản chưa gán được vào đơn", href: PAYMENTS, hot: true },
    { n: refunds, title: "Yêu cầu hoàn tiền", hint: "Cần chuyển trả cho khách", href: PAYMENTS, hot: true },
    { n: pending, title: "Đơn chờ thanh toán", hint: "Chưa hết hạn, khách có thể còn đang chuyển", href: PAYMENTS, hot: false },
  ];
  const open = rows.filter((r) => r.n === null || r.n > 0);
  if (open.length === 0) return <p className="todo-ok">Không có việc nào đang chờ.</p>;
  return (
    <ul className="todo">
      {open.map((r) => (
        <li key={r.title} data-hot={r.hot && (r.n ?? 0) > 0 ? "true" : undefined}>
          <span className="todo-n">{r.n === null ? "?" : formatCount(r.n)}</span>
          <span className="todo-text">
            <b>{r.title}</b>
            <span>{r.n === null ? "Không tải được" : r.hint}</span>
          </span>
          <Link href={r.href} aria-label={`Xử lý: ${r.title}`}>
            Xử lý
          </Link>
        </li>
      ))}
    </ul>
  );
}

function RecentQuestions({ recent }: { recent: ReadingDashboard["recent"] }) {
  return (
    <DataTable
      caption="Câu hỏi gần nhất"
      hideCaption
      rowKey={(r) => r.id}
      rows={recent}
      empty="Chưa có câu hỏi nào."
      columns={[
        { key: "topic", label: "Chủ đề", render: (r) => <Link href={`/vi/quan-tri/hoi-dap/${r.id}`}>{topicLabel(r.topic) || r.topic}</Link> },
        { key: "kind", label: "Loại", render: (r) => qaKindLabel(r.kind) },
        { key: "status", label: "Trạng thái", render: (r) => <Chip state={qaState(r.status)}>{qaStatusLabel(r.status)}</Chip> },
        { key: "at", label: "Lúc hỏi", render: (r) => formatDateTimeVn(r.created_at) },
      ]}
    />
  );
}
