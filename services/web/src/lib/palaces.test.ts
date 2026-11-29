import { describe, expect, it } from "vitest";
import reading from "@/test/reading-fixture.json";
import { PALACE_LABELS, palaceTitle, splitReading } from "@/lib/palaces";
import type { Section } from "@/lib/types";

const sections = reading.sections as Section[];

describe("palace labels", () => {
  it("has a plain-language label for each of the 12 palaces", () => {
    expect(Object.keys(PALACE_LABELS)).toHaveLength(12);
    expect(palaceTitle("PhuThe")).toBe("Tình duyên, hôn nhân (cung Phu Thê)");
    expect(palaceTitle("QuanLoc")).toBe("Công việc, sự nghiệp (cung Quan Lộc)");
    expect(palaceTitle("TaiBach")).toBe("Tiền bạc (cung Tài Bạch)");
    expect(palaceTitle("Menh")).toBe("Bản thân, tính cách (cung Mệnh)");
  });
});

describe("splitReading", () => {
  const r = splitReading(sections);

  it("keeps the overview: greeting, Mệnh's own lines, Thân and Cục", () => {
    expect(r.overview.map((s) => s.id)).toEqual(["greeting", "menh", "than", "cuc"]);
    const menh = r.overview.find((s) => s.id === "menh")!;
    expect(menh.title).toBe("Bản thân, tính cách (cung Mệnh)");
    expect(menh.lines).toEqual([sections.find((s) => s.id === "menh")!.lines[1]]);
  });

  it("moves each palace's first (generic) line to the glossary and keeps only the person's lines", () => {
    expect(r.palaces.map((p) => p.key)).toEqual([
      "PhuMau",
      "PhucDuc",
      "DienTrach",
      "QuanLoc",
      "NoBoc",
      "ThienDi",
      "TatAch",
      "TaiBach",
      "TuTuc",
      "PhuThe",
      "HuynhDe",
    ]);
    const phuThe = r.palaces.find((p) => p.key === "PhuThe")!;
    expect(phuThe.title).toBe("Tình duyên, hôn nhân (cung Phu Thê)");
    expect(phuThe.domId).toBe("cung-PhuThe");
    expect(phuThe.lines).toEqual(sections.find((s) => s.id === "PhuThe")!.lines.slice(1));
    expect(r.glossary.map((g) => g.key)).toEqual(["Menh", ...r.palaces.map((p) => p.key)]);
    expect(r.glossary.find((g) => g.key === "PhuThe")!.text).toBe(sections.find((s) => s.id === "PhuThe")!.lines[0]);
  });

  it("keeps closing and disclaimer apart", () => {
    expect(r.closing?.id).toBe("closing");
    expect(r.disclaimer?.id).toBe("disclaimer");
  });

  it("keeps an unknown section whole instead of losing it", () => {
    const x = splitReading([{ id: "Mystery", title: "?", lines: ["a", "b"] }]);
    expect(x.palaces).toEqual([]);
    expect(x.overview).toEqual([]);
    expect(x.extra).toEqual([{ id: "Mystery", title: "?", lines: ["a", "b"] }]);
  });
});
