import { describe, expect, it } from "vitest";
import { canContinue, isRefused } from "@/lib/history";
import type { QaReadingSummary } from "@/lib/qa";

const row = (p: Partial<QaReadingSummary>): QaReadingSummary => ({
  reading_id: "r",
  kind: "PAID",
  topic: "SuNghiep",
  status: "ANSWERED",
  created_at: "2026-12-13T03:00:00Z",
  follow_ups_left: 2,
  ...p,
});

describe("history rows", () => {
  it("a refused reading is told by the service's flag, else by its status", () => {
    expect(isRefused(row({ refused: true }))).toBe(true);
    expect(isRefused(row({ status: "REFUSED" }))).toBe(true);
    expect(isRefused(row({}))).toBe(false);
  });

  it("only a thread that can take a follow-up offers one", () => {
    expect(canContinue(row({}), 0)).toBe(true);
    expect(canContinue(row({ kind: "FREE" }), 1)).toBe(true);
    expect(canContinue(row({ kind: "FREE" }), 0)).toBe(false); // a free chat with no free question left today
    expect(canContinue(row({ follow_ups_left: 0 }), 3)).toBe(false);
    expect(canContinue(row({ status: "RETRYING" }), 3)).toBe(false);
  });
});
