import type { Metadata } from "next";
import Link from "next/link";
import { notFound } from "next/navigation";
import { degradeOrThrow } from "@/lib/degrade";
import { getProfile, getRelative, getShare, listRelatives, type Relative, type ShareLink } from "@/lib/identity";
import { FAMILY_BUY } from "@/lib/qaText";
import { relativeName } from "@/lib/relatives";
import { shareUrl, summaryLine } from "@/lib/shareText";
import { getViewer } from "@/lib/session";
import { getBasicReading, getChart } from "@/lib/upstream";
import { hourLabel } from "@/lib/labels";
import type { BasicReading, Birth } from "@/lib/types";
import Board from "@/components/Board";
import Dialogue from "@/components/Dialogue";
import { NeedChart } from "@/components/NeedChart";
import { PalaceGlossary } from "@/components/PalaceGlossary";
import { SharePanel } from "@/components/SharePanel";
import { SubjectCard } from "@/components/SubjectCard";

export const dynamic = "force-dynamic";
// The owner's chart (or a saved relative's): personal, never indexed.
export const metadata: Metadata = { title: "Lá số của con", robots: { index: false, follow: false } };

type Search = Promise<Record<string, string | string[] | undefined>>;

/** The active public link; trouble with identity hides the panel state (shows "create"), never the chart. */
async function activeShare(token: string): Promise<ShareLink | null> {
  try {
    return await getShare(token);
  } catch (e) {
    degradeOrThrow(e, "share-state");
    return null;
  }
}

/** The reading; a slow or down reading-tuvi (logged) leaves the chart on screen with a retry note. */
async function readingOrNull(birth: Birth): Promise<BasicReading | null> {
  try {
    return await getBasicReading(birth);
  } catch (e) {
    degradeOrThrow(e, "basic-reading");
    return null;
  }
}

/** The account's relatives for the picker; trouble listing them (logged) only hides the picker. */
async function relativesOrNull(token: string): Promise<Relative[] | null> {
  try {
    return await listRelatives(token);
  } catch (e) {
    degradeOrThrow(e, "chart-relatives");
    return null;
  }
}

const chartHref = (id: string | null) => (id ? `/vi/la-so?nguoi=${id}` : "/vi/la-so");

/** "Lá số của: Tôi / <tên> (<quan hệ>)": links (only the relative's id in the URL), the one on screen marked. */
function ChartOf({ relatives, current }: { relatives: Relative[]; current: string | null }) {
  return (
    <nav className="chart-of" aria-label="Lá số của">
      <span className="chart-of-h" aria-hidden="true">
        Lá số của:
      </span>
      <Link href={chartHref(null)} className="tag" aria-current={current === null ? "page" : undefined}>
        Tôi
      </Link>
      {relatives.map((r) => (
        <Link key={r.id} href={chartHref(r.id)} className="tag" aria-current={current === r.id ? "page" : undefined}>
          {relativeName(r)}
        </Link>
      ))}
    </nav>
  );
}

/**
 * Desktop: the board, who it is for and the glossary on the left; the reading by topic on the
 * right, scrolling inside a column as tall as the left one. Mobile: the same, stacked.
 *
 * `?nguoi=<id>` (accounts only) shows a saved relative's chart instead, for free: the web reads their
 * birth from identity by id and sends it in the body, as for the owner's own. An id that is not this
 * account's is not found. Guests have no relatives: the parameter is ignored for them.
 */
export default async function ChartPage({ searchParams }: { searchParams?: Search }) {
  const sp = (await searchParams) ?? {};
  const viewer = await getViewer();
  const why = "Ta cần ngày giờ sinh để an sao 12 cung cho con.";
  if (viewer.kind === "anon") return <NeedChart title="Lá số tử vi" why={why} />;
  const account = viewer.kind === "account";
  const relativeId = account && typeof sp.nguoi === "string" && sp.nguoi !== "" ? sp.nguoi : null;
  const [relatives, relative] = await Promise.all([
    account ? relativesOrNull(viewer.token) : null,
    relativeId ? getRelative(viewer.token, relativeId) : null,
  ]);
  if (relativeId && !relative) notFound();

  const profile = relative ? null : await getProfile(viewer.token);
  const subject = relative
    ? { birth: relative.birth, calendar: relative.calendar, name: relative.label, editable: false }
    : profile && { birth: profile.birth, calendar: profile.calendar, name: undefined, editable: !profile.locked };
  if (!subject) return <NeedChart title="Lá số tử vi" why={why} />;
  const birth: Birth = { ...subject.birth, calendar: subject.calendar };
  const pass = viewer.kind === "account" ? viewer.entitlements.pass : null;
  const hasPass = pass !== null && Date.parse(pass.ends_at) > Date.now();
  const family = viewer.kind === "account" && viewer.entitlements.features.includes("family");
  const [chart, reading] = await Promise.all([getChart(birth), readingOrNull(birth)]);
  // The public link shares the owner's own chart only.
  const share = relative ? null : await activeShare(viewer.token);
  const here = chartHref(relative ? relative.id : null);
  return (
    <main className="wide chart-page">
      <div className="page-head">
        <h1 className="h-display">{relative ? `Lá số của ${relativeName(relative)}` : "Lá số tử vi"}</h1>
        <p className="page-actions">
          {/* Vận hôm nay is the owner's own day: never offered on a relative's chart. */}
          {!relative && (
            <Link href="/vi/hom-nay" className="tag">
              Xem vận hôm nay
            </Link>
          )}
          <Link href={relative ? `/vi/hoi?nguoi=${relative.id}` : "/vi/hoi"} className="btn btn-sm">
            Hỏi thầy về lá số này
          </Link>
        </p>
      </div>
      {relatives && relatives.length > 0 && <ChartOf relatives={relatives} current={relative ? relative.id : null} />}
      <div className="split">
        <div className="split-left">
          <SubjectCard birth={subject.birth} hour={hourLabel(chart.hourBranch)} editable={subject.editable} name={subject.name} />
          <Board chart={chart} />
          {reading && !relative && (
            <SharePanel share={share} summary={summaryLine(reading)} url={share ? shareUrl(share.share_id) : ""} />
          )}
          {reading && <PalaceGlossary sections={reading.sections} />}
          {/* A relative is asked with the Gia đình pass only (a year pass does not pay for them). */}
          {relative
            ? !family && (
                <p className="inline-cta">
                  <Link href={FAMILY_BUY.href}>Hỏi thầy theo lá số riêng của {relative.label} với gói Gia đình.</Link>
                </p>
              )
            : !hasPass && (
                <p className="inline-cta">
                  <Link href="/vi/mua">Hỏi sâu hơn mỗi ngày với thẻ năm, hỏi không giới hạn.</Link>
                </p>
              )}
        </div>
        <div className="split-right">
          <div className="split-scroll">
            {reading ? (
              <Dialogue sections={reading.sections} />
            ) : (
              <div className="reading-wait" role="status">
                <p>Lão Thiên Cơ đang soạn lời luận cho lá số này, mất chừng vài giây.</p>
                <Link href={here} className="btn btn-sm" prefetch={false}>
                  Tải lại để đọc lời luận
                </Link>
              </div>
            )}
          </div>
        </div>
      </div>
    </main>
  );
}
