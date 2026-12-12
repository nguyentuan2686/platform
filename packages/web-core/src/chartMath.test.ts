import { describe, expect, it } from "vitest";
import { areaPath, barRects, linePath, niceMax } from "./chartMath";

describe("niceMax", () => {
  it("rounds the top of the scale up to 1, 2, 2.5 or 5 times a power of ten", () => {
    expect(niceMax(0)).toBe(1);
    expect(niceMax(-3)).toBe(1);
    expect(niceMax(1)).toBe(1);
    expect(niceMax(7)).toBe(10);
    expect(niceMax(13)).toBe(20);
    expect(niceMax(21)).toBe(25);
    expect(niceMax(240)).toBe(250);
    expect(niceMax(4100)).toBe(5000);
    expect(niceMax(119000)).toBe(200000);
  });

  it("survives NaN", () => {
    expect(niceMax(Number.NaN)).toBe(1);
  });
});

describe("linePath", () => {
  it("spreads the points over the width, zero at the bottom", () => {
    expect(linePath([0, 5, 10], 100, 50, 10)).toBe("M0 50L50 25L100 0");
  });

  it("puts a single point in the middle and treats missing values as zero", () => {
    expect(linePath([4], 100, 40, 8)).toBe("M50 20");
    expect(linePath([Number.NaN, 2], 10, 10, 2)).toBe("M0 10L10 0");
  });

  it("is empty without values", () => {
    expect(linePath([], 100, 50, 10)).toBe("");
  });
});

describe("areaPath", () => {
  it("closes the line down to the baseline", () => {
    expect(areaPath([0, 10], 100, 50, 10)).toBe("M0 50L100 0L100 50L0 50Z");
    expect(areaPath([], 100, 50, 10)).toBe("");
  });
});

describe("barRects", () => {
  it("gives each value a slot with a gap and a height from the bottom", () => {
    expect(barRects([5, 10], 100, 50, 10, 0.2)).toEqual([
      { x: 5, y: 25, width: 40, height: 25 },
      { x: 55, y: 0, width: 40, height: 50 },
    ]);
  });

  it("never draws below zero", () => {
    expect(barRects([-4], 10, 10, 10, 0)).toEqual([{ x: 0, y: 10, width: 10, height: 0 }]);
  });
});
