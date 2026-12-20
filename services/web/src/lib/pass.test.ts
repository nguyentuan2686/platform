import { describe, expect, it } from "vitest";
import { activePass, canPayFor, passEnds, passLabel, passPays, payWith } from "@/lib/pass";

const NOW = Date.parse("2026-12-13T05:00:00Z");
const month = (questions_left: number | null, ends_at = "2027-01-12T05:00:00Z") => ({ kind: "MONTH" as const, ends_at, questions_left });

describe("pass", () => {
  it("a running pass with questions pays; an ended or used-up one does not", () => {
    expect(passPays({ pass: month(2) }, NOW)).toBe(true);
    expect(passPays({ pass: month(null) }, NOW)).toBe(true);
    expect(passPays({ pass: month(0) }, NOW)).toBe(false);
    expect(passPays({ pass: month(2, "2026-12-01T00:00:00Z") }, NOW)).toBe(false);
    expect(activePass({ pass: month(2, "2026-12-01T00:00:00Z") }, NOW)).toBeNull();
    expect(passPays({ pass: null }, NOW)).toBe(false);
  });

  it("an admin, a credit or a pass with questions can pay", () => {
    expect(canPayFor({ admin: true, credits: 0, pass: null }, NOW)).toBe(true);
    expect(canPayFor({ credits: 1, pass: null }, NOW)).toBe(true);
    expect(canPayFor({ credits: 0, pass: month(1) }, NOW)).toBe(true);
    expect(canPayFor({ credits: 0, pass: month(0) }, NOW)).toBe(false);
    expect(canPayFor({ credits: 0, pass: null }, NOW)).toBe(false);
  });

  it("labels the questions left, and the end date in Vietnam time", () => {
    expect(passLabel(month(2))).toBe("Thẻ tháng · còn 2 câu");
    expect(passLabel(month(0))).toBe("Thẻ tháng · còn 0 câu");
    expect(passLabel({ kind: "YEAR", ends_at: "2027-12-13T05:00:00Z", questions_left: null })).toBe("Thẻ năm");
    // 17:30 UTC on the 11th is already the 12th in Vietnam
    expect(passEnds(month(2, "2027-01-11T17:30:00Z"))).toBe("đến 12/01");
  });

  it("a family pass reads and pays like any running pass", () => {
    const familyYear = { kind: "FAMILY_YEAR" as const, ends_at: "2027-12-13T05:00:00Z", questions_left: null };
    const familyMonth = { kind: "FAMILY_MONTH" as const, ends_at: "2027-01-12T05:00:00Z", questions_left: 6 };
    expect(activePass({ pass: familyYear }, NOW)).toEqual(familyYear);
    expect(passPays({ pass: familyYear }, NOW)).toBe(true);
    expect(canPayFor({ credits: 0, pass: familyYear }, NOW)).toBe(true);
    expect(passLabel(familyYear)).toBe("Gia đình năm");
    expect(passLabel(familyMonth)).toBe("Gia đình tháng · còn 6 câu");
    expect(payWith({ pass: familyYear, credits: 0 }, NOW).label).toBe("Dùng gói Gia đình năm");
    expect(payWith({ pass: familyMonth, credits: 0 }, NOW).label).toBe("Dùng gói Gia đình tháng");
    expect(payWith({ pass: { ...familyMonth, questions_left: 0 }, credits: 2 }, NOW).warning).toBe(
      "Gia đình tháng đã hết câu hỏi của kỳ này, câu tiếp theo sẽ dùng 1 lượt.",
    );
  });

  it("the ask button names what pays, and warns before a credit replaces a used-up pass", () => {
    expect(payWith({ pass: month(1), credits: 3 }, NOW)).toEqual({ label: "Dùng thẻ tháng", warning: null });
    expect(payWith({ pass: { kind: "YEAR", ends_at: "2027-12-13T05:00:00Z", questions_left: null }, credits: 0 }, NOW).label).toBe("Dùng thẻ năm");
    expect(payWith({ pass: month(0), credits: 3 }, NOW)).toEqual({
      label: "Dùng 1 lượt để hỏi",
      warning: "Thẻ tháng đã hết câu hỏi của kỳ này, câu tiếp theo sẽ dùng 1 lượt.",
    });
    expect(payWith({ pass: null, credits: 3 }, NOW)).toEqual({ label: "Dùng 1 lượt để hỏi", warning: null });
    expect(payWith({ pass: month(2, "2026-12-01T00:00:00Z"), credits: 3 }, NOW).warning).toBeNull();
  });
});
