import type { Relation } from "@/lib/identity";
import { isRelation } from "@/lib/relatives";
import { createSseParser } from "@/lib/sse";

export type ChoiceKind = "need_relative" | "choose_relative" | "need_family_pass";
/**
 * reading-tuvi's `choice` frame: the question is not answered (nothing stored, charged or counted)
 * until the visitor says whose chart to read. `relation`: the relative the question names (null for
 * a family group such as "bố mẹ"); `options`: the saved relatives that fit (id and Tên gọi).
 */
export type QaChoice = { kind: ChoiceKind; relation: Relation | null; options: { id: string; label: string }[]; text: string };

const CHOICE_KINDS: readonly string[] = ["need_relative", "choose_relative", "need_family_pass"];

function toChoice(d: Record<string, unknown>): QaChoice | null {
  if (typeof d.kind !== "string" || !CHOICE_KINDS.includes(d.kind)) return null;
  const options = (Array.isArray(d.options) ? d.options : [])
    .map(obj)
    .filter((o) => typeof o.id === "string" && typeof o.label === "string")
    .map((o) => ({ id: o.id as string, label: o.label as string }));
  return { kind: d.kind as ChoiceKind, relation: isRelation(d.relation) ? d.relation : null, options, text: str(d.text) };
}

/** The frames of reading-tuvi's Q&A stream that the UI reacts to (client-safe). */
export type QaEvent =
  /** `topic`: the topic the question is answered under (may differ from the chip asked with), or "". */
  | { type: "meta"; followUpsLeft: number | null; topic: string }
  | { type: "delta"; text: string }
  /** `note`: the extractive or no-material note when no model wrote the answer, else empty. */
  | { type: "done"; disclaimer: string; note: string }
  | { type: "refused"; reason: string; text: string; disclaimer: string }
  | { type: "queued"; text: string }
  /** `reason`: "limit" (a daily limit, come back later) or "retry" (this question failed, ask again; nothing counted). */
  | { type: "busy"; text: string; reason: string }
  /** Whose chart to read first (relatives): see QaChoice. */
  | { type: "choice"; choice: QaChoice }
  | { type: "error" };

export type QaOutcome =
  /** The stream ended with a terminal frame (done, refused, queued, busy or error). */
  | { kind: "complete" }
  /** The route refused before streaming: HTTP status and the problem's reason. */
  | { kind: "problem"; status: number; reason: string }
  /** The connection broke, or the stream ended without a terminal frame. */
  | { kind: "dropped" };

const str = (v: unknown): string => (typeof v === "string" ? v : "");
const obj = (v: unknown): Record<string, unknown> => (typeof v === "object" && v !== null ? (v as Record<string, unknown>) : {});

function toEvent(name: string, data: unknown): QaEvent | null {
  const d = obj(data);
  switch (name) {
    case "meta":
      return { type: "meta", followUpsLeft: typeof d.follow_ups_left === "number" ? d.follow_ups_left : null, topic: str(d.topic) };
    case "delta":
      return str(d.text) ? { type: "delta", text: str(d.text) } : null;
    case "done":
      // extractive (knowledge base) and facts (chart facts alone) both carry their note
      return { type: "done", disclaimer: str(d.disclaimer), note: d.source === "extractive" || d.source === "facts" ? str(d.note) : "" };
    case "refused":
      return { type: "refused", reason: str(d.reason), text: str(d.text), disclaimer: str(d.disclaimer) };
    case "queued":
      return { type: "queued", text: str(d.text) };
    case "busy":
      return { type: "busy", text: str(d.text), reason: str(d.reason) };
    case "choice": {
      const choice = toChoice(d);
      // an unknown kind (a newer service) is no answer the page can act on: an error, never a hang
      return choice ? { type: "choice", choice } : { type: "error" };
    }
    case "error":
      return { type: "error" };
    default:
      return null;
  }
}

const TERMINAL = new Set<QaEvent["type"]>(["done", "refused", "queued", "busy", "choice", "error"]);

async function reasonOf(res: Response): Promise<string> {
  try {
    const p = (await res.json()) as { reason?: unknown };
    if (typeof p.reason === "string") return p.reason;
  } catch {
    /* catch-ok: browser side; an unreadable error body falls back to the status */
  }
  return res.status === 401 ? "unauthenticated" : "unavailable";
}

/**
 * POSTs `body` as JSON to a BFF Q&A route and feeds the SSE answer to `onEvent` as it arrives
 * (bytes are decoded as a stream, so a multibyte character split between chunks stays intact).
 * Never throws: a failure is the returned outcome.
 */
export async function postQaStream(
  url: string,
  body: unknown,
  onEvent: (e: QaEvent) => void,
  signal?: AbortSignal,
): Promise<QaOutcome> {
  let res: Response;
  try {
    res = await fetch(url, {
      method: "POST",
      headers: { "content-type": "application/json", accept: "text/event-stream" },
      body: JSON.stringify(body),
      signal,
      cache: "no-store",
    });
  } catch {
    // catch-ok: browser side; the network failure is the "dropped" outcome shown to the user
    return { kind: "dropped" };
  }
  if (!res.ok || !res.body) {
    return res.ok ? { kind: "dropped" } : { kind: "problem", status: res.status, reason: await reasonOf(res) };
  }
  let terminal = false;
  const parser = createSseParser(({ event, data }) => {
    const e = toEvent(event, data);
    if (!e) return;
    if (TERMINAL.has(e.type)) terminal = true;
    onEvent(e);
  });
  const reader = res.body.getReader();
  const decoder = new TextDecoder("utf-8");
  try {
    for (;;) {
      const { done, value } = await reader.read();
      if (done) break;
      parser.push(decoder.decode(value, { stream: true }));
    }
    parser.push(decoder.decode());
    parser.end();
  } catch {
    // catch-ok: browser side; a broken stream is the "dropped" outcome shown to the user
    parser.end();
    return { kind: "dropped" };
  }
  return terminal ? { kind: "complete" } : { kind: "dropped" };
}
