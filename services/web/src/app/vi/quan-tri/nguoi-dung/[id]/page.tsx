import type { Metadata } from "next";
import { notFound } from "next/navigation";
import { formatCount } from "@platform/web-core/adminFormat";
import { DataTable } from "@platform/web-core/ui/DataTable";
import { accountDetail, listAdminOrders, settle, type AccountDetail } from "@/lib/adminStats";
import { logRefusalOrThrow } from "@/lib/degrade";
import { formatDateTimeVn } from "@/lib/format";
import { UpstreamProblem } from "@/lib/http";
import { PASS_NAME } from "@/lib/pass";
import { ledgerReasonLabel } from "@/lib/products";
import { topicLabel } from "@/lib/topics";
import { AdminFrame } from "../../AdminFrame";
import { OrdersTable } from "../../ConsoleParts";
import { requireAdmin } from "../../admin";
import { methodLabel, who } from "../../consoleLabels";

export const dynamic = "force-dynamic";
export const metadata: Metadata = { title: "Tài khoản · Quản trị", robots: { index: false, follow: false } };

const ID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const REASONS = ["signup_bonus", "purchase", "consume", "refund", "reversal"];
const PASS: Record<string, string> = PASS_NAME;

async function load(id: string): Promise<AccountDetail | { error: string }> {
  try {
    return await accountDetail(id);
  } catch (e) {
    if (e instanceof UpstreamProblem && e.status === 404) notFound();
    logRefusalOrThrow(e, "admin-account");
    return { error: "Không tải được tài khoản." };
  }
}

/** One account, read-only: login methods, balance and ledger, passes, orders. No editing from here. */
export default async function AdminUserPage({ params }: { params: Promise<{ id: string }> }) {
  await requireAdmin();
  const { id } = await params;
  if (!ID.test(id)) notFound();
  const [a, orders] = await Promise.all([load(id), settle(listAdminOrders({ accountId: id, page: 1 }), "admin-account-orders")]);
  const back = [{ label: "‹ Danh sách người dùng", href: "/vi/quan-tri/nguoi-dung" }];

  if ("error" in a) {
    return (
      <AdminFrame current="users" title="Tài khoản" extra={back}>
        <p className="adm-error" role="alert">
          {a.error}
        </p>
      </AdminFrame>
    );
  }
  return (
    <AdminFrame current="users" title={who(a)} extra={back}>
      <div className="adm-grid">
        <section className="adm-card" aria-labelledby="acc-h">
          <h2 id="acc-h" className="adm-h2">
            Thông tin
          </h2>
          <dl className="adm-kv">
            <dt>Mã tài khoản</dt>
            <dd>{a.id}</dd>
            <dt>Email</dt>
            <dd>{a.email ?? "—"}</dd>
            <dt>Tên đăng nhập</dt>
            <dd>{a.username ?? "—"}</dd>
            <dt>Tên hiển thị</dt>
            <dd>{a.display_name ?? "—"}</dd>
            <dt>Đăng nhập bằng</dt>
            <dd>{a.methods.length ? a.methods.map(methodLabel).join(", ") : "—"}</dd>
            <dt>Tạo lúc</dt>
            <dd>{formatDateTimeVn(a.created_at)}</dd>
            <dt>Đăng nhập gần nhất</dt>
            <dd>{a.last_sign_in_at ? formatDateTimeVn(a.last_sign_in_at) : "—"}</dd>
            <dt>Lượt hỏi còn</dt>
            <dd>{formatCount(a.balance)}</dd>
            <dt>Lá số đã lưu</dt>
            <dd>{formatCount(a.profiles)}</dd>
            <dt>Link chia sẻ</dt>
            <dd>{formatCount(a.shares)}</dd>
          </dl>
        </section>
        <section className="adm-card" aria-labelledby="pass-h">
          <h2 id="pass-h" className="adm-h2">
            Thẻ
          </h2>
          <DataTable
            caption="Thẻ của tài khoản"
            hideCaption
            rowKey={(p) => `${p.kind}-${p.starts_at}`}
            rows={a.passes}
            empty="Chưa mua thẻ nào."
            columns={[
              { key: "k", label: "Thẻ", render: (p) => PASS[p.kind] ?? p.kind },
              { key: "s", label: "Từ", render: (p) => formatDateTimeVn(p.starts_at) },
              { key: "e", label: "Đến", render: (p) => formatDateTimeVn(p.ends_at) },
              { key: "q", label: "Lượt kèm", align: "end", render: (p) => (p.questions_included === null ? "Không giới hạn" : formatCount(p.questions_included)) },
            ]}
          />
        </section>
        <section className="adm-card" aria-labelledby="ledger-h">
          <h2 id="ledger-h" className="adm-h2">
            Sổ lượt hỏi <span className="adm-note">50 dòng gần nhất</span>
          </h2>
          <DataTable
            caption="Sổ lượt hỏi"
            hideCaption
            rowKey={(r) => `${r.created_at}-${r.reason}-${r.delta}`}
            rows={a.ledger}
            empty="Chưa có thay đổi nào."
            columns={[
              { key: "at", label: "Lúc", render: (r) => formatDateTimeVn(r.created_at) },
              { key: "d", label: "Thay đổi", align: "end", render: (r) => `${r.delta > 0 ? "+" : ""}${formatCount(r.delta)}` },
              {
                key: "r",
                label: "Lý do",
                render: (r) => (REASONS.includes(r.reason) ? ledgerReasonLabel(r.reason as Parameters<typeof ledgerReasonLabel>[0]) : r.reason),
              },
              { key: "t", label: "Chủ đề", render: (r) => (r.topic ? topicLabel(r.topic) || r.topic : "—") },
            ]}
          />
        </section>
        <section className="adm-card" aria-labelledby="acc-orders-h">
          <h2 id="acc-orders-h" className="adm-h2">
            Đơn hàng
          </h2>
          {orders.ok ? <OrdersTable caption="Đơn hàng của tài khoản" orders={orders.data.items} /> : <p className="adm-error">{orders.error}</p>}
        </section>
      </div>
    </AdminFrame>
  );
}
