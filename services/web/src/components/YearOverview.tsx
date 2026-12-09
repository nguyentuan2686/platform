"use client";

import Link from "next/link";
import { useEffect, useState, type ReactNode } from "react";
import { topicLabel } from "@/lib/topics";
import { YEAR_ASK } from "@/lib/year2027";
import { parseYearOverview, type YearOverview as Overview } from "@/lib/yearOverview";

/**
 * The personal part of the static /vi/tu-vi-2027 page. The server HTML holds `children` (the
 * zodiac grid, for crawlers and anonymous viewers); after hydration this asks /api/year/<year> and,
 * for a viewer with a saved chart, shows their own year instead: six areas with the computed level,
 * its line and reasons (no model, nothing charged). Anything else keeps the grid.
 */
export function YearOverview({ year, children }: { year: number; children: ReactNode }) {
  const [overview, setOverview] = useState<Overview | null>(null);

  useEffect(() => {
    let live = true;
    fetch(`/api/year/${year}`, { cache: "no-store" })
      .then(async (res) => (res.status === 200 ? parseYearOverview(await res.json()) : null))
      .then((o) => {
        if (live) setOverview(o);
      })
      .catch(() => {
        /* catch-ok: browser side, no log to write to; the generic grid stays */
      });
    return () => {
      live = false;
    };
  }, [year]);

  if (!overview) return <>{children}</>;
  return (
    <section className="year-own" aria-label={`Năm ${overview.year} của con`}>
      <h2>
        Năm {overview.year}
        {overview.can_chi ? ` (${overview.can_chi})` : ""} của con
      </h2>
      {overview.flow_palace && (
        <p>
          Năm {overview.year}, lưu niên của con đi vào cung {overview.flow_palace}.
        </p>
      )}
      <ul className="year-areas">
        {overview.areas.map((a) => (
          <li key={a.topic} className="year-area">
            <h3>
              {topicLabel(a.topic) || a.topic}: <span className={`year-level year-level-${a.level}`}>{a.level_vi}</span>
            </h3>
            <p>{a.summary}</p>
            {a.reasons.map((r) => (
              <p key={r} className="fine">
                {r}
              </p>
            ))}
          </li>
        ))}
      </ul>
      <p className="inline-cta">
        <Link href={YEAR_ASK} className="btn" prefetch={false}>
          Hỏi thầy sâu hơn về năm {overview.year}
        </Link>
      </p>
    </section>
  );
}
