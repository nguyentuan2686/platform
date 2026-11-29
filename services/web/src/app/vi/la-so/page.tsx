import type { Metadata } from "next";
import Link from "next/link";
import { redirect } from "next/navigation";
import { degradeOrThrow } from "@/lib/degrade";
import { getProfile, getShare, type ShareLink } from "@/lib/identity";
import { shareUrl, summaryLine } from "@/lib/shareText";
import { getViewer } from "@/lib/session";
import { getBasicReading, getChart } from "@/lib/upstream";
import { hourLabel } from "@/lib/labels";
import type { Birth } from "@/lib/types";
import Board from "@/components/Board";
import Dialogue from "@/components/Dialogue";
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

/**
 * Desktop: the board, who it is for and the glossary on the left; the reading by topic on the
 * right, scrolling inside a column as tall as the left one. Mobile: the same, stacked.
 */
export default async function ChartPage() {
  const viewer = await getViewer();
  if (viewer.kind === "anon") redirect("/vi");
  const profile = await getProfile(viewer.token);
  if (!profile) redirect("/vi");
  const birth: Birth = { ...profile.birth, calendar: profile.calendar };
  const pass = viewer.kind === "account" ? viewer.entitlements.pass : null;
  const hasPass = pass !== null && Date.parse(pass.ends_at) > Date.now();
  const [chart, reading] = await Promise.all([getChart(birth), getBasicReading(birth)]);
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
          <PalaceGlossary sections={reading.sections} />
          <SharePanel share={share} summary={summaryLine(reading)} url={share ? shareUrl(share.share_id) : ""} />
          {!hasPass && (
            <p className="house-ad">
              <Link href="/vi/mua">Hỏi sâu hơn mỗi ngày với thẻ năm, hỏi không giới hạn.</Link>
            </p>
          )}
        </div>
        <div className="split-right">
          <div className="split-scroll">
            <Dialogue sections={reading.sections} />
          </div>
        </div>
      </div>
    </main>
  );
}
