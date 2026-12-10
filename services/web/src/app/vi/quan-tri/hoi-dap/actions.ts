"use server";

import { revalidatePath } from "next/cache";
import { logRefusalOrThrow } from "@/lib/degrade";
import { saveAdminQaReview, type Rating } from "@/lib/qaAdmin";
import { UpstreamProblem, UpstreamValidation } from "@/lib/upstream";
import { requireAdmin } from "../admin";

/**
 * The review form's state: the saved (or, after an error, the typed) rating and note, so the form shows them again
 * after React 19 resets it; `n` changes on every answer and is the form's key. Never carries the token or upstream
 * detail.
 */
export type ReviewState = { rating: Rating | null; note: string; n: number; ok?: string; error?: string };

const ID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const MAX_NOTE = 1000;

/** "Tốt" / "Kém" with the note: stored in reading-tuvi (qa_review), deleted with the chat. */
export async function reviewAction(prev: ReviewState, fd: FormData): Promise<ReviewState> {
  const { accountId } = await requireAdmin();
  const id = fd.get("id");
  const rawRating = fd.get("rating");
  const rawNote = fd.get("note");
  const note = typeof rawNote === "string" ? rawNote.trim() : "";
  const n = prev.n + 1;
  const typed = { rating: prev.rating, note, n };
  if (typeof id !== "string" || !ID.test(id)) return { ...typed, error: "Cuộc hỏi đáp không hợp lệ." };
  if (rawRating !== "good" && rawRating !== "bad") return { ...typed, error: "Chọn Tốt hoặc Kém." };
  if (note.length > MAX_NOTE) return { ...typed, error: `Ghi chú tối đa ${MAX_NOTE} ký tự.` };
  try {
    const saved = await saveAdminQaReview(accountId, id, rawRating, note || null);
    revalidatePath("/vi/quan-tri/hoi-dap");
    revalidatePath(`/vi/quan-tri/hoi-dap/${id}`);
    return { rating: saved.rating, note: saved.note ?? "", n, ok: "Đã lưu đánh giá." };
  } catch (e) {
    if (e instanceof UpstreamProblem && e.status === 404) return { ...typed, error: "Không thấy cuộc hỏi đáp (có thể đã bị xóa)." };
    logRefusalOrThrow(e, "admin-qa-review");
    if (e instanceof UpstreamProblem && e.status === 401) return { ...typed, error: "reading-tuvi từ chối admin token." };
    if (e instanceof UpstreamValidation) return { ...typed, error: "Đánh giá không hợp lệ." };
    return { ...typed, error: "reading-tuvi chưa trả lời, thử lại sau." };
  }
}
