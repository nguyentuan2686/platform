import { describe, expect, it } from "vitest";
import { periodDates, periodStart, vietnamDate } from "./public-calendar";

describe("public astrology dates in Vietnam", () => {
  it("changes the daily page at local midnight, while the UTC day is still the same", () => {
    const before = vietnamDate(new Date("2026-12-31T16:59:59Z"));
    const after = vietnamDate(new Date("2026-12-31T17:00:00Z"));
    expect(periodDates("chiem-tinh-hom-nay", before).dates).toEqual(["2026-12-31"]);
    expect(periodDates("chiem-tinh-hom-nay", after).dates).toEqual(["2027-01-01"]);
    expect(periodStart("chiem-tinh-thang", before)).toBe("2026-12-01");
    expect(periodStart("chiem-tinh-thang", after)).toBe("2027-01-01");
  });

  it("keeps a week spanning the new year anchored to Monday", () => {
    const sunday = periodDates("chiem-tinh-tuan", "2027-01-03");
    expect(sunday.start).toBe("2026-12-28");
    expect(sunday.dates.at(-1)).toBe("2027-01-03");
    expect(periodStart("chiem-tinh-tuan", "2027-01-04")).toBe("2027-01-04");
  });

  it("uses the start of all twelve months for the 2027 edition", () => {
    const { dates } = periodDates("chiem-tinh-2027", "2026-12-31");
    expect(dates).toEqual(Array.from({ length: 12 }, (_, i) => "2027-" + String(i + 1).padStart(2, "0") + "-01"));
  });
});
