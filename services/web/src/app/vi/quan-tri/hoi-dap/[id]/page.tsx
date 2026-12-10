import type { Metadata } from "next";
import { notFound } from "next/navigation";
import { logRefusalOrThrow } from "@/lib/degrade";
import { formatDateTimeVn } from "@/lib/format";
import { UpstreamProblem } from "@/lib/http";
import { adminQaThread, type AdminQaThread } from "@/lib/qaAdmin";
import { topicLabel } from "@/lib/topics";
import { AdminShell } from "@platform/web-core/ui/AdminShell";
import { ADMIN_NAV_LABEL, ADMIN_SECTIONS, requireAdmin } from "../../admin";
import { ReviewForm } from "../ReviewForm";
import { KIND_LABEL, SOURCE_LABEL, statusLabel, took } from "../labels";

export const dynamic = "force-dynamic";
export const metadata: Metadata = { title: "Cuộc hỏi đáp · Quản trị", robots: { index: false, follow: false } };

const ID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

async function load(accountId: string, id: string): Promise<AdminQaThread | { error: string }> {
  try {
    return await adminQaThread(accountId, id);
  } catch (e) {
    if (e instanceof UpstreamProblem && e.status === 404) notFound();
    logRefusalOrThrow(e, "admin-qa-thread");
    if (e instanceof UpstreamProblem && e.status === 401) return { error: "reading-tuvi từ chối admin token." };
    return { error: "reading-tuvi chưa trả lời, thử lại sau." };
  }
}

/** One reading's full thread (no birth data, chart or asker) with the owner's "Tốt / Kém" and note. */
export default async function AdminQaThreadPage({ params }: { params: Promise<{ id: string }> }) {
  const { accountId } = await requireAdmin();
  const { id } = await params;
  if (!ID.test(id)) notFound();
  const t = await load(accountId, id);

  return (
    <AdminShell
      sections={ADMIN_SECTIONS.filter((s) => s.key !== "qa")}
      extra={[{ label: "‹ Danh sách hỏi đáp", href: "/vi/quan-tri/hoi-dap" }]}
      label={ADMIN_NAV_LABEL}
    >
      {"error" in t ? (
        <p className="field-error" role="alert">
          {t.error}
        </p>
      ) : (
        <>
          <h1 className="h-display">{topicLabel(t.topic) || t.topic}</h1>
          <p className="s qa-meta">
            {KIND_LABEL[t.kind]} · {SOURCE_LABEL[t.source]} · {statusLabel(t.status)} · prompt{" "}
            {t.prompt_version === null ? "không rõ" : `v${t.prompt_version}`} · {formatDateTimeVn(t.created_at)}
          </p>
          {t.refusal_reason && <p className="s qa-meta">Lý do từ chối: {t.refusal_reason}</p>}

          <ol className="qa-thread">
            {t.turns.map((m) => (
              <li key={m.seq} className="qa-turn">
                <p className="qa-q">
                  <b>Hỏi{m.seq > 0 ? ` thêm ${m.seq}` : ""}:</b> {m.question ?? "(không đọc được)"}
                </p>
                {m.answer === null ? (
                  <p className="s">Chưa có câu trả lời.</p>
                ) : (
                  <>
                    <p className="s">
                      Đáp · {m.source ? SOURCE_LABEL[m.source] : "?"}
                      {m.provider ? ` (${m.provider})` : ""} · sau {took(m.created_at, m.answered_at)}
                    </p>
                    <p className="qa-a">{m.answer}</p>
                  </>
                )}
              </li>
            ))}
          </ol>

          <h2 className="h-display tx-h">Đánh giá câu trả lời</h2>
          <ReviewForm readingId={t.reading_id} rating={t.review?.rating ?? null} note={t.review?.note ?? ""} />
        </>
      )}
    </AdminShell>
  );
}
