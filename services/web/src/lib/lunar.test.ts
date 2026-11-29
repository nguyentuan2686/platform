import { describe, expect, it } from "vitest";
import { lunarToSolar, solarToLunar, yearCanChi } from "@/lib/lunar";

describe("solarToLunar (Vietnam, UTC+7)", () => {
  it.each([
    [{ y: 2024, m: 2, d: 10 }, { y: 2024, m: 1, d: 1, leap: false }], // Tết Giáp Thìn
    [{ y: 2023, m: 1, d: 22 }, { y: 2023, m: 1, d: 1, leap: false }], // Tết Quý Mão
    [{ y: 1985, m: 1, d: 21 }, { y: 1985, m: 1, d: 1, leap: false }], // Tết in Vietnam, a month before China's
    [{ y: 1990, m: 1, d: 15 }, { y: 1989, m: 12, d: 19, leap: false }],
    [{ y: 2020, m: 5, d: 23 }, { y: 2020, m: 4, d: 1, leap: true }], // first day of leap month 4
    [{ y: 2023, m: 3, d: 22 }, { y: 2023, m: 2, d: 1, leap: true }], // first day of leap month 2
  ])("%o is lunar %o", (solar, lunar) => {
    expect(solarToLunar(solar)).toEqual(lunar);
  });
});

describe("lunarToSolar", () => {
  it("converts back the known dates", () => {
    expect(lunarToSolar({ y: 2024, m: 1, d: 1, leap: false })).toEqual({ y: 2024, m: 2, d: 10 });
    expect(lunarToSolar({ y: 2020, m: 4, d: 1, leap: true })).toEqual({ y: 2020, m: 5, d: 23 });
    expect(lunarToSolar({ y: 2020, m: 4, d: 1, leap: false })).toEqual({ y: 2020, m: 4, d: 23 });
  });

  it("refuses a leap month the year does not have", () => {
    expect(lunarToSolar({ y: 2024, m: 4, d: 1, leap: true })).toBeNull();
  });

  it("refuses a day 30 in a 29-day month and out-of-range values", () => {
    // Lunar 12/2024 (Giáp Thìn) has 29 days: no "30 Tết", Tết Ất Tỵ is 29/01/2025.
    expect(lunarToSolar({ y: 2024, m: 12, d: 30, leap: false })).toBeNull();
    expect(lunarToSolar({ y: 2024, m: 12, d: 29, leap: false })).toEqual({ y: 2025, m: 1, d: 28 });
    expect(lunarToSolar({ y: 2023, m: 13, d: 1, leap: false })).toBeNull();
    expect(lunarToSolar({ y: 2023, m: 1, d: 0, leap: false })).toBeNull();
  });

  it("round-trips every 7th day from 1900 to 2100", () => {
    const bad: string[] = [];
    for (let t = Date.UTC(1900, 0, 31); t <= Date.UTC(2100, 11, 31); t += 7 * 86_400_000) {
      const dt = new Date(t);
      const solar = { y: dt.getUTCFullYear(), m: dt.getUTCMonth() + 1, d: dt.getUTCDate() };
      const back = lunarToSolar(solarToLunar(solar));
      if (JSON.stringify(back) !== JSON.stringify(solar)) bad.push(JSON.stringify(solar));
    }
    expect(bad).toEqual([]);
  }, 30_000);
});

describe("yearCanChi", () => {
  it("names the sexagenary year", () => {
    expect(yearCanChi(1984)).toBe("Giáp Tý");
    expect(yearCanChi(1989)).toBe("Kỷ Tỵ");
    expect(yearCanChi(1994)).toBe("Giáp Tuất");
    expect(yearCanChi(2024)).toBe("Giáp Thìn");
  });
});
