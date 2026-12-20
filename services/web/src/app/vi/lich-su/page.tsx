import type { Metadata } from "next";
import Link from "next/link";
import { DeleteHistory } from "@/components/DeleteHistory";
import { degradeOrThrow } from "@/lib/degrade";
import { formatDateVn } from "@/lib/format";
import { freeQuota, listReadings, type QaReadingSummary } from "@/lib/qa";
import { qaStatusLabel } from "@/lib/qaText";
import { canContinue, isRefused } from "@/lib/history";
import { readOnLine } from "@/lib/relatives";
import { getViewer } from "@/lib/session";
import { TOPICS } from "@/lib/topics";

export const dynamic = "force-dynamic";
export const metadata: Metadata = { title: "Bài đã hỏi", robots: { index: false, follow: false } };

/** Free questions left today, for the free threads' follow-ups; quota trouble offers none (logged). */
async function freeLeftOf(token: string): Promise<number> {
  try {
    return (await freeQuota(token)).remaining;
  } catch (e) {
    degradeOrThrow(e, "free-quota");
    return 0;
  }
}

function Row({ r, freeLeft }: { r: QaReadingSummary; freeLeft: number }) {
  const topic = TOPICS.find((t) => t.code === r.topic);
  return (
    <li>
      <Link href={`/vi/hoi/${r.reading_id}`} className="history-row">
        <span className="topic-glyph" aria-hidden="true">
          {topic?.glyph}
        </span>
        <span className="history-text">
          <span className="t">{topic?.label}</span>
          {r.question_preview && <span className="q">{r.question_preview}</span>}
          {r.relative && <span className="w">{readOnLine(r.relative)}</span>}
          <span className="s">
            {formatDateVn(r.created_at)} · {r.kind === "PAID" ? "Lượt" : "Miễn phí"}
            {canContinue(r, freeLeft) && ` · Còn ${r.follow_ups_left} câu nối tiếp`}
          </span>
        </span>
        <span className="r">{qaStatusLabel(r.status)}</span>
      </Link>
    </li>
  );
}

export default async function HistoryPage() {
  const viewer = await getViewer();
  // Without a session there is nothing yet: the empty state, not a login wall (a guest has history too).
  const readings: QaReadingSummary[] = viewer.kind === "anon" ? [] : (await listReadings(viewer.token)).readings;
  const answered = readings.filter((r) => !isRefused(r));
  const refused = readings.filter(isRefused);
  const freeLeft = viewer.kind !== "anon" && answered.some((r) => r.kind === "FREE" && r.follow_ups_left > 0) ? await freeLeftOf(viewer.token) : 0;
  return (
    <main className="history">
      <h1 className="h-display">Bài đã hỏi</h1>
      {readings.length === 0 ? (
        <>
          <p className="lead">Con chưa hỏi câu nào.</p>
          <Link href="/vi/hoi" className="btn">
            Hỏi thầy
          </Link>
        </>
      ) : (
        <>
          {answered.length > 0 && (
            <ul className="history-list">
              {answered.map((r) => (
                <Row key={r.reading_id} r={r} freeLeft={freeLeft} />
              ))}
            </ul>
          )}
          {/* Declined questions stay listed (they were asked) but apart, folded, never mixed with the answers. */}
          {refused.length > 0 && (
            <details className="history-refused">
              <summary>Câu ta không luận ({refused.length})</summary>
              <ul className="history-list">
                {refused.map((r) => (
                  <Row key={r.reading_id} r={r} freeLeft={freeLeft} />
                ))}
              </ul>
            </details>
          )}
          <DeleteHistory />
        </>
      )}
    </main>
  );
}
