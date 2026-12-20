// How an account pays for a question, and how its pass reads (client-safe: no server imports).
import type { Entitlements, PassKind } from "@/lib/identity";

type Pass = NonNullable<Entitlements["pass"]>;

export const PASS_NAME: Record<PassKind, string> = {
  MONTH: "Thẻ tháng",
  YEAR: "Thẻ năm",
  FAMILY_MONTH: "Gia đình tháng",
  FAMILY_YEAR: "Gia đình năm",
};
/** The ask button while a pass pays for the question. */
export const PASS_BUTTON: Record<PassKind, string> = {
  MONTH: "Dùng thẻ tháng",
  YEAR: "Dùng thẻ năm",
  FAMILY_MONTH: "Dùng gói Gia đình tháng",
  FAMILY_YEAR: "Dùng gói Gia đình năm",
};
export const CREDIT_BUTTON = "Dùng 1 lượt để hỏi";

const dayMonth = new Intl.DateTimeFormat("vi-VN", { timeZone: "Asia/Ho_Chi_Minh", day: "2-digit", month: "2-digit" });

/** The pass while it runs (questions left or not); null once it ended or when there is none. */
export function activePass(e: Pick<Entitlements, "pass">, now: number = Date.now()): Pass | null {
  const p = e.pass;
  return p && Date.parse(p.ends_at) > now ? p : null;
}

/** A running pass with a question left (null questions_left = unlimited): it pays before any credit. */
export function passPays(e: Pick<Entitlements, "pass">, now: number = Date.now()): boolean {
  const p = activePass(e, now);
  return p !== null && (p.questions_left === null || p.questions_left > 0);
}

/** An admin account, a credit, or a pass that is running and still has questions (null = unlimited). */
export function canPayFor(e: Pick<Entitlements, "pass" | "credits" | "admin">, now: number = Date.now()): boolean {
  return e.admin === true || e.credits > 0 || passPays(e, now);
}

/** "Thẻ tháng · còn 2 câu"; an unlimited pass is just its name. */
export function passLabel(p: Pass): string {
  return p.questions_left === null ? PASS_NAME[p.kind] : `${PASS_NAME[p.kind]} · còn ${p.questions_left} câu`;
}

/** "đến 12/01" in Vietnam time. */
export function passEnds(p: Pass): string {
  // from the parts: ICU builds differ on the separator (vi-VN gives "12-01" in Node's full ICU)
  const parts = dayMonth.formatToParts(new Date(p.ends_at));
  const part = (t: string) => parts.find((x) => x.type === t)?.value ?? "";
  return `đến ${part("day")}/${part("month")}`;
}

export type PayWith = {
  /** The paid ask button's label. */
  label: string;
  /** Said under the buttons before a question is paid: the pass ran out, so a credit pays. */
  warning: string | null;
};

/**
 * What the paid ask uses: the pass while it has questions (it is consumed first), else a credit.
 * When a running pass is out of questions and credits remain, the visitor is told before one is used.
 */
export function payWith(e: Pick<Entitlements, "pass" | "credits">, now: number = Date.now()): PayWith {
  const p = activePass(e, now);
  if (p && passPays(e, now)) return { label: PASS_BUTTON[p.kind], warning: null };
  const warning = p && e.credits > 0 ? `${PASS_NAME[p.kind]} đã hết câu hỏi của kỳ này, câu tiếp theo sẽ dùng 1 lượt.` : null;
  return { label: CREDIT_BUTTON, warning };
}
