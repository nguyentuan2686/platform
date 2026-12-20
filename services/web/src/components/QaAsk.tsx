"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useId, useRef, useState, type ReactNode } from "react";
import { Sage } from "@/components/Sage";
import { FollowUpBox } from "@/components/FollowUpBox";
import { QaLive, QaResult } from "@/components/QaResult";
import { TopicGrid } from "@/components/TopicGrid";
import { SETTLED, useQaStream, type QaView } from "@/components/useQaStream";
import { ADMIN_BALANCE } from "@/lib/adminBalance";
import type { Topic } from "@/lib/identity";
import { newUuid } from "@/lib/ids";
import { CREDIT_BUTTON } from "@/lib/pass";
import type { QaKind } from "@/lib/qa";
import { charCount, clampQuestion, CUT_NOTE, isSubmitKey, QUESTION_MAX, questionError } from "@/lib/qaInput";
import { TOPICS, topicLabel } from "@/lib/topics";

const CONSENT_TEXT = "Con đồng ý gửi lá số ẩn danh và câu hỏi tới nhà cung cấp AI ở nước ngoài để luận giải.";
/** Under the buttons: a free chat is a conversation too, and its follow-ups count as free questions. */
export const FREE_THREAD_NOTE = "Sau câu miễn phí con hỏi tiếp được 2 câu nữa, mỗi câu hỏi tiếp cũng tính là 1 câu miễn phí của hôm nay.";
/** Under the box on a computer (hidden on touch screens): the keyboard way to send. */
export const KEY_HINT = "Mẹo: bấm Ctrl + Enter (⌘ + Enter trên Mac) để gửi câu hỏi.";

/** The line under an answer whose question named another topic than the chip it was asked under. */
/** Why the answer is read under another topic than the chip the visitor picked. */
export function answeredUnder(topic: string, chip: string): string {
  return `Con chọn ${topicLabel(chip)}, nhưng câu này hỏi về ${topicLabel(topic)} nên ta xem theo ${topicLabel(topic)}.`;
}

type Errors = { topic?: string; question?: string; consent?: string };

/** One asked question on the page; `view` is kept once a newer question takes the live stream. */
type Thread = { id: string; question: string; kind: QaKind; chip: Topic; view?: QaView };

const isTopic = (t: string): t is Topic => TOPICS.some((x) => x.code === t);

/**
 * The ask form of /vi/hoi: topic, question, the first-question AI consent, and the two ways to
 * ask (a credit, or a free chat). The answer streams from /api/qa/readings. One reading id per
 * distinct question: a double click or a retry after a dropped stream never charges twice. The form
 * is locked only while an answer streams; once it is settled, another topic or question simply
 * starts a new conversation under it, and the earlier ones stay above (with their follow-ups).
 * When the server answers under another topic than the chip (the question named it), that chip is
 * highlighted and the answer says so. An admin (unlimited) is never offered the free ask, and an
 * account that can pay is not shown a dead "còn 0 câu" free button.
 */
export function QaAsk({
  canPay,
  freeLeft,
  needsConsent,
  isGuest,
  context,
  initialTopic,
  initialQuestion,
  unlimited = false,
  payLabel = CREDIT_BUTTON,
  payWarning = null,
}: {
  canPay: boolean;
  /** An admin account: the paid ask shows the unlimited balance instead of spending a credit. */
  unlimited?: boolean;
  /** The paid button: "Dùng thẻ tháng" while a pass pays, else "Dùng 1 lượt để hỏi" (lib/pass payWith). */
  payLabel?: string;
  /** Said before a credit is used because the pass ran out of questions. */
  payWarning?: string | null;
  freeLeft: number;
  needsConsent: boolean;
  isGuest: boolean;
  context?: ReactNode;
  initialTopic?: Topic;
  initialQuestion?: string;
}) {
  const [topic, setTopic] = useState<Topic | "">(initialTopic ?? "");
  const [question, setQuestion] = useState(initialQuestion ?? "");
  const [cut, setCut] = useState(false);
  const [consent, setConsent] = useState(false);
  const [errors, setErrors] = useState<Errors>({});
  const [threads, setThreads] = useState<Thread[]>([]);
  const { view, start } = useQaStream();
  const reading = useRef<{ key: string; id: string } | null>(null);
  const router = useRouter();
  const answerRef = useRef<HTMLDivElement | null>(null);
  const questionRef = useRef<HTMLTextAreaElement | null>(null);
  const uid = useId();
  const qId = `${uid}-q`;
  const locked = view.phase === "streaming";
  const current = threads.at(-1);

  async function submit(kind: QaKind) {
    const q = question.trim();
    const next: Errors = {};
    if (!topic) next.topic = "Con chọn một chủ đề.";
    const qError = questionError(q);
    if (qError) next.question = qError;
    if (needsConsent && !consent) next.consent = "Con cần đồng ý trước khi hỏi.";
    setErrors(next);
    if (Object.keys(next).length > 0 || !topic) return;

    // One id per distinct question: a retry replays the stored outcome, never a second charge.
    const key = `${kind}|${topic}|${q}`;
    const same = reading.current?.key === key;
    // The same question again once it is answered: nothing to send, it is right there.
    if (same && current && SETTLED.has(view.phase)) {
      scrollToAnswer();
      return;
    }
    const id = same && reading.current ? reading.current.id : newUuid();
    reading.current = { key, id };
    const asked: Thread = { id, question: q, kind, chip: topic };
    setThreads((ts) => {
      const last = ts.at(-1);
      if (last?.id === id) return [...ts.slice(0, -1), asked]; // a retry of the same question
      // a settled conversation stays as history; an unanswered attempt (busy, failed, dropped) goes
      const kept = last && SETTLED.has(view.phase) ? [...ts.slice(0, -1), { ...last, view }] : ts.slice(0, -1);
      return [...(last ? kept : []), asked];
    });
    scrollToAnswer();
    const res = await start(
      "/api/qa/readings",
      {
        reading_id: id,
        kind,
        topic,
        question: q,
        ...(needsConsent ? { ai_consent: true } : {}),
      },
      ({ topic: answered }) => {
        // The question named another topic: highlight it, and key a retry by what is now shown.
        if (answered && answered !== topic && isTopic(answered)) {
          setTopic(answered);
          if (reading.current?.id === id) reading.current = { key: `${kind}|${answered}|${q}`, id };
        }
      },
    );
    if (res === null) return; // already sending
    // The header balance and the free count are read on the server: re-read them whenever they may have
    // moved. A refusal or redirect never uses a free chat or a credit; a free_quota failure means the
    // shown count is stale. An answer compiled from the knowledge base is not counted either, but the
    // page cannot tell it from a model answer before the re-read, so every "done" re-reads.
    // A busy "limit" (a daily limit was reached) means the shown free count is stale too.
    if (
      res.phase === "done" ||
      res.phase === "queued" ||
      (res.phase === "failed" && res.reason === "free_quota") ||
      (res.phase === "busy" && res.reason === "limit")
    ) {
      router.refresh();
    }
    // The id is spent when the server will not replay a usable answer for it.
    if (res.phase === "busy" || (res.phase === "failed" && /^reading_(conflict|refunded)$/.test(res.reason))) {
      reading.current = null;
    }
  }

  function scrollToAnswer() {
    // Phones stack the answer under the form: bring the newest question into view.
    if (typeof window.matchMedia === "function" && window.matchMedia("(max-width: 899px)").matches) {
      requestAnimationFrame(() => answerRef.current?.querySelector(".qa-thread:last-of-type")?.scrollIntoView?.({ block: "start" }));
    }
  }

  /** "Hỏi câu khác": an empty question box, ready to type; the conversations so far stay. */
  function another() {
    setQuestion("");
    setCut(false);
    setErrors({});
    questionRef.current?.focus();
  }

  /** Typing or pasting: a paste over the limit is cut, and the box says so. */
  function type(value: string) {
    const c = clampQuestion(value);
    setQuestion(c.value);
    setCut(c.cut);
  }

  const freeDisabled = freeLeft <= 0;
  // An admin never uses free asks; an account that can pay gets no dead "còn 0 câu" button (FB10, FA8).
  const showFree = !unlimited && !(freeDisabled && canPay && !isGuest);
  /** The button Ctrl+Enter presses: the first one shown and enabled. */
  const primary: QaKind | null = canPay ? "PAID" : showFree && !freeDisabled ? "FREE" : null;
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
              ref={questionRef}
              className="in"
              rows={4}
              value={question}
              aria-invalid={errors.question ? true : undefined}
              aria-describedby={`${uid}-count${errors.question ? ` ${uid}-eq` : ""}`}
              onChange={(e) => type(e.target.value)}
              onKeyDown={(e) => {
                if (primary && isSubmitKey(e)) {
                  e.preventDefault();
                  void submit(primary);
                }
              }}
            />
            <span id={`${uid}-count`} className="counter">
              {charCount(question)}/{QUESTION_MAX}
            </span>
            {cut && (
              <p className="fine qa-cut" role="status">
                {CUT_NOTE}
              </p>
            )}
            {errors.question && (
              <p id={`${uid}-eq`} className="field-error" role="alert">
                {errors.question}
              </p>
            )}
            {primary && <p className="fine kbd-hint">{KEY_HINT}</p>}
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
                {unlimited ? `Hỏi (${ADMIN_BALANCE})` : payLabel}
              </button>
            )}
            {showFree && (
              <button
                type="button"
                className={canPay ? "btn btn-ghost" : "btn"}
                disabled={freeDisabled}
                onClick={() => void submit("FREE")}
              >
                Hỏi miễn phí (còn {freeLeft} câu hôm nay)
              </button>
            )}
          </div>
          {canPay && !unlimited && payWarning && (
            <p className="fine qa-pay-warning" role="note">
              {payWarning}
            </p>
          )}
          {canPay && <p className="fine">Kèm 2 câu hỏi nối tiếp trong cùng chủ đề.</p>}
          {showFree && !freeDisabled && <p className="fine">{FREE_THREAD_NOTE}</p>}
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
      {threads.length === 0 && (
        <div className="qa-placeholder">
          <Sage mood="greet" className="qa-placeholder-sage" />
          <p>Con chọn chủ đề, viết câu hỏi bên cạnh rồi bấm hỏi. Lời ta sẽ hiện ở đây.</p>
        </div>
      )}

      <QaLive view={view} />
      {threads.map((t) => {
        const live = t === current;
        const v = live ? view : (t.view ?? view);
        return (
          <article key={t.id} className="qa-thread">
            {v.topic && v.topic !== t.chip && isTopic(v.topic) && v.phase !== "failed" && (
              <p className="qa-notice qa-answered-topic" role="note">
                {answeredUnder(v.topic, t.chip)}
              </p>
            )}
            <QaResult view={v} question={t.question} readingId={t.id} />
            {v.phase === "done" && v.followUpsLeft > 0 && (
              <FollowUpBox
                readingId={t.id}
                left={v.followUpsLeft}
                kind={t.kind}
                freeLeft={freeLeft}
                isGuest={isGuest}
                canPay={canPay}
                payLabel={unlimited ? `Hỏi (${ADMIN_BALANCE})` : payLabel}
                topic={isTopic(v.topic) ? v.topic : t.chip}
                onAskNew={another}
                closed={!live}
                onAnswered={t.kind === "FREE" ? () => router.refresh() : undefined}
              />
            )}
          </article>
        );
      })}
      {current && SETTLED.has(view.phase) && (
        <button type="button" className="btn btn-ghost qa-another" onClick={another}>
          Hỏi câu khác
        </button>
      )}
      </div>
    </div>
  );
}
