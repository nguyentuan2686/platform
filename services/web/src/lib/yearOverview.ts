// Client-safe types and rules of the personal year overview (/vi/tu-vi-2027, GET /api/year/[year]).
import { todayInVietnam } from "@/lib/today";

export type YearArea = {
  /** QaTopic code: VanNam, TinhDuyen, SuNghiep, TaiLoc, SucKhoe, GiaDao. */
  topic: string;
  /** rat_thuan, thuan, binh, trac_tro, nhieu_trac_tro. */
  level: string;
  /** The level word: rất thuận, thuận, bình, trắc trở, nhiều trắc trở. */
  level_vi: string;
  summary: string;
  reasons: string[];
};

/** A star of the book's yearly Thái Tuế ring on the natal palace it falls in. */
export type LuuStar = { star: string; name_vi: string; palace: string; text: string | null };

/** One folk age omen, e.g. "Sao chiếu mệnh: Kế Đô". */
export type FolkItem = { kind: string; label: string; text: string };

export type YearOverview = {
  year: number;
  can_chi: string;
  /** The lunar year the parts are read for: the one before `year` when asked before Tết. */
  lunar_year: number | null;
  lunar_can_chi: string;
  flow_palace: string;
  areas: YearArea[];
  thai_tue: LuuStar[];
  /** Null while the folk part is off. */
  folk: { intro: string; items: FolkItem[] } | null;
};

/** Only this year and the next one in Vietnam, as the service allows (no enumeration of years). */
export function yearAllowed(year: number, now = new Date()): boolean {
  const current = Number(todayInVietnam(now).slice(0, 4));
  return year === current || year === current + 1;
}

const str = (v: unknown) => (typeof v === "string" ? v : "");

const records = (v: unknown): Record<string, unknown>[] =>
  Array.isArray(v) ? v.filter((x): x is Record<string, unknown> => typeof x === "object" && x !== null) : [];

function parseRing(v: unknown): LuuStar[] {
  return records(v)
    .map((r) => ({ star: str(r.star), name_vi: str(r.name_vi), palace: str(r.palace), text: str(r.text) || null }))
    .filter((s) => s.star && s.name_vi && s.palace);
}

function parseFolk(v: unknown): YearOverview["folk"] {
  if (typeof v !== "object" || v === null) return null;
  const f = v as Record<string, unknown>;
  const items = records(f.items)
    .map((r) => ({ kind: str(r.kind), label: str(r.label), text: str(r.text) }))
    .filter((i) => i.label && i.text);
  return items.length ? { intro: str(f.intro), items } : null;
}

/** A parsed year overview, or null when the body is not one (the page then keeps its generic grid). */
export function parseYearOverview(body: unknown): YearOverview | null {
  if (typeof body !== "object" || body === null) return null;
  const o = body as Record<string, unknown>;
  if (typeof o.year !== "number" || !Array.isArray(o.areas) || o.areas.length === 0) return null;
  const areas: YearArea[] = [];
  for (const a of o.areas) {
    if (typeof a !== "object" || a === null) return null;
    const r = a as Record<string, unknown>;
    if (!str(r.topic) || !str(r.level_vi) || !str(r.summary)) return null;
    const reasons = Array.isArray(r.reasons) ? r.reasons.filter((x): x is string => typeof x === "string") : [];
    areas.push({ topic: str(r.topic), level: str(r.level), level_vi: str(r.level_vi), summary: str(r.summary), reasons });
  }
  return {
    year: o.year,
    can_chi: str(o.can_chi),
    lunar_year: typeof o.lunar_year === "number" ? o.lunar_year : null,
    lunar_can_chi: str(o.lunar_can_chi),
    flow_palace: str(o.flow_palace),
    areas,
    thai_tue: parseRing(o.thai_tue),
    folk: parseFolk(o.folk),
  };
}
