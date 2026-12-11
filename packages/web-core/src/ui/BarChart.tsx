import { dayLabel, formatCount, type SeriesPoint } from "../adminFormat";
import { barRects, niceMax } from "../chartMath";
import { ChartAxis, ChartTable, type ChartTone } from "./LineChart";

const W = 600;
const H = 160;

/**
 * A 30-day bar chart (e.g. revenue per day), inline SVG: one bar per day with a native tooltip, the scale's top value,
 * three day labels and a visually hidden table of the figures. `total` is shown next to the title when given.
 */
export function BarChart({
  title,
  points,
  format = formatCount,
  tone = "gold",
  total,
}: {
  title: string;
  points: readonly SeriesPoint[];
  format?: (n: number) => string;
  tone?: ChartTone;
  total?: string;
}) {
  const values = points.map((p) => p.value);
  const max = niceMax(Math.max(0, ...values.map((v) => (Number.isFinite(v) ? v : 0))));
  const rects = barRects(values, W, H, max, 0.3);
  return (
    <figure className="chart">
      <figcaption className="chart-head">
        <span className="chart-title">{title}</span>
        {total && <span className="chart-total">{total}</span>}
      </figcaption>
      <div className="chart-plot">
        <span className="chart-max" aria-hidden="true">
          {format(max)}
        </span>
        <svg role="img" aria-label={title} viewBox={`0 0 ${W} ${H}`} preserveAspectRatio="none" className="chart-svg">
          <title>{title}</title>
          <line className="chart-grid" x1="0" x2={W} y1={H / 2} y2={H / 2} />
          <line className="chart-grid" x1="0" x2={W} y1="0.5" y2="0.5" />
          <line className="chart-base" x1="0" x2={W} y1={H - 0.5} y2={H - 0.5} />
          {rects.map((r, i) => (
            <rect key={points[i].day} data-day={points[i].day} data-tone={tone} className="chart-bar" x={r.x} y={r.y} width={r.width} height={r.height}>
              <title>{`${dayLabel(points[i].day)}: ${format(points[i].value)}`}</title>
            </rect>
          ))}
        </svg>
      </div>
      <ChartAxis days={points.map((p) => p.day)} />
      <ChartTable title={title} series={[{ name: title, points }]} format={format} />
    </figure>
  );
}
