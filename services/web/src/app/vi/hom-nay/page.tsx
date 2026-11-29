import type { Metadata } from "next";
import Link from "next/link";
import { redirect } from "next/navigation";
import { getProfile } from "@/lib/identity";
import { cfg } from "@/lib/config";
import { hourLabel } from "@/lib/labels";
import { getViewer } from "@/lib/session";
import { todayInVietnam } from "@/lib/today";
import { getChart, getToday } from "@/lib/upstream";
import type { Birth } from "@/lib/types";
import { Guide } from "@/components/Guide";
import { ShareToday } from "@/components/ShareToday";
import { SubjectCard } from "@/components/SubjectCard";
import TodayPanel, { todayShareText } from "@/components/TodayPanel";

export const dynamic = "force-dynamic";
// Personal (from the owner's chart): never indexed.
export const metadata: Metadata = { title: "Vận hôm nay", robots: { index: false, follow: false } };

export default async function TodayPage() {
  const viewer = await getViewer();
  if (viewer.kind === "anon") redirect("/vi");
  const profile = await getProfile(viewer.token);
  if (!profile) redirect("/vi");
  const birth: Birth = { ...profile.birth, calendar: profile.calendar };
  const [chart, today] = await Promise.all([getChart(birth), getToday(birth, todayInVietnam())]);
  return (
    <main className="wide today-page">
      <div className="page-head">
        <h1 className="h-display">Vận hôm nay</h1>
        <p className="page-actions">
          <Link href="/vi/la-so" className="tag">
            Xem lá số
          </Link>
          <Link href="/vi/hoi" className="btn btn-sm">
            Hỏi thầy về hôm nay
          </Link>
        </p>
      </div>
      <SubjectCard birth={profile.birth} hour={hourLabel(chart.hourBranch)} editable={!profile.locked} compact />
      <TodayPanel today={today} />
      <Guide page="today" />
      <ShareToday text={todayShareText(today)} url={`${cfg().webOrigin}/vi`} />
    </main>
  );
}
