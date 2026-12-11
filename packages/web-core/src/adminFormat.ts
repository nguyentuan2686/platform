// Number formatting of the admin console (vi-VN: dot thousands, decimal comma). Client-safe, no Intl dependency.

/** A window of counts, as every admin stats endpoint returns it (VN calendar days). `total` is absent for visitors. */
export type StatWindow = {
  total?: number;
  today: number;
  d7: number;
  d30: number;
  prev_d7: number;
  prev_d30: number;
};

/** One day of a 30-day series (`day` = yyyy-mm-dd, VN). */
export type SeriesPoint = { day: string; value: number };

const finite = (n: unknown): n is number => typeof n === "number" && Number.isFinite(n);
const group = (digits: string) => digits.replace(/\B(?=(\d{3})+(?!\d))/g, ".");

/** 1234567 → "1.234.567" (rounded); anything that is not a number → "—". */
export function formatCount(n: number | null | undefined): string {
  if (!finite(n)) return "—";
  const r = Math.round(n);
  return `${r < 0 ? "-" : ""}${group(String(Math.abs(r)))}`;
}

/** 119000 → "119.000đ". */
export function formatVndInt(n: number | null | undefined): string {
  return finite(n) ? `${formatCount(n)}đ` : "—";
}

/** Micro-dollars (LLM cost) → "12,35 US$"; a non-zero cost under a cent → "< 0,01 US$". */
export function formatMicroUsd(micro: number | null | undefined): string {
  if (!finite(micro)) return "—";
  if (micro === 0) return "0 US$";
  const cents = Math.round(micro / 10_000);
  if (cents === 0) return "< 0,01 US$";
  const whole = Math.trunc(Math.abs(cents) / 100);
  const frac = String(Math.abs(cents) % 100).padStart(2, "0");
  return `${cents < 0 ? "-" : ""}${group(String(whole))},${frac} US$`;
}

export type Delta = { dir: "up" | "down" | "flat"; text: string };

/** The change of `current` against `previous` (same-length period before): "▲ 20%", "▼ 50%", "▲ mới", "0%". */
export function formatDelta(current: number | null | undefined, previous: number | null | undefined): Delta {
  if (!finite(current) || !finite(previous)) return { dir: "flat", text: "—" };
  if (previous === 0) return current > 0 ? { dir: "up", text: "▲ mới" } : { dir: "flat", text: "0%" };
  const pct = Math.round(((current - previous) / previous) * 100);
  if (pct > 0) return { dir: "up", text: `▲ ${formatCount(pct)}%` };
  if (pct < 0) return { dir: "down", text: `▼ ${formatCount(-pct)}%` };
  return { dir: "flat", text: "0%" };
}

/** `part` as a whole percent of `base` ("25%"), "—" without a base. */
export function formatShare(part: number, base: number): string {
  if (!finite(part) || !finite(base) || base <= 0) return "—";
  return `${Math.round((part / base) * 100)}%`;
}

/** "2026-12-01" → "01/12". */
export function dayLabel(day: string): string {
  const m = /^\d{4}-(\d{2})-(\d{2})$/.exec(day);
  return m ? `${m[2]}/${m[1]}` : day;
}
