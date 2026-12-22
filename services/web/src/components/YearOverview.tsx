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
  const lunarName = overview.lunar_can_chi || String(overview.year);
  const beforeTet = overview.lunar_year !== null && overview.lunar_year < overview.year;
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
      {beforeTet && (
        <p className="fine">
          Chưa tới Tết nên thầy vẫn xem theo năm {lunarName}. Sau Tết, trang này chuyển sang năm {overview.can_chi}.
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
      {overview.thai_tue.length > 0 && (
        <section className="year-part" aria-label={`Thái Tuế năm ${lunarName}`}>
          <h3>Thái Tuế năm {lunarName}</h3>
          <ul className="year-areas">
            {overview.thai_tue.map((s) => (
              <li key={s.star} className="year-area">
                <h4>
                  {upperFirst(s.name_vi)} ở cung {s.palace}
                </h4>
                {s.text && <p>{s.text}</p>}
              </li>
            ))}
          </ul>
        </section>
      )}
      {overview.folk && (
        <section className="year-part" aria-label={`Hạn theo tuổi năm ${lunarName}`}>
          <h3>Hạn theo tuổi năm {lunarName}</h3>
          {overview.folk.intro && <p>{overview.folk.intro}</p>}
          <ul className="year-areas">
            {overview.folk.items.map((i) => (
              <li key={i.kind} className="year-area">
                <h4>{i.label}</h4>
                <p>{i.text}</p>
              </li>
            ))}
          </ul>
          <p className="fine">Theo cách xem tuổi dân gian, không thuộc Tử Vi Đẩu Số.</p>
        </section>
      )}
      <p className="inline-cta">
        <Link href={YEAR_ASK} className="btn" prefetch={false}>
          Hỏi thầy sâu hơn về năm {overview.year}
        </Link>
      </p>
    </section>
  );
}

const upperFirst = (s: string) => s.charAt(0).toUpperCase() + s.slice(1);
