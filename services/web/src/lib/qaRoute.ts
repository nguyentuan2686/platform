// The core's route helpers (packages/web-core/src/route.ts), configured for the tử vi site, plus the Q&A routes' own.
import "@/lib/site";

export * from "@platform/web-core/route";

/** Name of the cookie that records the AI-provider consent (HttpOnly, one year). */
export const AI_CONSENT_COOKIE = "tv_ai_ok";

/** A Q&A question: 5 to 500 characters, as reading-tuvi checks it. */
export const isQuestion = (q: unknown): q is string => typeof q === "string" && q.length >= 5 && q.length <= 500;
