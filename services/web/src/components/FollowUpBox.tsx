"use client";

import Link from "next/link";
import { useId, useRef, useState } from "react";
import { AnswerText, AskLine, TopicTag } from "@/components/QaMessages";
import { QaLive, QaResult } from "@/components/QaResult";
import { useQaStream } from "@/components/useQaStream";
import { newUuid } from "@/lib/ids";
import { CREDIT_BUTTON } from "@/lib/pass";
import type { QaKind } from "@/lib/qa";
import { clampQuestion, CUT_NOTE, isSubmitKey, questionError } from "@/lib/qaInput";
import { THREAD_END } from "@/lib/qaText";

type Turn = { question: string; text: string; topic: string };

/** Under a free answer: what one follow-up costs. */
export const FREE_FOLLOW_UP_NOTE = (left: number) => `Mỗi câu hỏi tiếp tính 1 câu miễn phí của hôm nay (còn ${left} câu).`;
export const FREE_FOLLOW_UP_OUT = "Hôm nay con đã dùng hết câu miễn phí. Muốn hỏi tiếp ngay, con dùng lượt để hỏi một câu mới nhé.";

/**
 * "Hỏi tiếp": up to two follow-ups on an answered reading, continuing the conversation. On a paid
 * reading they are not charged; on a free chat each one uses one of the day's free chats
 * (`freeLeft`, re-read by the page after `onAnswered`), and once none is left the box offers the
 * paid path instead: a new paid question first when the visitor can pay (`canPay`, `onAskNew`
 * focuses the ask form, else a link to /vi/hoi), buying second. The answer streams in like the
 * first one; earlier follow-ups of this visit stay above as plain text. A follow-up the server
 * answered under another topic than the thread's (`topic`) carries a small topic label.
 * `closed`: an earlier conversation on the page, kept as history only.
 */
export function FollowUpBox({
  readingId,
  left,
  kind = "PAID",
  freeLeft = 0,
  isGuest = false,
  canPay = false,
  payLabel = CREDIT_BUTTON,
  topic = "",
  onAskNew,
  closed = false,
  onAnswered,
}: {
  readingId: string;
  left: number;
  kind?: QaKind;
  freeLeft?: number;
  isGuest?: boolean;
  /** The account can pay for a new question (credit, pass or admin). */
  canPay?: boolean;
  payLabel?: string;
  /** The thread's topic: a follow-up answered under another one is labelled. */
  topic?: string;
  /** Brings the ask form up for a new (paid) question; without it the paid path links to /vi/hoi. */
  onAskNew?: () => void;
  closed?: boolean;
  onAnswered?: () => void;
}) {
  const { view, start } = useQaStream(left);
  const [text, setText] = useState("");
  const [cut, setCut] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [asked, setAsked] = useState("");
  const [turns, setTurns] = useState<Turn[]>([]);
  const messageId = useRef<{ key: string; id: string } | null>(null);
  const fieldId = useId();
  // The free chats left today: the page's count, less what this box used since it was read.
  const [quota, setQuota] = useState({ from: freeLeft, left: freeLeft });
  if (quota.from !== freeLeft) setQuota({ from: freeLeft, left: freeLeft });

  const free = kind === "FREE";
  const freeOut = free && quota.left <= 0;
  const streaming = view.phase === "streaming";
  const remaining = view.followUpsLeft;

  async function submit() {
    const q = text.trim();
    const problem = questionError(q);
    if (problem) {
      setError(problem);
      return;
    }
    setError(null);
    // One id per distinct question: a retry after a drop replays the stored answer, never a second one.
    if (messageId.current?.key !== q) messageId.current = { key: q, id: newUuid() };
    const id = messageId.current.id;
    if (view.phase === "streaming") return; // already sending
    // The finished turn joins the history before the next one starts, so it stays on screen while
    // that one streams (owner, 2026-12-09: the second follow-up vanished while the third streamed).
    if (view.phase === "done") {
      const previous = { question: asked, text: view.sentences.join(""), topic: view.topic };
      setTurns((t) => [...t, previous]);
    }
    setAsked(q);
    const res = await start(`/api/qa/readings/${encodeURIComponent(readingId)}/follow-ups`, {
      message_id: id,
      question: q,
    });
    if (res === null) return; // already sending
    if (res.phase === "done") {
      setText("");
      setCut(false);
      messageId.current = null;
      if (free) setQuota((s) => ({ ...s, left: Math.max(0, s.left - 1) }));
      onAnswered?.();
    } else if (res.phase === "busy") {
      messageId.current = null;
    } else if (res.phase === "failed" && res.reason === "free_quota") {
      setQuota((s) => ({ ...s, left: 0 }));
      onAnswered?.(); // the page's count is stale
    }
  }

  if ((remaining === 0 || closed) && view.phase === "idle" && turns.length === 0) return null;
  // a free follow-up refused for the quota: the paid path below says it once
  const quotaRefused = view.phase === "failed" && view.reason === "free_quota";
  const open = !closed && remaining > 0;
  const ended = !closed && remaining === 0 && (turns.length > 0 || view.phase === "done");
  const shifted = (t: string) => (t && topic && t !== topic ? t : "");
  const liveTopic = view.phase === "failed" ? "" : shifted(view.topic);

  return (
    <section className="follow-up" aria-label="Hỏi tiếp">
      {turns.map((t, i) => (
        <div key={i} className="qa-turn">
          <TopicTag topic={shifted(t.topic)} />
          <AskLine text={t.question} />
          <AnswerText text={t.text} />
        </div>
      ))}
      <QaLive view={view} />
      {view.phase !== "idle" && <TopicTag topic={liveTopic} />}
      {!quotaRefused && <QaResult view={view} question={asked} readingId={readingId} />}
      {/* "Còn N câu" only while the box can take one: a free chat out of free questions cannot (FB8). */}
      {open && !freeOut && <p className="fine">Còn {remaining} câu hỏi nối tiếp trong chủ đề này.</p>}
      {ended && <p className="fine qa-thread-end">{THREAD_END}</p>}
      {open && free && !freeOut && <p className="fine">{FREE_FOLLOW_UP_NOTE(quota.left)}</p>}
      {open && freeOut && (
        <div className="qa-out" role="status">
          <p>{FREE_FOLLOW_UP_OUT}</p>
          {canPay ? (
            <>
              {onAskNew ? (
                <button type="button" className="btn" onClick={onAskNew}>
                  {payLabel}
                </button>
              ) : (
                <Link href="/vi/hoi" className="btn">
                  {payLabel}
                </Link>
              )}
              <Link href="/vi/mua" className="tag">
                Nạp lượt
              </Link>
            </>
          ) : (
            <Link href={isGuest ? "/vi/dang-nhap?next=/vi/mua" : "/vi/mua"} className="btn">
              {isGuest ? "Đăng nhập và nạp lượt" : "Nạp lượt để hỏi tiếp"}
            </Link>
          )}
        </div>
      )}
      {open && !freeOut && (
        <form
          onSubmit={(e) => {
            e.preventDefault();
            void submit();
          }}
          noValidate
        >
          <div className="field">
            <label htmlFor={fieldId}>Câu hỏi nối tiếp</label>
            <textarea
              id={fieldId}
              className="in"
              rows={3}
              value={text}
              disabled={streaming}
              aria-invalid={error ? true : undefined}
              onChange={(e) => {
                const c = clampQuestion(e.target.value);
                setText(c.value);
                setCut(c.cut);
              }}
              onKeyDown={(e) => {
                if (isSubmitKey(e)) {
                  e.preventDefault();
                  void submit();
                }
              }}
            />
            {cut && (
              <p className="fine qa-cut" role="status">
                {CUT_NOTE}
              </p>
            )}
            {error && (
              <p className="field-error" role="alert">
                {error}
              </p>
            )}
          </div>
          <button type="submit" className="btn" disabled={streaming}>
            Hỏi tiếp
          </button>
        </form>
      )}
    </section>
  );
}
