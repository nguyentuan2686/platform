import Link from "next/link";
import { useId } from "react";
import { formatDelta } from "../adminFormat";

export type StatDelta = {
  current: number | null | undefined;
  previous: number | null | undefined;
  /** What it is compared with, e.g. "so với 30 ngày trước". */
  label: string;
  /** Which direction is good news; a cost or a backlog is better when it falls. Default "up". */
  goodWhen?: "up" | "down";
};

/**
 * A KPI card: label, big figure (already formatted) with a caption, small window figures, and the change against the
 * previous period. `error` replaces the figures (one upstream down must not blank the page). A role="group" named by
 * the label, so the card reads as one unit; with `href` the label links to the detail.
 */
export function StatCard({
  label,
  value,
  caption,
  parts = [],
  delta,
  href,
  error,
  tone,
}: {
  label: string;
  value?: string;
  caption?: string;
  parts?: readonly { label: string; value: string }[];
  delta?: StatDelta;
  href?: string;
  error?: string;
  /** "alert" draws attention (e.g. questions waiting for an answer). */
  tone?: "alert";
}) {
  const id = useId();
  const d = delta ? formatDelta(delta.current, delta.previous) : null;
  const good = d && d.dir !== "flat" ? (d.dir === (delta?.goodWhen ?? "up") ? "true" : "false") : undefined;
  return (
    <div role="group" aria-labelledby={id} className="kpi" data-tone={tone}>
      <h3 id={id} className="kpi-label">
        {href ? <Link href={href}>{label}</Link> : label}
      </h3>
      {error ? (
        <p className="kpi-error">{error}</p>
      ) : (
        <>
          <p className="kpi-value">
            {value ?? "—"}
            {caption && <span className="kpi-caption">{caption}</span>}
          </p>
          {d && delta && (
            <p className="kpi-delta" data-dir={d.dir} data-good={good}>
              <b>{d.text}</b> <span>{delta.label}</span>
            </p>
          )}
          {parts.length > 0 && (
            <dl className="kpi-parts">
              {parts.map((p) => (
                <div key={p.label}>
                  <dt>{p.label}</dt>
                  <dd>{p.value}</dd>
                </div>
              ))}
            </dl>
          )}
        </>
      )}
    </div>
  );
}
