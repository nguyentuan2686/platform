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

  it("keeps a palace that opens with its Tiền/Trung/Hậu vận verdicts whole: no verdict ends up in the glossary", () => {
    const verdicts = [
      "Tiền vận (khoảng 3–32 tuổi) – bình: công việc giữ nhịp đều. Lý do: Liêm Trinh Hóa Lộc ở cung Quan Lộc.",
      "Trung vận (khoảng 33–52 tuổi) – thuận: việc lên dần. Lý do: đại hạn đi vào Quan Lộc.",
      "Hậu vận (khoảng 53–82 tuổi) – bình: giữ nhịp. Lý do: không có sao Hóa.",
    ];
    const x = splitReading([
      { id: "QuanLoc", title: "Cung Quan Lộc", lines: [...verdicts, "Liêm Trinh vượng làm con quyết liệt."] },
      { id: "NoBoc", title: "Cung Nô Bộc", lines: ["Nô Bộc nói về bạn bè.", "Bạn bè hay tìm đến con."] },
    ]);
    expect(x.palaces.find((p) => p.key === "QuanLoc")!.lines).toEqual([...verdicts, "Liêm Trinh vượng làm con quyết liệt."]);
    expect(x.glossary.map((g) => g.key)).toEqual(["NoBoc"]);
    expect(x.palaces.find((p) => p.key === "NoBoc")!.lines).toEqual(["Bạn bè hay tìm đến con."]);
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
