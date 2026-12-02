"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useId, useRef, useState, type ReactNode } from "react";
import { Sage } from "@/components/Sage";
import { FollowUpBox } from "@/components/FollowUpBox";
import { QaLive, QaResult } from "@/components/QaResult";
import { TopicGrid } from "@/components/TopicGrid";
import { SETTLED, useQaStream } from "@/components/useQaStream";
import type { Topic } from "@/lib/identity";
import { newUuid } from "@/lib/ids";
import type { QaKind } from "@/lib/qa";

const MIN = 5;
const MAX = 500;
const CONSENT_TEXT = "Con đồng ý gửi lá số ẩn danh và câu hỏi tới nhà cung cấp AI ở nước ngoài để luận giải.";

type Errors = { topic?: string; question?: string; consent?: string };

/**
 * The ask form of /vi/hoi: topic, question, the first-question AI consent, and the two ways to
 * ask (a credit, or a free chat). The answer streams from /api/qa/readings. One reading id per
 * distinct question: a double click or a retry after a dropped stream never charges twice.
 */
export function QaAsk({
  canPay,
  freeLeft,
  needsConsent,
  isGuest,
  context,
  initialTopic,
  initialQuestion,
}: {
  canPay: boolean;
  freeLeft: number;
  needsConsent: boolean;
  isGuest: boolean;
  context?: ReactNode;
  initialTopic?: Topic;
  initialQuestion?: string;
}) {
  const [topic, setTopic] = useState<Topic | "">(initialTopic ?? "");
  const [question, setQuestion] = useState(initialQuestion ?? "");
  const [consent, setConsent] = useState(false);
  const [errors, setErrors] = useState<Errors>({});
  const [asked, setAsked] = useState<{ question: string; kind: QaKind; id: string } | null>(null);
  const { view, start, reset } = useQaStream();
  const reading = useRef<{ key: string; id: string } | null>(null);
  const router = useRouter();
  const answerRef = useRef<HTMLDivElement | null>(null);
  const uid = useId();
  const qId = `${uid}-q`;
  const locked = view.phase === "streaming" || SETTLED.has(view.phase);

  async function submit(kind: QaKind) {
    const q = question.trim();
    const next: Errors = {};
    if (!topic) next.topic = "Con chọn một chủ đề.";
    if (q.length < MIN) next.question = `Câu hỏi cần ít nhất ${MIN} ký tự.`;
    if (needsConsent && !consent) next.consent = "Con cần đồng ý trước khi hỏi.";
    setErrors(next);
    if (Object.keys(next).length > 0 || !topic) return;

    // One id per distinct question: a retry replays the stored outcome, never a second charge.
    const key = `${kind}|${topic}|${q}`;
    if (reading.current?.key !== key) reading.current = { key, id: newUuid() };
    const id = reading.current.id;
    setAsked({ question: q, kind, id });
    // Phones stack the answer under the form: bring it into view.
    if (typeof window.matchMedia === "function" && window.matchMedia("(max-width: 899px)").matches) {
      requestAnimationFrame(() => answerRef.current?.scrollIntoView?.({ block: "start" }));
    }
    const res = await start("/api/qa/readings", {
      reading_id: id,
      kind,
      topic,
      question: q,
      ...(needsConsent ? { ai_consent: true } : {}),
    });
    if (res === null) return; // already sending
    // The header balance and the free count are read on the server: re-read them whenever they may have
    // moved. A refusal or redirect never uses a free chat or a credit; a free_quota failure means the
    // shown count is stale. An answer compiled from the knowledge base is not counted either, but the
    // page cannot tell it from a model answer before the re-read, so every "done" re-reads.
    if (res.phase === "done" || res.phase === "queued" || (res.phase === "failed" && res.reason === "free_quota")) {
      router.refresh();
    }
    // The id is spent when the server will not replay a usable answer for it.
    if (res.phase === "busy" || (res.phase === "failed" && /^reading_(conflict|refunded)$/.test(res.reason))) {
      reading.current = null;
    }
  }

  function another() {
    reset();
    reading.current = null;
    setAsked(null);
    setQuestion("");
    setErrors({});
  }

  const freeDisabled = freeLeft <= 0;
  return (
    <div className="qa-ask qa-split">
      <div className="qa-left">
      {context}
      <form
        onSubmit={(e) => {
          e.preventDefault();
        }}
        noValidate
      >
        <fieldset className="qa-fields" disabled={locked}>
          <div data-guide="topic">
          <TopicGrid value={topic} onChange={setTopic} describedBy={errors.topic ? `${uid}-et` : undefined} />
          </div>
          {errors.topic && (
            <p id={`${uid}-et`} className="field-error" role="alert">
              {errors.topic}
            </p>
          )}
          <div className="field" data-guide="question">
            <label htmlFor={qId}>Câu hỏi của con</label>
            <textarea
              id={qId}
              className="in"
              rows={4}
              maxLength={MAX}
              value={question}
              aria-invalid={errors.question ? true : undefined}
              aria-describedby={`${uid}-count${errors.question ? ` ${uid}-eq` : ""}`}
              onChange={(e) => setQuestion(e.target.value)}
            />
            <span id={`${uid}-count`} className="counter">
              {question.length}/{MAX}
            </span>
            {errors.question && (
              <p id={`${uid}-eq`} className="field-error" role="alert">
                {errors.question}
              </p>
            )}
          </div>
          {needsConsent && (
            <div className="field consent">
              <input
                id={`${uid}-consent`}
                type="checkbox"
                checked={consent}
                aria-invalid={errors.consent ? true : undefined}
                onChange={(e) => setConsent(e.target.checked)}
              />
              <label htmlFor={`${uid}-consent`}>{CONSENT_TEXT}</label>
              {errors.consent && (
                <p className="field-error" role="alert">
                  {errors.consent}
                </p>
              )}
            </div>
          )}
          {freeDisabled && !canPay && (
            <div className="qa-out" role="status">
              <p>Hôm nay con đã hỏi hết câu miễn phí. Nạp lượt để hỏi tiếp ngay, lượt lẻ không hết hạn.</p>
              <Link href={isGuest ? "/vi/dang-nhap?next=/vi/mua" : "/vi/mua"} className="btn">
                {isGuest ? "Đăng nhập và nạp lượt" : "Nạp lượt để hỏi tiếp"}
              </Link>
            </div>
          )}
          <div className="qa-buttons">
            {canPay && (
              <button type="button" className="btn" onClick={() => void submit("PAID")}>
                Dùng 1 lượt để hỏi
              </button>
            )}
            <button
              type="button"
              className={canPay ? "btn btn-ghost" : "btn"}
              disabled={freeDisabled}
              onClick={() => void submit("FREE")}
            >
              Hỏi miễn phí (còn {freeLeft} câu hôm nay)
            </button>
          </div>
          {canPay && <p className="fine">Kèm 2 câu hỏi nối tiếp trong cùng chủ đề.</p>}
        </fieldset>
      </form>
      {isGuest && !freeDisabled && (
        <p className="qa-login">
          <Link href="/vi/dang-nhap?next=/vi/hoi" className="tag">
            Đăng nhập để nạp lượt
          </Link>
        </p>
      )}
      {!isGuest && !canPay && !freeDisabled && (
        <p className="qa-login">
          <Link href="/vi/mua" className="tag">
            Nạp lượt
          </Link>
        </p>
      )}
      </div>
      <div className="qa-right" ref={answerRef}>
      {!asked && (
        <div className="qa-placeholder">
          <Sage mood="greet" className="qa-placeholder-sage" />
          <p>Con chọn chủ đề, viết câu hỏi bên cạnh rồi bấm hỏi. Lời ta sẽ hiện ở đây.</p>
        </div>
      )}

      <QaLive view={view} />
      {asked && <QaResult view={view} question={asked.question} readingId={asked.id} />}
      {asked && view.phase === "done" && asked.kind === "PAID" && view.followUpsLeft > 0 && (
        <FollowUpBox key={asked.id} readingId={asked.id} left={view.followUpsLeft} />
      )}
      {asked && SETTLED.has(view.phase) && (
        <button type="button" className="btn btn-ghost qa-another" onClick={another}>
          Hỏi câu khác
        </button>
      )}
      </div>
    </div>
  );
}
