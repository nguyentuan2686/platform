// The question box's own checks, mirroring reading-tuvi's QuestionGuard (client-safe, no server imports).

/** A question is 5 to 500 characters (the server counts UTF-16 units, as `String.length`). */
export const QUESTION_MIN = 5;
export const QUESTION_MAX = 500;
/** QuestionGuard.MIN_LETTERS: a question with fewer letters is refused as `invalid`. */
const MIN_LETTERS = 3;

export const TOO_SHORT = `Câu hỏi cần ít nhất ${QUESTION_MIN} ký tự.`;
/** The server's 400 `{reason: "invalid", field: "question"}`, and the same check in the form. */
export const NEEDS_WORDS = "Câu hỏi cần có chữ, con viết rõ hơn nhé.";
export const CUT_NOTE = `Câu hỏi đã được cắt còn ${QUESTION_MAX} ký tự.`;

/** Characters as a person counts them: code points, so an emoji is one, not two. */
export function charCount(s: string): number {
  return Array.from(s).length;
}

/**
 * What QuestionNormalizer.clean keeps for the length and letter checks: no angle brackets or
 * backticks (markup such as `<b>x</b>` loses its tags), spaces collapsed, trimmed.
 */
function cleaned(q: string): string {
  return q.replace(/[<>`]/g, "").replace(/\s+/g, " ").trim();
}

/** Why the server would refuse `q` before reading it, in Lão Thiên Cơ's words; null when it would not. */
export function questionError(q: string): string | null {
  const t = q.trim();
  if (charCount(t) < QUESTION_MIN) return TOO_SHORT;
  const c = cleaned(t);
  const letters = (c.match(/\p{L}/gu) ?? []).length;
  if (c.length < QUESTION_MIN || letters < MIN_LETTERS) return NEEDS_WORDS;
  return null;
}

/**
 * Keeps `value` within QUESTION_MAX UTF-16 units (what the server accepts) without splitting a
 * surrogate pair; `cut` says whether anything was dropped (a long paste), so the box can say so.
 */
export function clampQuestion(value: string): { value: string; cut: boolean } {
  if (value.length <= QUESTION_MAX) return { value, cut: false };
  let end = QUESTION_MAX;
  const last = value.charCodeAt(end - 1);
  if (last >= 0xd800 && last <= 0xdbff) end -= 1; // a high surrogate whose pair would be cut off
  return { value: value.slice(0, end), cut: true };
}

/** Ctrl+Enter (Cmd+Enter on a Mac) sends the question; a plain Enter is a new line. */
export function isSubmitKey(e: { key: string; ctrlKey: boolean; metaKey: boolean; nativeEvent?: { isComposing?: boolean } }): boolean {
  return e.key === "Enter" && (e.ctrlKey || e.metaKey) && e.nativeEvent?.isComposing !== true;
}
