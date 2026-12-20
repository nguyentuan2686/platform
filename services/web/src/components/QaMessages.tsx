import { Seal } from "@/components/Seal";
import { AI_LABEL } from "@/lib/qaText";
import type { QaMessage, QaRelative, QaStatus } from "@/lib/qa";
import { readOnLine } from "@/lib/relatives";
import { topicLabel } from "@/lib/topics";

/** The visitor's question, in the prototype's "ask" style. */
export function AskLine({ text }: { text: string }) {
  return <p className="ask">{text}</p>;
}

/** A small label over a follow-up the server answered under another topic than its thread's; nothing otherwise. */
export function TopicTag({ topic }: { topic: string | null | undefined }) {
  const label = topicLabel(topic);
  if (!label) return null;
  return <p className="qa-topic-tag">Chủ đề: {label}</p>;
}

/** A finished answer, static (no ink animation); paragraphs split on blank lines. */
export function AnswerText({ text, seal = false }: { text: string; seal?: boolean }) {
  const paragraphs = text.split(/\n{2,}/).map((p) => p.trim()).filter(Boolean);
  return (
    <div className="bubble">
      {paragraphs.map((p, i) => (
        <p key={i}>{p}</p>
      ))}
      {seal && <Seal />}
    </div>
  );
}

/** "Luận theo lá số của Bin (Con trai)": over an answer read on a saved relative's chart; nothing for the asker's own. */
export function ReadOn({ relative }: { relative: QaRelative | null | undefined }) {
  if (!relative) return null;
  return <p className="qa-read-on">{readOnLine(relative)}</p>;
}

/** The topic a thread moved to: the last follow-up answered under another topic than the reading's (null if none). */
export function shiftedTopic(readingTopic: string, messages: QaMessage[]): string | null {
  const moved = messages.filter((m) => m.seq > 0 && m.topic && m.topic !== readingTopic && topicLabel(m.topic));
  return moved.at(-1)?.topic ?? null;
}

/**
 * One reading's conversation: question, answer (seal when answered), notice, disclaimer and AI label.
 * A follow-up stored with its own `topic` (another than the reading's `topic`) carries a topic label.
 */
export function QaMessages({
  messages,
  status,
  notice,
  disclaimer,
  topic,
  relative,
}: {
  messages: QaMessage[];
  status: QaStatus;
  notice: string | null;
  disclaimer: string;
  /** The reading's topic (its first question's). */
  topic?: string;
  /** The saved relative whose chart the reading was read on (null or absent: the asker's own). */
  relative?: QaRelative | null;
}) {
  const lastAnswered = messages.reduce((n, m, i) => (m.answer ? i : n), -1);
  return (
    <div className="qa-messages">
      <ReadOn relative={relative} />
      {messages.map((m, i) => (
        <section key={m.seq} className="qa-turn">
          {m.seq > 0 && m.topic && m.topic !== topic && <TopicTag topic={m.topic} />}
          <AskLine text={m.question} />
          {m.answer && <AnswerText text={m.answer} seal={status === "ANSWERED" && i === lastAnswered} />}
        </section>
      ))}
      {/* Always mounted (empty when there is no notice), so a notice that appears after the
          poller's refresh is a text change in a live region, which screen readers announce. */}
      <p className={notice ? "qa-notice" : "sr-only"} role="status" aria-live="polite">
        {notice ?? ""}
      </p>
      <section className="disclaimer">
        <p>{disclaimer}</p>
        <p>{AI_LABEL}</p>
      </section>
    </div>
  );
}
