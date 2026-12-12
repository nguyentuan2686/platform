import type { AdminKind, AdminSource, Rating } from "@/lib/qaAdmin";

/** Vietnamese labels of the admin Q&A review (owner-facing). */
export const SOURCE_LABEL: Record<AdminSource, string> = {
  llm: "Mô hình AI",
  extractive: "Kho kiến thức",
  facts: "Chỉ dữ kiện lá số",
  refused: "Từ chối",
  failed: "Lỗi",
  pending: "Đang chờ",
};

export const KIND_LABEL: Record<AdminKind, string> = {
  free: "Miễn phí",
  paid: "Trả phí",
  admin: "Admin hỏi",
};

export const RATING_LABEL: Record<Rating, string> = { good: "Tốt", bad: "Kém" };

const STATUS_LABEL: Record<string, string> = {
  PENDING: "Đang chờ",
  ANSWERED: "Đã trả lời",
  RETRYING: "Đang thử lại",
  REFUND_PENDING: "Chờ hoàn lượt",
  REFUNDED: "Đã hoàn lượt",
  REFUSED: "Từ chối",
  FAILED: "Lỗi",
};

export function statusLabel(status: string): string {
  return STATUS_LABEL[status] ?? status;
}

/** "1,2 giây" (one decimal), or "—" when there is no figure. */
export function seconds(ms: number | null): string {
  if (ms === null) return "—";
  return `${(ms / 1000).toLocaleString("vi-VN", { maximumFractionDigits: 1 })} giây`;
}

/** "12%" (whole percent). */
export function percent(rate: number): string {
  return `${Math.round(rate * 100)}%`;
}

/** Seconds between two ISO times ("—" when either is missing). */
export function took(from: string, to: string | null): string {
  if (!to) return "—";
  return seconds(Date.parse(to) - Date.parse(from));
}
