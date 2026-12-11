"use server";

import { revalidatePath } from "next/cache";
import { assignUnmatched, completeRefundRequest, resolveUnmatched, type Resolution } from "@/lib/payment";
import { unmatchedReasonLabel } from "@/lib/products";
import { logRefusalOrThrow } from "@/lib/degrade";
import { UpstreamProblem } from "@/lib/upstream";
import { requireAdmin } from "./admin";

/** Never carries the admin token or upstream detail: labels only. */
export type AdminState = { ok: string; error?: never } | { error: string; ok?: never } | null;

/** The queue lives on the payments page; the dashboard shows its counts. */
const PAGES = ["/vi/quan-tri/thanh-toan", "/vi/quan-tri"];
const refresh = () => PAGES.forEach((p) => revalidatePath(p));
const RESOLUTIONS: readonly Resolution[] = ["REFUNDED_MANUALLY", "IGNORED"];

function txId(fd: FormData): number | null {
  const raw = fd.get("id");
  return typeof raw === "string" && /^[1-9]\d{0,17}$/.test(raw) ? Number(raw) : null;
}

/** 404 (an id the operator typed) is expected; anything else is logged (never the token), then shown. */
function upstreamMessage(e: unknown, part: string): AdminState {
  if (e instanceof UpstreamProblem && e.status === 404) return { error: "Không thấy giao dịch" };
  logRefusalOrThrow(e, part);
  if (e instanceof UpstreamProblem && e.status === 401) return { error: "payment-svc từ chối admin token." };
  return { error: "payment-svc chưa trả lời, thử lại sau." };
}

/** "Gán đơn": pays a PENDING order with an unmatched transfer. */
export async function assignAction(_prev: AdminState, fd: FormData): Promise<AdminState> {
  await requireAdmin();
  const id = txId(fd);
  const raw = fd.get("order_code");
  const code = typeof raw === "string" ? raw.trim().toUpperCase() : "";
  if (id === null) return { error: "Giao dịch không hợp lệ." };
  if (!/^[A-Z0-9]{4,32}$/.test(code)) return { error: "Mã đơn không hợp lệ." };
  try {
    await assignUnmatched(id, code);
  } catch (e) {
    if (e instanceof UpstreamProblem && e.status === 404) return { error: "Không thấy đơn" };
    if (e instanceof UpstreamProblem && e.status === 409) return { error: unmatchedReasonLabel(e.reason) };
    return upstreamMessage(e, "admin-assign");
  }
  refresh();
  return { ok: `Đã gán giao dịch #${id} cho đơn ${code}.` };
}

/** "Đóng": the transfer was dealt with outside the system. */
export async function resolveAction(_prev: AdminState, fd: FormData): Promise<AdminState> {
  await requireAdmin();
  const id = txId(fd);
  const resolution = fd.get("resolution");
  const rawNote = fd.get("note");
  const note = typeof rawNote === "string" && rawNote.trim() ? rawNote.trim().slice(0, 500) : undefined;
  if (id === null) return { error: "Giao dịch không hợp lệ." };
  if (!RESOLUTIONS.includes(resolution as Resolution)) return { error: "Chọn cách đóng." };
  try {
    await resolveUnmatched(id, resolution as Resolution, note);
  } catch (e) {
    return upstreamMessage(e, "admin-resolve");
  }
  refresh();
  return { ok: `Đã đóng giao dịch #${id}.` };
}

/** "Đã chuyển trả": the operator sent the money back; the order becomes REFUNDED. */
export async function completeRefundAction(_prev: AdminState, fd: FormData): Promise<AdminState> {
  await requireAdmin();
  const id = fd.get("id");
  if (typeof id !== "string" || !/^[0-9a-zA-Z-]{1,64}$/.test(id)) return { error: "Yêu cầu không hợp lệ." };
  try {
    await completeRefundRequest(id);
  } catch (e) {
    return upstreamMessage(e, "admin-refund-complete");
  }
  refresh();
  return { ok: "Đã ghi nhận chuyển trả." };
}
