// Geometry of the admin charts (inline SVG, server-rendered). Pure functions over plain numbers.

const num = (v: number) => (Number.isFinite(v) ? v : 0);
const r2 = (v: number) => Math.round(v * 100) / 100;

/** The top of the y scale: the smallest 1, 2, 2.5 or 5 × 10^k at or above `max` (1 for an empty or zero series). */
export function niceMax(max: number): number {
  if (!Number.isFinite(max) || max <= 0) return 1;
  const pow = 10 ** Math.floor(Math.log10(max));
  for (const step of [1, 2, 2.5, 5, 10]) if (step * pow >= max) return step * pow;
  return 10 * pow;
}

function points(values: readonly number[], w: number, h: number, max: number): [number, number][] {
  const n = values.length;
  return values.map((v, i) => [r2(n === 1 ? w / 2 : (i * w) / (n - 1)), r2(h - (Math.max(0, num(v)) / max) * h)]);
}

/** An SVG path through the values: x spread over `w`, y from `h` (0) to 0 (`max`). */
export function linePath(values: readonly number[], w: number, h: number, max: number): string {
  return points(values, w, h, max)
    .map(([x, y], i) => `${i === 0 ? "M" : "L"}${x} ${y}`)
    .join("");
}

/** The line closed down to the baseline, for a filled area under it. */
export function areaPath(values: readonly number[], w: number, h: number, max: number): string {
  if (values.length === 0) return "";
  const pts = points(values, w, h, max);
  return `${linePath(values, w, h, max)}L${pts[pts.length - 1][0]} ${h}L${pts[0][0]} ${h}Z`;
}

export type Rect = { x: number; y: number; width: number; height: number };

/** One bar per value in equal slots of `w`; `gap` is the share of a slot left empty (split on both sides). */
export function barRects(values: readonly number[], w: number, h: number, max: number, gap: number): Rect[] {
  const slot = values.length ? w / values.length : 0;
  const width = r2(slot * (1 - gap));
  return values.map((v, i) => {
    const height = r2((Math.max(0, num(v)) / max) * h);
    return { x: r2(i * slot + (slot * gap) / 2), y: r2(h - height), width, height };
  });
}
