import { formatCount, type StatWindow } from "@platform/web-core/adminFormat";
import { DataTable } from "@platform/web-core/ui/DataTable";
import type { AdminOrder } from "@/lib/adminStats";
import { formatDateTimeVn, formatVnd } from "@/lib/format";
import { orderState, orderStatusLabel, productLabel, type ChipState } from "./consoleLabels";

// Small pieces shared by the admin console's pages.

/** "Hôm nay", "7 ngày", then "Tổng" (when `total`) or "30 ngày" of a window, formatted. */
export function parts(w: StatWindow, fmt: (n: number) => string = formatCount, total = false) {
  return [
    { label: "Hôm nay", value: fmt(w.today) },
    { label: "7 ngày", value: fmt(w.d7) },
    total ? { label: "Tổng", value: fmt(w.total ?? 0) } : { label: "30 ngày", value: fmt(w.d30) },
  ];
}

/** The last 30 days against the 30 before. */
export const d30 = (w: StatWindow, label = "so với 30 ngày trước") => ({ current: w.d30, previous: w.prev_d30, label });

export function Chip({ state, children }: { state?: ChipState; children: string }) {
  return (
    <span className="chip" data-state={state}>
      {children}
    </span>
  );
}

/** A chart slot whose upstream did not answer. */
export function ChartError({ title }: { title: string }) {
  return (
    <>
      <p className="chart-title">{title}</p>
      <p className="adm-error">Không tải được</p>
    </>
  );
}

export function OrdersTable({ orders, caption }: { orders: readonly AdminOrder[]; caption: string }) {
  return (
    <DataTable
      caption={caption}
      hideCaption
      rowKey={(o) => o.id}
      rows={orders}
      empty="Chưa có đơn nào."
      columns={[
        { key: "code", label: "Mã đơn", render: (o) => o.code },
        { key: "product", label: "Gói", render: (o) => productLabel(o.product_code) },
        { key: "amount", label: "Số tiền", align: "end", render: (o) => (o.currency === "VND" ? formatVnd(o.amount) : `${o.amount} ${o.currency}`) },
        { key: "status", label: "Trạng thái", render: (o) => <Chip state={orderState(o.status)}>{orderStatusLabel(o.status)}</Chip> },
        { key: "created", label: "Lúc tạo", render: (o) => formatDateTimeVn(o.created_at) },
        { key: "paid", label: "Lúc trả", render: (o) => (o.paid_at ? formatDateTimeVn(o.paid_at) : "—") },
      ]}
    />
  );
}
