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

export type YearOverview = { year: number; can_chi: string; flow_palace: string; areas: YearArea[] };

/** Only this year and the next one in Vietnam, as the service allows (no enumeration of years). */
export function yearAllowed(year: number, now = new Date()): boolean {
  const current = Number(todayInVietnam(now).slice(0, 4));
  return year === current || year === current + 1;
}

/** A parsed year overview, or null when the body is not one (the page then keeps its generic grid). */
export function parseYearOverview(body: unknown): YearOverview | null {
  if (typeof body !== "object" || body === null) return null;
  const o = body as Record<string, unknown>;
  if (typeof o.year !== "number" || !Array.isArray(o.areas) || o.areas.length === 0) return null;
  const str = (v: unknown) => (typeof v === "string" ? v : "");
  const areas: YearArea[] = [];
  for (const a of o.areas) {
    if (typeof a !== "object" || a === null) return null;
    const r = a as Record<string, unknown>;
    if (!str(r.topic) || !str(r.level_vi) || !str(r.summary)) return null;
    const reasons = Array.isArray(r.reasons) ? r.reasons.filter((x): x is string => typeof x === "string") : [];
    areas.push({ topic: str(r.topic), level: str(r.level), level_vi: str(r.level_vi), summary: str(r.summary), reasons });
  }
  return { year: o.year, can_chi: str(o.can_chi), flow_palace: str(o.flow_palace), areas };
}
