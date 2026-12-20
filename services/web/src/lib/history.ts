// /vi/lich-su: how a listed reading reads (client-safe, no server imports).
import type { QaReadingSummary } from "@/lib/qa";

/** A question Lão Thiên Cơ declined: `refused` when the service says so, else its status. */
export const isRefused = (r: QaReadingSummary): boolean => r.refused === true || r.status === "REFUSED";

/**
 * Whether the thread can still take a follow-up: answered, some left, and (a free chat) a free
 * question left today. A thread that cannot continue does not say "Còn N câu nối tiếp" (FB8).
 */
export function canContinue(r: QaReadingSummary, freeLeft: number): boolean {
  return r.status === "ANSWERED" && r.follow_ups_left > 0 && (r.kind === "PAID" || freeLeft > 0);
}
