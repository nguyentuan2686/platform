import type { Metadata } from "next";
import Link from "next/link";
import { cookies } from "next/headers";
import { Guide } from "@/components/Guide";
import { QaAsk } from "@/components/QaAsk";
import { Sage } from "@/components/Sage";
import { SubjectCard } from "@/components/SubjectCard";
import { degradeOrThrow } from "@/lib/degrade";
import { getProfile, type Entitlements, type Profile } from "@/lib/identity";
import { hourLabel } from "@/lib/labels";
import { freeQuota } from "@/lib/qa";
import { AI_CONSENT_COOKIE } from "@/lib/qaRoute";
import { getViewer } from "@/lib/session";
import { TOPICS } from "@/lib/topics";
import { ASK_PRESETS } from "@/lib/year2027";
import { getChart } from "@/lib/upstream";

export const dynamic = "force-dynamic";
export const metadata: Metadata = { title: "Hỏi thầy", robots: { index: false, follow: false } };

/** An admin account, a credit, or a pass that is running and still has questions (null = unlimited). */
function canPayFor(e: Entitlements): boolean {
  if (e.admin === true) return true;
  const pass = e.pass;
  const passOk = pass !== null && Date.parse(pass.ends_at) > Date.now() && (pass.questions_left === null || pass.questions_left > 0);
  return e.credits > 0 || passOk;
}

function NeedChart() {
  return (
    <main className="ask-page">
      <Sage mood="greet" className="ask-sage" />
      <h1 className="h-display">Con lập lá số trước đã.</h1>
      <p className="lead">Ta cần ngày giờ sinh của con để xem cung, sao rồi mới luận được.</p>
      <Link href="/vi" className="btn">
        Lập lá số
      </Link>
    </main>
  );
}

/** The hour label for "Người xem"; chart trouble hides the card (logged), never the ask form. */
async function hourOf(profile: Profile): Promise<string | null> {
  try {
    return hourLabel((await getChart({ ...profile.birth, calendar: profile.calendar })).hourBranch);
  } catch (e) {
    degradeOrThrow(e, "ask-subject");
    return null;
  }
}

type SearchParams = Promise<Record<string, string | string[] | undefined>>;

export default async function AskPage({ searchParams }: { searchParams: SearchParams }) {
  const q = (await searchParams) ?? {};
  const one = (v: string | string[] | undefined) => (typeof v === "string" ? v : "");
  const presetTopic = TOPICS.find((t) => t.code === one(q["chu-de"]))?.code;
  const presetQuestion = ASK_PRESETS[one(q.hoi)];
  const viewer = await getViewer();
  if (viewer.kind === "anon") return <NeedChart />;
  // Profile trouble (identity slow or down) still shows the ask form, without the "Người xem" card:
  // the page never opens on the error screen for it, and a question without a chart gets no_profile.
  let profile: Profile | null | undefined;
  try {
    profile = await getProfile(viewer.token);
  } catch (e) {
    degradeOrThrow(e, "ask-profile");
  }
  if (profile === null) return <NeedChart />;

  let freeLeft = 0;
  try {
    freeLeft = (await freeQuota(viewer.token)).remaining;
  } catch (e) {
    degradeOrThrow(e, "free-quota"); // quota trouble: free asks are offered as used up (logged); a bug rethrows
  }
  const hour = profile ? await hourOf(profile) : null;
  const needsConsent = (await cookies()).get(AI_CONSENT_COOKIE)?.value !== "1";
  return (
    <main className="wide ask-page">
      <div className="page-head">
        <h1 className="h-display">Con muốn hỏi về điều gì?</h1>
        <p className="page-actions">
          <Link href="/vi/la-so" className="tag">
            Xem lá số
          </Link>
          <Link href="/vi/lich-su" className="tag">
            Bài đã hỏi
          </Link>
        </p>
      </div>
      <QaAsk
        canPay={viewer.kind === "account" && canPayFor(viewer.entitlements)}
        unlimited={viewer.kind === "account" && viewer.entitlements.admin === true}
        freeLeft={freeLeft}
        needsConsent={needsConsent}
        isGuest={viewer.kind === "guest"}
        initialTopic={presetTopic}
        initialQuestion={presetQuestion}
        context={hour && profile ? <SubjectCard birth={profile.birth} hour={hour} editable={false} compact /> : null}
      />
      <Guide page="ask" />
    </main>
  );
}
