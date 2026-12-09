import type { Metadata } from "next";
import Link from "next/link";
import { degradeOrThrow } from "@/lib/degrade";
import { getProfile, getShare, type ShareLink } from "@/lib/identity";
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
// The owner's chart: personal, never indexed.
export const metadata: Metadata = { title: "Lá số của con", robots: { index: false, follow: false } };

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

/**
 * Desktop: the board, who it is for and the glossary on the left; the reading by topic on the
 * right, scrolling inside a column as tall as the left one. Mobile: the same, stacked.
 */
export default async function ChartPage() {
  const viewer = await getViewer();
  const why = "Ta cần ngày giờ sinh để an sao 12 cung cho con.";
  if (viewer.kind === "anon") return <NeedChart title="Lá số tử vi" why={why} />;
  const profile = await getProfile(viewer.token);
  if (!profile) return <NeedChart title="Lá số tử vi" why={why} />;
  const birth: Birth = { ...profile.birth, calendar: profile.calendar };
  const pass = viewer.kind === "account" ? viewer.entitlements.pass : null;
  const hasPass = pass !== null && Date.parse(pass.ends_at) > Date.now();
  const [chart, reading] = await Promise.all([getChart(birth), readingOrNull(birth)]);
  const share = await activeShare(viewer.token);
  return (
    <main className="wide chart-page">
      <div className="page-head">
        <h1 className="h-display">Lá số tử vi</h1>
        <p className="page-actions">
          <Link href="/vi/hom-nay" className="tag">
            Xem vận hôm nay
          </Link>
          <Link href="/vi/hoi" className="btn btn-sm">
            Hỏi thầy về lá số này
          </Link>
        </p>
      </div>
      <div className="split">
        <div className="split-left">
          <SubjectCard birth={profile.birth} hour={hourLabel(chart.hourBranch)} editable={!profile.locked} />
          <Board chart={chart} />
          {reading && (
            <SharePanel share={share} summary={summaryLine(reading)} url={share ? shareUrl(share.share_id) : ""} />
          )}
          {reading && <PalaceGlossary sections={reading.sections} />}
          {!hasPass && (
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
                <Link href="/vi/la-so" className="btn btn-sm" prefetch={false}>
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
