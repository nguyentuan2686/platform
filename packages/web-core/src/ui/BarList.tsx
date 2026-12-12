import { formatCount } from "../adminFormat";

export type BarRow = { label: string; value: number; note?: string };

/** A value a bar can be drawn for: a missing, NaN or negative figure draws as 0. */
const finite = (v: number) => (Number.isFinite(v) && v > 0 ? v : 0);

/**
 * A ranked list with a horizontal bar per row, proportional to the largest value (top pages, referrers, devices, the
 * funnel). Plain HTML: the label and the figure are text, the bar is decoration.
 */
export function BarList({
  label,
  rows,
  format = formatCount,
  empty = "Chưa có số liệu",
  tone = "gold",
}: {
  label: string;
  rows: readonly BarRow[];
  format?: (n: number) => string;
  empty?: string;
  tone?: "gold" | "red" | "jade";
}) {
  if (rows.length === 0) return <p className="adm-empty">{empty}</p>;
  const max = Math.max(1, ...rows.map((r) => finite(r.value)));
  return (
    <ul className="barlist" aria-label={label} data-tone={tone}>
      {rows.map((r) => (
        <li key={r.label} className="barlist-row">
          <span className="barlist-label">{r.label}</span>
          <span className="barlist-value">
            {format(r.value)}
            {r.note && <span className="barlist-note">{r.note}</span>}
          </span>
          <span className="barlist-track" aria-hidden="true">
            <span data-bar="" className="barlist-bar" style={{ width: `${Math.round((finite(r.value) / max) * 100)}%` }} />
          </span>
        </li>
      ))}
    </ul>
  );
}
