import { describe, expect, it } from "vitest";
import { HOME_FAQ } from "@/lib/homeFaq";

const text = HOME_FAQ.map((f) => `${f.q} ${f.a}`).join(" ").toLowerCase();

describe("HOME_FAQ", () => {
  it("answers the common questions in a few short items", () => {
    expect(HOME_FAQ.length).toBeGreaterThanOrEqual(5);
    expect(HOME_FAQ.length).toBeLessThanOrEqual(8);
    for (const f of HOME_FAQ) {
      expect(f.q.endsWith("?")).toBe(true);
      expect(f.a.length).toBeLessThanOrEqual(320);
    }
  });

  it("uses the phrases people search, with and without diacritics", () => {
    for (const phrase of ["xem tử vi online", "lập lá số tử vi", "xem tu vi online", "lap la so tu vi"]) {
      expect(text).toContain(phrase);
    }
  });

  it("names the family passes and their terms", () => {
    expect(text).toContain("gói gia đình");
    expect(text).toContain("2 người thân");
    expect(text).toContain("6 câu trong 30 ngày");
  });

  it("promises nothing the reading cannot keep", () => {
    expect(text).not.toMatch(/chắc chắn|đảm bảo|100%|chính xác tuyệt đối/);
  });
});
