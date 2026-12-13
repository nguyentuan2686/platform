import { describe, expect, it } from "vitest";
import type { Chart } from "./astro";
import { balance, bigThree, degMin, dominant, itemHeading } from "./chart-summary";

const chart: Chart = {
  timeKnown: true, houseSystem: "placidus", moonSignUncertain: false,
  angles: { asc: { lon: 192.4 }, mc: { lon: 102 } },
  bodies: [
    { key: "Sun", lon: 350.2, sign: "Pisces", deg: 20.2, house: 6, retrograde: false },
    { key: "Moon", lon: 130, sign: "Leo", deg: 10, house: 10, retrograde: false },
    { key: "Mercury", lon: 340, sign: "Pisces", deg: 10, retrograde: false },
    { key: "Venus", lon: 132.7, sign: "Leo", deg: 12.7, retrograde: false },
    { key: "Mars", lon: 5, sign: "Aries", deg: 5, retrograde: false },
    { key: "Jupiter", lon: 215, sign: "Scorpio", deg: 5, retrograde: true },
    { key: "Saturn", lon: 330, sign: "Aquarius", deg: 0, retrograde: false },
    { key: "Pluto", lon: 225, sign: "Scorpio", deg: 15, retrograde: false },
  ],
  aspects: [],
};

describe("chart summary", () => {
  it("shows Sun, Moon and Ascendant with sign, degree and element", () => {
    const [sun, moon, asc] = bigThree(chart);
    expect([sun.sign?.name, sun.deg, sun.sign?.element]).toEqual(["Song Ngư", 20.2, "Nước"]);
    expect(moon.sign?.name).toBe("Sư Tử");
    expect(asc.sign?.name).toBe("Thiên Bình");
    expect(asc.deg).toBeCloseTo(12.4);
  });

  it("asks for a birth time for the Ascendant and flags an uncertain Moon", () => {
    const [, moon, asc] = bigThree({ ...chart, timeKnown: false, moonSignUncertain: true });
    expect(asc).toMatchObject({ title: "Cung Mọc", note: "Cần giờ sinh" });
    expect(asc.sign).toBeUndefined();
    expect(moon).toMatchObject({ note: "chưa chắc chắn", deg: undefined });
  });

  it("counts elements and modalities over Sun–Saturn plus the Ascendant only", () => {
    const counts = balance(chart);
    expect(counts.total).toBe(8);
    expect(counts.elements).toEqual([
      { label: "Lửa", count: 3 }, { label: "Đất", count: 0 }, { label: "Khí", count: 2 }, { label: "Nước", count: 3 },
    ]);
    expect(counts.modalities).toEqual([
      { label: "Tiên phong", count: 2 }, { label: "Kiên định", count: 4 }, { label: "Linh hoạt", count: 2 },
    ]);
    expect(dominant(counts.modalities)).toBe("Kiên định");
    expect(dominant(counts.elements)).toBeUndefined();
    expect(balance({ ...chart, timeKnown: false }).total).toBe(7);
  });

  it("titles each passage from its subject and the chart's degrees", () => {
    expect(itemHeading({ key: "k", kind: "planet-sign", body: "Venus", sign: "Leo", text: "t" }, chart))
      .toEqual({ glyph: "♀", text: "Sao Kim ở Sư Tử · 12°" });
    expect(itemHeading({ key: "k", kind: "planet-house", body: "Sun", house: 10, text: "t" }, chart))
      .toEqual({ glyph: "☉", text: "Mặt Trời ở nhà 10" });
    expect(itemHeading({ key: "k", kind: "aspect", a: "Saturn", b: "Sun", aspect: "trine", text: "t" }, chart))
      .toEqual({ glyph: "♄ △ ☉", text: "Sao Thổ tam hợp Mặt Trời" });
    expect(itemHeading({ key: "k", kind: "angle-sign", angle: "Asc", sign: "Libra", text: "t" }, chart))
      .toEqual({ glyph: "AC", text: "Cung Mọc ở Thiên Bình · 12°" });
    expect(itemHeading({ key: "k", kind: "planet-sign", body: "Venus", sign: "Leo", text: "t" }))
      .toEqual({ glyph: "♀", text: "Sao Kim ở Sư Tử" });
    expect(itemHeading({ key: "k", kind: "frame", text: "t" }, chart)).toBeUndefined();
  });
});

describe("degMin", () => {
  it("keeps the whole degree of the cards and adds minutes", () => {
    expect(degMin(23.97)).toBe("23°58′");
    expect(degMin(9.05)).toBe("9°03′");
    expect(degMin(0)).toBe("0°00′");
  });
});
