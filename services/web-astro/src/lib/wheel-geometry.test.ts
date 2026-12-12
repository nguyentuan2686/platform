import { describe, expect, it } from "vitest";
import { aspectKind, aspectLines, CENTRE, houseMiddle, point, R, screenAngle, sector, spread } from "./wheel-geometry";

const gapBetween = (a: number, b: number) => Math.min(((a - b) % 360 + 360) % 360, ((b - a) % 360 + 360) % 360);

describe("wheel geometry", () => {
  it("puts the Ascendant at 9 o'clock and 0° Aries there without a birth time", () => {
    expect(screenAngle(123, 123)).toBe(180);
    const [x, y] = point(100, 123, 123);
    expect(x).toBeCloseTo(CENTRE - 100);
    expect(y).toBeCloseTo(CENTRE);
    const [ax, ay] = point(100, 0);
    expect([ax, ay].map((n) => Math.round(n))).toEqual([CENTRE - 100, CENTRE]);
  });

  it("runs the zodiac counter-clockwise: 90° past the Ascendant is at 6 o'clock (IC side), 270° past at the top", () => {
    const asc = 40;
    const [, below] = point(100, asc + 90, asc);
    const [, above] = point(100, asc + 270, asc);
    expect(below).toBeCloseTo(CENTRE + 100);
    expect(above).toBeCloseTo(CENTRE - 100);
    // Successive signs step counter-clockwise on screen: the screen angle grows with the longitude.
    expect(screenAngle(30, 0) - screenAngle(0, 0)).toBe(30);
  });

  it("draws aspect chords with both ends on the aspect circle at the true longitudes, skipping conjunctions and unknown bodies", () => {
    const bodies = [{ key: "Sun", lon: 10 }, { key: "Moon", lon: 100 }, { key: "Venus", lon: 12 }];
    const lines = aspectLines(bodies, [
      { a: "Sun", b: "Moon", type: "square" }, { a: "Sun", b: "Venus", type: "conjunction" },
      { a: "Moon", b: "Asc", type: "trine" }, { a: "Venus", b: "Moon", type: "sextile" },
    ], 30);
    expect(lines.map(({ key, kind }) => [key, kind])).toEqual([["Sun-square-Moon", "hard"], ["Venus-sextile-Moon", "soft"]]);
    for (const { x1, y1, x2, y2 } of lines) {
      expect(Math.hypot(x1 - CENTRE, y1 - CENTRE)).toBeCloseTo(R.aspect);
      expect(Math.hypot(x2 - CENTRE, y2 - CENTRE)).toBeCloseTo(R.aspect);
    }
    const [sx, sy] = point(R.aspect, 10, 30);
    expect([lines[0].x1, lines[0].y1]).toEqual([sx, sy]);
    expect(aspectKind("opposition")).toBe("hard");
    expect(aspectKind("trine")).toBe("soft");
    expect(aspectKind("conjunction")).toBeUndefined();
  });

  it("keeps the aspect circle inside the house band and the house band inside the planet ring", () => {
    expect(R.aspect).toBeLessThan(R.houseInner);
    expect(R.houseOuter).toBeLessThan(R.planetGlyph - 12.5);
    expect(R.planetGlyph + 12.5).toBeLessThan(R.zodiacInner);
  });

  it("spreads crowded glyphs sideways at least the minimum gap apart, centred on the cluster, and leaves lone ones alone", () => {
    const bodies = [
      { key: "Sun", lon: 100 }, { key: "Mercury", lon: 101 }, { key: "Venus", lon: 103 }, { key: "Mars", lon: 104 },
      { key: "Moon", lon: 250 }, { key: "Jupiter", lon: 358 }, { key: "Saturn", lon: 2 },
    ];
    const shown = spread(bodies, 9);
    const values = [...shown.values()];
    for (let i = 0; i < values.length; i++) for (let j = i + 1; j < values.length; j++) {
      expect(gapBetween(values[i], values[j])).toBeGreaterThanOrEqual(9 - 1e-6);
    }
    expect(shown.get("Moon")).toBe(250);
    // The cluster keeps its order and its centre (mean 102).
    const cluster = ["Sun", "Mercury", "Venus", "Mars"].map((key) => shown.get(key)!);
    expect(cluster).toEqual([...cluster].sort((a, b) => a - b));
    expect(cluster.reduce((sum, n) => sum + n, 0) / 4).toBeCloseTo(102);
    // A pair across 0° Aries spreads around 0°, not across the whole circle.
    expect(gapBetween(shown.get("Jupiter")!, 355.5)).toBeLessThan(0.01);
    expect(gapBetween(shown.get("Saturn")!, 4.5)).toBeLessThan(0.01);
  });

  it("spreads all thirteen bodies stacked in one sign", () => {
    const bodies = Array.from({ length: 13 }, (_, index) => ({ key: "B" + index, lon: 200 + index }));
    const values = [...spread(bodies, 9).values()].sort((a, b) => a - b);
    values.slice(1).forEach((value, index) => expect(value - values[index]).toBeCloseTo(9));
  });

  it("finds the middle of a house, also across 0° Aries", () => {
    const cusps = [350, 20, 50, 80, 110, 140, 170, 200, 230, 260, 290, 320];
    expect(houseMiddle(cusps, 0)).toBeCloseTo(5);
    expect(houseMiddle(cusps, 11)).toBeCloseTo(335);
  });

  it("builds a closed sign sector", () => {
    expect(sector(190, 222, 0, 30)).toMatch(/^M.*A222 222 0 0 0 .*L.*A190 190 0 0 1 .*Z$/);
  });
});
