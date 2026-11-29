import { describe, expect, it } from "vitest";
import { formatDmy, maskDate, parseDmy } from "@/lib/dateInput";

describe("maskDate", () => {
  it.each([
    ["", ""],
    ["1", "1"],
    ["15", "15"],
    ["150", "15/0"],
    ["1501", "15/01"],
    ["15011990", "15/01/1990"],
    ["150119901", "15/01/1990"], // never more than 8 digits
    ["15/01/1990", "15/01/1990"],
    ["15/", "15/"], // an explicit slash stays
    ["1/", "01/"], // a slash after one digit pads it
    ["1/5/1990", "01/05/1990"],
    ["15-01-1990", "15/01/1990"],
    ["15.01.1990", "15/01/1990"],
    ["ab15c01", "15/01"],
  ])("%j -> %j", (raw, masked) => {
    expect(maskDate(raw)).toBe(masked);
  });

  it("lets backspace remove an auto slash", () => {
    // "15/0" -> backspace -> "15/" (explicit now) -> backspace -> "15"
    expect(maskDate("15/")).toBe("15/");
    expect(maskDate("15")).toBe("15");
  });
});

describe("parseDmy", () => {
  it("reads dd/MM/yyyy and d/M/yyyy", () => {
    expect(parseDmy("15/01/1990")).toEqual({ y: 1990, m: 1, d: 15 });
    expect(parseDmy("5/1/1990")).toEqual({ y: 1990, m: 1, d: 5 });
  });

  it("refuses incomplete or malformed text", () => {
    for (const s of ["", "15/01", "15/01/90", "1990-01-15", "15/13/1990", "00/01/1990", "32/01/1990", "a/b/cccc"]) {
      expect(parseDmy(s)).toBeNull();
    }
  });
});

describe("formatDmy", () => {
  it("pads to dd/MM/yyyy", () => {
    expect(formatDmy({ y: 1990, m: 1, d: 5 })).toBe("05/01/1990");
  });
});
