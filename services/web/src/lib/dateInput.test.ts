import { describe, expect, it } from "vitest";
import { formatDmy, joinSegments, parseDmy, splitSegments, typeIntoSegments } from "@/lib/dateInput";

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

describe("typeIntoSegments", () => {
  const D = [2, 2, 4];
  it("fills the segment and says where focus goes next", () => {
    expect(typeIntoSegments(["", "", ""], 0, "1", D)).toEqual({ parts: ["1", "", ""], focus: 0 });
    expect(typeIntoSegments(["1", "", ""], 0, "15", D)).toEqual({ parts: ["15", "", ""], focus: 1 });
    expect(typeIntoSegments(["15", "", ""], 1, "08", D)).toEqual({ parts: ["15", "08", ""], focus: 2 });
    expect(typeIntoSegments(["15", "08", ""], 2, "1994", D)).toEqual({ parts: ["15", "08", "1994"], focus: 2 });
  });

  it("spreads a pasted or filled run of digits over the next segments", () => {
    expect(typeIntoSegments(["", "", ""], 0, "15081994", D)).toEqual({ parts: ["15", "08", "1994"], focus: 2 });
    expect(typeIntoSegments(["", "", ""], 0, "15/08/1994", D)).toEqual({ parts: ["15", "08", "1994"], focus: 2 });
    expect(typeIntoSegments(["15", "", ""], 1, "081994", D)).toEqual({ parts: ["15", "08", "1994"], focus: 2 });
  });

  it("drops non-digits and what does not fit", () => {
    expect(typeIntoSegments(["", "", ""], 0, "a", D)).toEqual({ parts: ["", "", ""], focus: 0 });
    expect(typeIntoSegments(["15", "08", "1994"], 2, "199456", D).parts).toEqual(["15", "08", "1994"]);
  });

  it("jumps on after a single digit that cannot start a two-digit day or month", () => {
    expect(typeIntoSegments(["", "", ""], 0, "4", D)).toEqual({ parts: ["04", "", ""], focus: 1 });
    expect(typeIntoSegments(["15", "", ""], 1, "3", D)).toEqual({ parts: ["15", "03", ""], focus: 2 });
    expect(typeIntoSegments(["15", "", ""], 1, "1", D)).toEqual({ parts: ["15", "1", ""], focus: 1 });
  });
});

describe("joinSegments", () => {
  it("joins only when something was typed", () => {
    expect(joinSegments(["15", "08", "1994"], "/")).toBe("15/08/1994");
    expect(joinSegments(["", "", ""], "/")).toBe("");
    expect(joinSegments(["08", "30"], ":")).toBe("08:30");
  });
});

describe("splitSegments", () => {
  it("splits a stored value back into segments", () => {
    expect(splitSegments("15/08/1994", "/", 3)).toEqual(["15", "08", "1994"]);
    expect(splitSegments("", "/", 3)).toEqual(["", "", ""]);
    expect(splitSegments("08:30", ":", 2)).toEqual(["08", "30"]);
  });
});
