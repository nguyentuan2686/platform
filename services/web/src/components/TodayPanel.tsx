import type { ReactNode } from "react";
import { InkText } from "@/components/InkText";
import { levelLabel } from "@/lib/labels";
import type { TodayReading } from "@/lib/types";

const AREA_ORDER = ["CongViec", "DiLai", "TienBac", "SucKhoe"];
const AREA_GLYPH: Record<string, string> = { CongViec: "業", DiLai: "行", TienBac: "財", SucKhoe: "康" };
const rank = (area: string) => {
  const i = AREA_ORDER.indexOf(area);
  return i === -1 ? AREA_ORDER.length : i;
};

/** "29/11/2026" from "2026-11-29". */
export function solarDay(iso: string): string {
  const [y, m, d] = iso.split("-");
  return d && m && y ? `${d}/${m}/${y}` : iso;
}

/** What "Chia sẻ" sends: date and the four levels, no birth data. */
export function todayShareText(t: TodayReading): string {
  const areas = [...t.areas].sort((a, b) => rank(a.area) - rank(b.area));
  return `Vận hôm nay ${solarDay(t.date)} (${t.lunar} âm lịch) theo Lão Thiên Cơ: ${areas
    .map((a) => `${a.label} ${levelLabel(a.level).toLowerCase()}`)
    .join(", ")}.`;
}

/** Today's outlook: the sage's words on one side, the four areas as cards on the other (stacked on phones). */
export default function TodayPanel({ today, share }: { today: TodayReading; share?: ReactNode }) {
  const areas = [...today.areas].sort((a, b) => rank(a.area) - rank(b.area));
  return (
    <section className="today" aria-labelledby="today-title">
      <div className="today-words">
        <h2 id="today-title" className="h-display">
          Hôm nay{" "}
          <span className="today-lunar">
            {solarDay(today.date)} · {today.lunar} âm lịch · ngày {today.dayCanChi}
          </span>
        </h2>
        <div className="bubble today-bubble">
          <p>
            <InkText text={today.opening} />
          </p>
          <p>
            <InkText text={today.closing} delayTicks={today.opening.split(/\s+/).length + 6} />
          </p>
        </div>
        {share}
      </div>
      <ul className="today-areas">
        {areas.map((a) => (
          <li key={a.area} data-level={a.level}>
            <span className="area-glyph" aria-hidden="true">
              {AREA_GLYPH[a.area] ?? "運"}
            </span>
            <span className="area-name">{a.label}</span>
            <span className="level" data-level={a.level}>
              {levelLabel(a.level)}
            </span>
            <span className="area-line">{a.line}</span>
          </li>
        ))}
      </ul>
    </section>
  );
}
