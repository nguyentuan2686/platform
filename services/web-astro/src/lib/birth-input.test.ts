import { describe, expect, it } from "vitest";
import {
  DATE_FORMAT_MSG,
  DATE_MISSING_MSG,
  TIME_FORMAT_MSG,
  YEAR_RANGE_MSG,
  apiTimeToHm,
  dmyToIso,
  hmToApi,
  isoToDmy,
} from "./birth-input";

describe("birth date", () => {
  it("sends dd/mm/yyyy as yyyy-mm-dd", () => {
    expect(dmyToIso("12/03/1994")).toEqual({ ok: true, value: "1994-03-12" });
    expect(dmyToIso("1/2/2000")).toEqual({ ok: true, value: "2000-02-01" });
    expect(dmyToIso("29/02/2000")).toEqual({ ok: true, value: "2000-02-29" });
  });

  it("refuses an incomplete date", () => {
    for (const s of ["", "12/03", "12/03/94", "12//1994", "1994-03-12"]) expect(dmyToIso(s)).toEqual({ ok: false, error: DATE_FORMAT_MSG });
    expect(dmyToIso("32/01/1994")).toEqual({ ok: false, error: DATE_FORMAT_MSG });
    expect(dmyToIso("12/13/1994")).toEqual({ ok: false, error: DATE_FORMAT_MSG });
  });

  it("refuses a day the calendar does not have", () => {
    expect(dmyToIso("31/02/1994")).toEqual({ ok: false, error: DATE_MISSING_MSG });
    expect(dmyToIso("29/02/1900")).toEqual({ ok: false, error: DATE_MISSING_MSG });
    expect(dmyToIso("31/04/2001")).toEqual({ ok: false, error: DATE_MISSING_MSG });
  });

  it("keeps the year between 1900 and 2100", () => {
    expect(dmyToIso("31/12/1899")).toEqual({ ok: false, error: YEAR_RANGE_MSG });
    expect(dmyToIso("01/01/2101")).toEqual({ ok: false, error: YEAR_RANGE_MSG });
    expect(dmyToIso("01/01/1900").ok).toBe(true);
    expect(dmyToIso("31/12/2100").ok).toBe(true);
  });

  it("fills the form from a saved yyyy-mm-dd", () => {
    expect(isoToDmy("1994-03-12")).toBe("12/03/1994");
    expect(isoToDmy("")).toBe("");
    expect(isoToDmy("12/03/1994")).toBe("");
  });
});

describe("birth time", () => {
  it("sends hh:mm padded", () => {
    expect(hmToApi("08:30")).toEqual({ ok: true, value: "08:30" });
    expect(hmToApi("8:05")).toEqual({ ok: true, value: "08:05" });
    expect(hmToApi("23:59")).toEqual({ ok: true, value: "23:59" });
  });

  it("refuses an incomplete or impossible time", () => {
    for (const s of ["", "08", "08:", "08:3", "24:00", "12:60"]) expect(hmToApi(s)).toEqual({ ok: false, error: TIME_FORMAT_MSG });
  });

  it("fills the form from a saved time", () => {
    expect(apiTimeToHm("08:30")).toBe("08:30");
    expect(apiTimeToHm("08:30:00")).toBe("08:30");
    expect(apiTimeToHm(undefined)).toBe("");
  });
});
