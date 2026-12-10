"use client";

import Link from "next/link";
import { useId, useRef, useState } from "react";
import { AnswerText, AskLine } from "@/components/QaMessages";
import { QaLive, QaResult } from "@/components/QaResult";
import { useQaStream } from "@/components/useQaStream";
import { newUuid } from "@/lib/ids";
import type { QaKind } from "@/lib/qa";

type Turn = { question: string; text: string };

/** Under a free answer: what one follow-up costs. */
export const FREE_FOLLOW_UP_NOTE = (left: number) => `Mỗi câu hỏi tiếp tính 1 câu miễn phí của hôm nay (còn ${left} câu).`;
export const FREE_FOLLOW_UP_OUT = "Hôm nay con đã dùng hết câu miễn phí. Muốn hỏi tiếp ngay, con dùng lượt để hỏi một câu mới nhé.";

/**
 * "Hỏi tiếp": up to two follow-ups on an answered reading, continuing the conversation. On a paid
 * reading they are not charged; on a free chat each one uses one of the day's free chats
 * (`freeLeft`, re-read by the page after `onAnswered`), and once none is left the box offers the
 * paid path instead. The answer streams in like the first one; earlier follow-ups of this visit
 * stay above as plain text. `closed`: an earlier conversation on the page, kept as history only.
 */
export function FollowUpBox({
  readingId,
  left,
  kind = "PAID",
  freeLeft = 0,
  isGuest = false,
  closed = false,
  onAnswered,
}: {
  readingId: string;
  left: number;
  kind?: QaKind;
  freeLeft?: number;
  isGuest?: boolean;
  closed?: boolean;
  onAnswered?: () => void;
}) {
  const { view, start } = useQaStream(left);
  const [text, setText] = useState("");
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
    if (q.length < 5) {
      setError("Câu hỏi cần ít nhất 5 ký tự.");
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
      const previous = { question: asked, text: view.sentences.join("") };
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

  return (
    <section className="follow-up" aria-label="Hỏi tiếp">
      {turns.map((t, i) => (
        <div key={i} className="qa-turn">
          <AskLine text={t.question} />
          <AnswerText text={t.text} />
        </div>
      ))}
      <QaLive view={view} />
      {!quotaRefused && <QaResult view={view} question={asked} readingId={readingId} />}
      {open && <p className="fine">Còn {remaining} câu hỏi nối tiếp trong chủ đề này.</p>}
      {open && free && !freeOut && <p className="fine">{FREE_FOLLOW_UP_NOTE(quota.left)}</p>}
      {open && freeOut && (
        <div className="qa-out" role="status">
          <p>{FREE_FOLLOW_UP_OUT}</p>
          <Link href={isGuest ? "/vi/dang-nhap?next=/vi/mua" : "/vi/mua"} className="btn">
            {isGuest ? "Đăng nhập và nạp lượt" : "Nạp lượt để hỏi tiếp"}
          </Link>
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
              maxLength={500}
              value={text}
              disabled={streaming}
              aria-invalid={error ? true : undefined}
              onChange={(e) => setText(e.target.value)}
            />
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
