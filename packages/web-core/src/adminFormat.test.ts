import { describe, expect, it } from "vitest";
import { dayLabel, formatCount, formatDelta, formatMicroUsd, formatShare, formatVndInt } from "./adminFormat";

describe("formatCount", () => {
  it("groups thousands with dots, as vi-VN does", () => {
    expect(formatCount(0)).toBe("0");
    expect(formatCount(999)).toBe("999");
    expect(formatCount(1234)).toBe("1.234");
    expect(formatCount(1234567)).toBe("1.234.567");
    expect(formatCount(-4500)).toBe("-4.500");
  });

  it("rounds to a whole number and never prints NaN or undefined", () => {
    expect(formatCount(12.6)).toBe("13");
    expect(formatCount(Number.NaN)).toBe("—");
    expect(formatCount(undefined)).toBe("—");
    expect(formatCount(null)).toBe("—");
    expect(formatCount(Infinity)).toBe("—");
  });
});

describe("formatVndInt", () => {
  it("adds the đồng sign", () => {
    expect(formatVndInt(119000)).toBe("119.000đ");
    expect(formatVndInt(0)).toBe("0đ");
    expect(formatVndInt(undefined)).toBe("—");
  });
});

describe("formatMicroUsd", () => {
  it("shows dollars with a decimal comma", () => {
    expect(formatMicroUsd(12_345_678)).toBe("12,35 US$");
    expect(formatMicroUsd(1_000_000)).toBe("1,00 US$");
    expect(formatMicroUsd(1_234_000_000)).toBe("1.234,00 US$");
  });

  it("says less than a cent for tiny non-zero costs, 0 for none", () => {
    expect(formatMicroUsd(4_200)).toBe("< 0,01 US$");
    expect(formatMicroUsd(0)).toBe("0 US$");
    expect(formatMicroUsd(undefined)).toBe("—");
  });
});

describe("formatDelta", () => {
  it("compares with the previous period in whole percent", () => {
    expect(formatDelta(120, 100)).toEqual({ dir: "up", text: "▲ 20%" });
    expect(formatDelta(50, 100)).toEqual({ dir: "down", text: "▼ 50%" });
    expect(formatDelta(100, 100)).toEqual({ dir: "flat", text: "0%" });
  });

  it("calls growth from zero new, and zero against zero flat", () => {
    expect(formatDelta(5, 0)).toEqual({ dir: "up", text: "▲ mới" });
    expect(formatDelta(0, 0)).toEqual({ dir: "flat", text: "0%" });
  });

  it("is flat (a dash) when a figure is missing", () => {
    expect(formatDelta(undefined, 3)).toEqual({ dir: "flat", text: "—" });
    expect(formatDelta(3, Number.NaN)).toEqual({ dir: "flat", text: "—" });
  });
});

describe("formatShare", () => {
  it("is a whole percent of the base, a dash without base", () => {
    expect(formatShare(1, 4)).toBe("25%");
    expect(formatShare(2, 3)).toBe("67%");
    expect(formatShare(3, 0)).toBe("—");
  });
});

describe("dayLabel", () => {
  it("turns an ISO day into dd/mm", () => {
    expect(dayLabel("2026-12-01")).toBe("01/12");
    expect(dayLabel("bad")).toBe("bad");
  });
});
