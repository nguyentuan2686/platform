"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useId, useRef, useState, type ReactNode } from "react";
import { Sage } from "@/components/Sage";
import { FollowUpBox } from "@/components/FollowUpBox";
import { AS_SELF, QaLive, QaResult, type ChoiceActions, type RelativeOption } from "@/components/QaResult";
import { TopicGrid } from "@/components/TopicGrid";
import { SETTLED, useQaStream, type QaView } from "@/components/useQaStream";
import { ADMIN_BALANCE } from "@/lib/adminBalance";
import type { Relation, Topic } from "@/lib/identity";
import { newUuid } from "@/lib/ids";
import { CREDIT_BUTTON } from "@/lib/pass";
import type { QaKind } from "@/lib/qa";
import { charCount, clampQuestion, CUT_NOTE, isSubmitKey, QUESTION_MAX, questionError } from "@/lib/qaInput";
import { FAMILY_BUY } from "@/lib/qaText";
import { isRelation, relativeName } from "@/lib/relatives";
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

/** The paid ask for a saved relative: only a family pass pays for it. */
export const FAMILY_BUTTON = "Dùng gói Gia đình";
/** Said instead of the ask buttons when a relative is picked and the account has no family pass. */
export const familyInvite = (label: string) => `Hỏi theo lá số riêng của ${label} cần gói Gia đình`;
/** The "Hỏi cho" picker's own choice: the asker's chart (a relative the question names is detected). */
const ME = "";

/** A question kept in this tab while the visitor adds a relative, logs in or buys the pass (never in a URL). */
const PENDING_KEY = "tv_qa_pending";
type Pending = { topic: Topic; question: string };

function rememberQuestion(p: Pending) {
  try {
    sessionStorage.setItem(PENDING_KEY, JSON.stringify(p));
  } catch {
    // catch-ok: browser side; storage off (private mode): the visitor types the question again
  }
}

/** The kept question, once: it is removed as it is read. */
function takeQuestion(): Pending | null {
  try {
    const raw = sessionStorage.getItem(PENDING_KEY);
    sessionStorage.removeItem(PENDING_KEY);
    const p = raw ? (JSON.parse(raw) as Partial<Pending>) : null;
    return p && typeof p.question === "string" && typeof p.topic === "string" && isTopic(p.topic) ? { topic: p.topic, question: p.question } : null;
  } catch {
    // catch-ok: browser side; unreadable or foreign storage content is no kept question
    return null;
  }
}

type Errors = { topic?: string; question?: string; consent?: string };

/**
 * Whose chart a question is read on: a saved relative by id, the asker's own as such (`asSelf`, after a
 * choice), or "auto" (the asker's own unless the question names a relative, see the contract).
 */
type Whose = { relativeId: string } | { asSelf: true } | { auto: true };
type ReadOnRelative = { label: string; relation: Relation };

/** One asked question on the page; `view` is kept once a newer question takes the live stream. */
/** `origin`: the kind the visitor first chose for this question; `explicit`: asked with a relative's id. */
type Thread = {
  id: string;
  question: string;
  kind: QaKind;
  chip: Topic;
  relative: ReadOnRelative | null;
  origin: QaKind;
  explicit: boolean;
  view?: QaView;
};

const isTopic = (t: string): t is Topic => TOPICS.some((x) => x.code === t);
const whoseKey = (w: Whose) => ("relativeId" in w ? w.relativeId : "asSelf" in w ? "self" : "auto");
const whoseBody = (w: Whose) =>
  "relativeId" in w ? { relative_id: w.relativeId } : "asSelf" in w ? { as_self: true } : { relative_mode: "auto" };

/** Whose chart the server read an auto-detected question on (GET /api/qa/readings/{id}); null for the asker's own. */
async function readOnOf(id: string): Promise<ReadOnRelative | null> {
  try {
    const res = await fetch(`/api/qa/readings/${id}`, { cache: "no-store" });
    if (!res.ok) return null;
    const r = ((await res.json()) as { relative?: { label?: unknown; relation?: unknown } }).relative;
    return r && typeof r.label === "string" && isRelation(r.relation) ? { label: r.label, relation: r.relation } : null;
  } catch {
    // catch-ok: browser side; without it the answer simply shows no "Luận theo lá số của" line
    return null;
  }
}

/**
 * The ask form of /vi/hoi: topic, question, the first-question AI consent, and the two ways to
 * ask (a credit, or a free chat). The answer streams from /api/qa/readings. One reading id per
 * distinct question: a double click or a retry after a dropped stream never charges twice. The form
 * is locked only while an answer streams; once it is settled, another topic or question simply
 * starts a new conversation under it, and the earlier ones stay above (with their follow-ups).
 * When the server answers under another topic than the chip (the question named it), that chip is
 * highlighted and the answer says so. An admin (unlimited) is never offered the free ask, and an
 * account that can pay is not shown a dead "còn 0 câu" free button.
 *
 * Relatives: with saved relatives a "Hỏi cho" picker (Tôi / <tên> (<quan hệ>)) comes first, preset by
 * `initialRelative` (/vi/hoi?nguoi=<id>). "Tôi" asks with `relative_mode: "auto"`, so a relative the
 * question names is detected (the server may answer with a `choice`). A relative is asked PAID with
 * its `relative_id`, and only with a family pass: without one the page invites to buy it instead of
 * the ask buttons, and the free ask is never offered for a relative. A choice's buttons ask again:
 * a relative (PAID, with its id) or the asker's own chart (`as_self`, the same kind as asked).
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
  relatives = [],
  initialRelative,
  family = false,
}: {
  /** The account's saved relatives (id, Tên gọi, relation; no birth data). */
  relatives?: RelativeOption[];
  /** A relative's id picked before the page opened (?nguoi=); ignored unless it is one of `relatives`. */
  initialRelative?: string;
  /** An active family pass (entitlements feature `family`): questions about a relative are paid with it. */
  family?: boolean;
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
  const [subject, setSubject] = useState<string>(() => (relatives.some((r) => r.id === initialRelative) ? (initialRelative ?? ME) : ME));
  const { view, start } = useQaStream();
  const reading = useRef<{ key: string; id: string } | null>(null);
  const router = useRouter();
  const answerRef = useRef<HTMLDivElement | null>(null);
  const questionRef = useRef<HTMLTextAreaElement | null>(null);
  const uid = useId();
  const qId = `${uid}-q`;
  const locked = view.phase === "streaming";
  const current = threads.at(-1);
  const picked = relatives.find((r) => r.id === subject) ?? null;

  // A question kept before adding a relative, logging in or buying the pass comes back once.
  useEffect(() => {
    if (initialQuestion) return;
    const p = takeQuestion();
    if (!p) return;
    setTopic(p.topic);
    setQuestion(clampQuestion(p.question).value);
  }, [initialQuestion]);

  async function submit(kind: QaKind) {
    const q = question.trim();
    const next: Errors = {};
    if (!topic) next.topic = "Con chọn một chủ đề.";
    const qError = questionError(q);
    if (qError) next.question = qError;
    if (needsConsent && !consent) next.consent = "Con cần đồng ý trước khi hỏi.";
    setErrors(next);
    if (Object.keys(next).length > 0 || !topic) return;
    await ask(kind, topic, q, picked ? { relativeId: picked.id } : { auto: true }, picked, { origin: kind, explicit: picked !== null });
  }

  /** A `choice` answered: the same question again, on the chosen chart. */
  function chosen(t: Thread): ChoiceActions {
    const paid = unlimited ? `Hỏi (${ADMIN_BALANCE})` : payLabel;
    // a paid first ask (e.g. "Dùng gói Gia đình") on an account that cannot pay for its own chart falls back to free
    const self: QaKind = t.origin === "PAID" && canPay ? "PAID" : "FREE";
    return {
      isGuest,
      family,
      relatives,
      // an explicit relative ask that still needs the pass: the page's `family` is stale, never re-send it
      explicit: t.explicit,
      // the asker's own chart is asked as the visitor first asked (FREE stays FREE); a paid one names what pays
      selfLabel: self === "PAID" ? `${AS_SELF} (${paid})` : AS_SELF,
      onAsSelf: () => void ask(self, t.chip, t.question, { asSelf: true }, null, { origin: self, explicit: false }),
      // a relative is only ever asked PAID: a free question is the asker's own (free_self_only)
      onRelative: (r) =>
        void ask("PAID", t.chip, t.question, { relativeId: r.id }, r.relation ? { label: r.label, relation: r.relation } : null, {
          origin: t.origin,
          explicit: true,
        }),
      remember: () => rememberQuestion({ topic: t.chip, question: t.question }),
    };
  }

  /**
   * `how.origin`: the kind of the button the visitor pressed first for this question (kept through a
   * choice, so "Hỏi theo lá số của tôi" never turns a free question into a paid one); `how.explicit`:
   * this attempt names a relative by id.
   */
  async function ask(kind: QaKind, topic: Topic, q: string, whose: Whose, relative: ReadOnRelative | null, how: { origin: QaKind; explicit: boolean }) {
    // One id per distinct question: a retry replays the stored outcome, never a second charge.
    const key = `${kind}|${topic}|${q}|${whoseKey(whose)}`;
    const same = reading.current?.key === key;
    // The same question again once it is answered: nothing to send, it is right there.
    if (same && current && SETTLED.has(view.phase)) {
      scrollToAnswer();
      return;
    }
    const id = same && reading.current ? reading.current.id : newUuid();
    reading.current = { key, id };
    const asked: Thread = { id, question: q, kind, chip: topic, relative, origin: how.origin, explicit: how.explicit };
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
        ...whoseBody(whose),
        ...(needsConsent ? { ai_consent: true } : {}),
      },
      ({ topic: answered }) => {
        // The question named another topic: highlight it, and key a retry by what is now shown.
        if (answered && answered !== topic && isTopic(answered)) {
          setTopic(answered);
          if (reading.current?.id === id) reading.current = { key: `${kind}|${answered}|${q}|${whoseKey(whose)}`, id };
        }
      },
    );
    if (res === null) return; // already sending
    // An auto question may have been read on a saved relative's chart: the stored reading says whose.
    if (res.phase === "done" && "auto" in whose && relatives.length > 0) {
      const on = await readOnOf(id);
      if (on) setThreads((ts) => ts.map((t) => (t.id === id ? { ...t, relative: on } : t)));
    }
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
  // A relative is asked with the family pass only: no free ask, no credit, no "Nạp lượt" box.
  const own = picked === null;
  // An admin never uses free asks; an account that can pay gets no dead "còn 0 câu" button (FB10, FA8).
  const showFree = own && !unlimited && !(freeDisabled && canPay && !isGuest);
  const payHere = own ? canPay : family;
  /** The button Ctrl+Enter presses: the first one shown and enabled. */
  const primary: QaKind | null = payHere ? "PAID" : showFree && !freeDisabled ? "FREE" : null;
  return (
    <div className="qa-ask qa-split">
      <div className="qa-left">
      {own && context}
      <form
        onSubmit={(e) => {
          // the buttons ask (type="button"); never a form action, whose reset would clear the "Hỏi cho" select
          e.preventDefault();
        }}
        noValidate
      >
        <fieldset className="qa-fields" disabled={locked}>
          {relatives.length > 0 && (
            <div className="field qa-subject">
              <label htmlFor={`${uid}-who`}>Hỏi cho</label>
              <select id={`${uid}-who`} className="in" value={subject} onChange={(e) => setSubject(e.target.value)}>
                <option value={ME}>Tôi</option>
                {relatives.map((r) => (
                  <option key={r.id} value={r.id}>
                    {relativeName(r)}
                  </option>
                ))}
              </select>
            </div>
          )}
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
          {picked && !family && (
            <div className="qa-out qa-family" role="status">
              <p>{familyInvite(picked.label)}</p>
              <Link
                href={FAMILY_BUY.href}
                className="btn"
                onClick={() => {
                  const q = question.trim();
                  if (topic && q) rememberQuestion({ topic, question: q });
                }}
              >
                {FAMILY_BUY.cta}
              </Link>
            </div>
          )}
          {own && freeDisabled && !canPay && (
            <div className="qa-out" role="status">
              <p>Hôm nay con đã hỏi hết câu miễn phí. Nạp lượt để hỏi tiếp ngay, lượt lẻ không hết hạn.</p>
              <Link href={isGuest ? "/vi/dang-nhap?next=/vi/mua" : "/vi/mua"} className="btn">
                {isGuest ? "Đăng nhập và nạp lượt" : "Nạp lượt để hỏi tiếp"}
              </Link>
            </div>
          )}
          <div className="qa-buttons">
            {picked && family && (
              <button type="button" className="btn" onClick={() => void submit("PAID")}>
                {FAMILY_BUTTON}
              </button>
            )}
            {own && canPay && (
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
          {own && canPay && !unlimited && payWarning && (
            <p className="fine qa-pay-warning" role="note">
              {payWarning}
            </p>
          )}
          {payHere && <p className="fine">Kèm 2 câu hỏi nối tiếp trong cùng chủ đề.</p>}
          {showFree && !freeDisabled && <p className="fine">{FREE_THREAD_NOTE}</p>}
        </fieldset>
      </form>
      {own && isGuest && !freeDisabled && (
        <p className="qa-login">
          <Link href="/vi/dang-nhap?next=/vi/hoi" className="tag">
            Đăng nhập để nạp lượt
          </Link>
        </p>
      )}
      {own && !isGuest && !canPay && !freeDisabled && (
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
            <QaResult view={v} question={t.question} readingId={t.id} relative={t.relative} choice={live ? chosen(t) : undefined} />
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
