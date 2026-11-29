import type { Section } from "@/lib/types";

/** Plain-language name of each palace, keyed by chart-svc's palace key; the technical name follows in parentheses. */
export const PALACE_LABELS: Record<string, { plain: string; technical: string }> = {
  Menh: { plain: "Bản thân, tính cách", technical: "Mệnh" },
  PhuMau: { plain: "Cha mẹ, bề trên", technical: "Phụ Mẫu" },
  PhucDuc: { plain: "Phúc phần, đời sống tinh thần", technical: "Phúc Đức" },
  DienTrach: { plain: "Nhà cửa, đất đai", technical: "Điền Trạch" },
  QuanLoc: { plain: "Công việc, sự nghiệp", technical: "Quan Lộc" },
  NoBoc: { plain: "Bạn bè, đồng nghiệp", technical: "Nô Bộc" },
  ThienDi: { plain: "Ra ngoài, đi xa", technical: "Thiên Di" },
  TatAch: { plain: "Sức khỏe", technical: "Tật Ách" },
  TaiBach: { plain: "Tiền bạc", technical: "Tài Bạch" },
  TuTuc: { plain: "Con cái", technical: "Tử Tức" },
  PhuThe: { plain: "Tình duyên, hôn nhân", technical: "Phu Thê" },
  HuynhDe: { plain: "Anh chị em", technical: "Huynh Đệ" },
};

export function palaceTitle(key: string): string {
  const l = PALACE_LABELS[key];
  return l ? `${l.plain} (cung ${l.technical})` : key;
}

export type ReadingPart = { id: string; domId: string; title?: string; lines: string[] };
export type PalacePart = ReadingPart & { key: string };
export type GlossaryEntry = { key: string; title: string; text: string };
export type SplitReading = {
  overview: ReadingPart[];
  palaces: PalacePart[];
  glossary: GlossaryEntry[];
  extra: Section[];
  closing?: Section;
  disclaimer?: Section;
};

const FRAMES = new Set(["greeting", "than", "cuc"]);

/**
 * Splits reading-tuvi's basic reading for the chart page. A palace section's first line is always
 * the generic meaning of the palace (ReadingPlan.palaceLines puts it first); it goes to the shared
 * glossary, and the section keeps only what this chart says.
 */
export function splitReading(sections: Section[]): SplitReading {
  const out: SplitReading = { overview: [], palaces: [], glossary: [], extra: [] };
  for (const s of sections) {
    if (s.id === "closing") out.closing = s;
    else if (s.id === "disclaimer") out.disclaimer = s;
    else if (FRAMES.has(s.id)) out.overview.push({ id: s.id, domId: s.id, title: s.title, lines: s.lines });
    else if (s.id === "menh" || PALACE_LABELS[s.id]) {
      const key = s.id === "menh" ? "Menh" : s.id;
      const [generic, ...own] = s.lines;
      if (generic) out.glossary.push({ key, title: palaceTitle(key), text: generic });
      const part = { id: s.id, domId: s.id === "menh" ? "menh" : `cung-${key}`, title: palaceTitle(key), lines: own };
      if (key === "Menh") out.overview.push(part);
      else out.palaces.push({ ...part, key });
    } else out.extra.push(s);
  }
  return out;
}
