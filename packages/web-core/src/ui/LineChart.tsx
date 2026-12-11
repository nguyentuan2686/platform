import { useId } from "react";
import { dayLabel, formatCount, type SeriesPoint } from "../adminFormat";
import { areaPath, linePath, niceMax } from "../chartMath";

export type ChartTone = "gold" | "red" | "jade" | "paper";
export type ChartSeries = { name: string; tone: ChartTone; points: readonly SeriesPoint[] };

const W = 600;
const H = 160;

/** Day labels under a chart: the first, middle and last day. */
export function ChartAxis({ days }: { days: readonly string[] }) {
  if (days.length === 0) return null;
  const picks = days.length > 2 ? [days[0], days[Math.floor((days.length - 1) / 2)], days[days.length - 1]] : days;
  return (
    <div className="chart-axis" aria-hidden="true">
      {picks.map((d, i) => (
        <span key={`${d}-${i}`}>{dayLabel(d)}</span>
      ))}
    </div>
  );
}

/** The figures of a chart as a table for screen readers (visually hidden). */
export function ChartTable({
  title,
  series,
  format,
}: {
  title: string;
  series: readonly { name: string; points: readonly SeriesPoint[] }[];
  format: (n: number) => string;
}) {
  const days = series[0]?.points.map((p) => p.day) ?? [];
  return (
    <table className="sr-only">
      <caption>{title}</caption>
      <thead>
        <tr>
          <th scope="col">Ngày</th>
          {series.map((s) => (
            <th key={s.name} scope="col">
              {s.name}
            </th>
          ))}
        </tr>
      </thead>
      <tbody>
        {days.map((day, i) => (
          <tr key={day}>
            <th scope="row">{dayLabel(day)}</th>
            {series.map((s) => (
              <td key={s.name}>{format(s.points[i]?.value ?? 0)}</td>
            ))}
          </tr>
        ))}
      </tbody>
    </table>
  );
}

/**
 * A 30-day line chart, server-rendered inline SVG (no chart library): one line per series, the first one filled
 * underneath, a legend with each series' latest value, the scale's top value, three day labels, a native tooltip per
 * day, and the figures again as a visually hidden table.
 */
export function LineChart({
  title,
  series,
  format = formatCount,
}: {
  title: string;
  series: readonly ChartSeries[];
  format?: (n: number) => string;
}) {
  const gradId = useId().replace(/:/g, "");
  const max = niceMax(Math.max(0, ...series.flatMap((s) => s.points.map((p) => (Number.isFinite(p.value) ? p.value : 0)))));
  const days = series[0]?.points.map((p) => p.day) ?? [];
  const slot = days.length ? W / days.length : W;
  return (
    <figure className="chart">
      <figcaption className="chart-head">
        <span className="chart-title">{title}</span>
        <span className="chart-legend">
          {series.map((s) => (
            <span key={s.name} className="chart-key" data-tone={s.tone}>
              {s.name}
            </span>
          ))}
        </span>
      </figcaption>
      <div className="chart-plot">
        <span className="chart-max" aria-hidden="true">
          {format(max)}
        </span>
        <svg role="img" aria-label={title} viewBox={`0 0 ${W} ${H}`} preserveAspectRatio="none" className="chart-svg">
          <title>{title}</title>
          <defs>
            <linearGradient id={gradId} x1="0" y1="0" x2="0" y2="1">
              <stop offset="0" stopColor="currentColor" stopOpacity="0.28" />
              <stop offset="1" stopColor="currentColor" stopOpacity="0" />
            </linearGradient>
          </defs>
          <line className="chart-grid" x1="0" x2={W} y1={H / 2} y2={H / 2} />
          <line className="chart-grid" x1="0" x2={W} y1="0.5" y2="0.5" />
          <line className="chart-base" x1="0" x2={W} y1={H - 0.5} y2={H - 0.5} />
          {series[0] && (
            <path
              className="chart-area"
              data-tone={series[0].tone}
              d={areaPath(series[0].points.map((p) => p.value), W, H, max)}
              fill={`url(#${gradId})`}
            />
          )}
          {series.map((s) => (
            <path key={s.name} data-series={s.name} data-tone={s.tone} className="chart-line" d={linePath(s.points.map((p) => p.value), W, H, max)} />
          ))}
          {days.map((day, i) => (
            <rect key={day} className="chart-hit" x={i * slot} y="0" width={slot} height={H}>
              <title>{`${dayLabel(day)}: ${series.map((s) => `${s.name} ${format(s.points[i]?.value ?? 0)}`).join(", ")}`}</title>
            </rect>
          ))}
        </svg>
      </div>
      <ChartAxis days={days} />
      <ChartTable title={title} series={series} format={format} />
    </figure>
  );
}
