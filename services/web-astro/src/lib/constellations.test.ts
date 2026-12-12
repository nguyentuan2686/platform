import { describe, expect, it } from "vitest";
import { zodiac } from "@/lib/astro";
import { CONSTELLATION_VIEWBOX, constellations } from "@/lib/constellations";

describe("zodiac constellations", () => {
  it("has exactly one figure per zodiac slug", () => {
    expect(Object.keys(constellations).sort()).toEqual(zodiac.map((sign) => sign[2]).sort());
  });

  it.each(zodiac.map((sign) => sign[2]))("%s: every line joins two existing, distinct stars", (slug) => {
    const { stars, lines } = constellations[slug];
    expect(stars.length).toBeGreaterThanOrEqual(4);
    expect(lines.length).toBeGreaterThanOrEqual(3);
    for (const [a, b] of lines) {
      expect(Number.isInteger(a) && Number.isInteger(b)).toBe(true);
      expect(a).not.toBe(b);
      expect(stars[a]).toBeDefined();
      expect(stars[b]).toBeDefined();
    }
  });

  it.each(zodiac.map((sign) => sign[2]))("%s: stars sit inside the view box with a positive size", (slug) => {
    for (const [x, y, size] of constellations[slug].stars) {
      expect(x).toBeGreaterThanOrEqual(0);
      expect(x).toBeLessThanOrEqual(CONSTELLATION_VIEWBOX);
      expect(y).toBeGreaterThanOrEqual(0);
      expect(y).toBeLessThanOrEqual(CONSTELLATION_VIEWBOX);
      expect(size).toBeGreaterThan(0);
    }
  });

  it("each figure has one brightest star to anchor it", () => {
    for (const { stars } of Object.values(constellations)) {
      expect(Math.max(...stars.map(([, , size]) => size))).toBeGreaterThanOrEqual(2.4);
    }
  });
});
