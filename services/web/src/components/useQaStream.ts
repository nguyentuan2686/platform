"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { postQaStream, type QaChoice, type QaEvent } from "@/lib/qaStream";

export type QaPhase =
  | "idle"
  | "streaming"
  | "done"
  | "refused"
  | "queued"
  | "busy"
  | "error"
  | "dropped"
  | "failed"
  /** Not answered: the visitor chooses whose chart first (relatives); see `choice`. */
  | "choice";

export type QaView = {
  phase: QaPhase;
  /** The sentences received so far. */
  sentences: string[];
  followUpsLeft: number;
  /** The server's disclaimer (done, refused). */
  disclaimer: string;
  /** The server's words (refused, queued, busy). */
  text: string;
  /** The reason when phase is "failed" (the problem), "refused" (e.g. off_topic, daily_trivia) or "busy" (limit, retry). */
  reason: string;
  /** Set when the knowledge base wrote the answer (no model could): shown under it. */
  note: string;
  /** The topic the server answers under (from `meta`; "" until it arrives). */
  topic: string;
  /** Set when phase is "choice": whose chart the server asks the visitor to choose. */
  choice: QaChoice | null;
};

/** A phase after which the question is settled: asking again needs a new question. */
export const SETTLED: ReadonlySet<QaPhase> = new Set<QaPhase>(["done", "refused", "queued"]);

const IDLE: QaView = { phase: "idle", sentences: [], followUpsLeft: 0, disclaimer: "", text: "", reason: "", note: "", topic: "", choice: null };

/** Called when the stream's `meta` frame arrives (before any answer text). */
export type OnMeta = (meta: { topic: string; followUpsLeft: number | null }) => void;

/**
 * Runs one Q&A stream at a time and exposes what arrived. `start` returns null (and does
 * nothing) while a stream is in flight, so a double click can never send twice; `onMeta` hears
 * the first frame (the answered topic) as soon as it arrives. A stream still
 * running when the component goes away is aborted (the BFF then aborts the upstream call).
 */
export function useQaStream(initialLeft = 0) {
  const [view, setView] = useState<QaView>({ ...IDLE, followUpsLeft: initialLeft });
  const inFlight = useRef(false);
  const ctrl = useRef<AbortController | null>(null);

  useEffect(() => () => ctrl.current?.abort(), []);

  const start = useCallback(async (url: string, body: unknown, onMeta?: OnMeta): Promise<{ phase: QaPhase; reason: string } | null> => {
    if (inFlight.current) return null;
    inFlight.current = true;
    const c = new AbortController();
    ctrl.current = c;
    // A declined or failed (busy) question is not counted (the server drops it), so its meta count is undone.
    let leftBefore: number | null = null;
    setView((v) => {
      leftBefore = v.followUpsLeft;
      return { ...IDLE, phase: "streaming", followUpsLeft: v.followUpsLeft };
    });
    const apply = (e: QaEvent) => {
      setView((v) => {
        switch (e.type) {
          case "meta":
            return { ...v, topic: e.topic, followUpsLeft: e.followUpsLeft === null ? v.followUpsLeft : e.followUpsLeft };
          case "delta":
            return { ...v, sentences: [...v.sentences, e.text] };
          case "done":
            return { ...v, phase: "done", disclaimer: e.disclaimer, note: e.note };
          case "refused":
            return { ...v, phase: "refused", reason: e.reason, text: e.text, disclaimer: e.disclaimer, followUpsLeft: leftBefore ?? v.followUpsLeft };
          case "queued":
            return { ...v, phase: "queued", text: e.text };
          case "busy":
            // the server dropped the question, so the meta count is undone as for a refusal
            return { ...v, phase: "busy", text: e.text, reason: e.reason, followUpsLeft: leftBefore ?? v.followUpsLeft };
          case "choice":
            // not answered, nothing stored or counted: the meta count is undone, the choice is shown
            return { ...v, phase: "choice", text: e.choice.text, choice: e.choice, followUpsLeft: leftBefore ?? v.followUpsLeft };
          default:
            return { ...v, phase: "error" };
        }
      });
    };
    let phase: QaPhase = "streaming";
    let reason = "";
    const track = (e: QaEvent) => {
      if (e.type === "done" || e.type === "refused" || e.type === "queued" || e.type === "busy" || e.type === "choice") phase = e.type;
      if (e.type === "busy") reason = e.reason; // "limit" tells the caller its free count is stale
      else if (e.type === "error") phase = "error";
      apply(e);
      if (e.type === "meta") onMeta?.({ topic: e.topic, followUpsLeft: e.followUpsLeft });
    };
    try {
      const outcome = await postQaStream(url, body, track, c.signal);
      if (outcome.kind === "problem") {
        phase = "failed";
        reason = outcome.reason;
        setView((v) => ({ ...v, phase: "failed", reason: outcome.reason }));
      } else if (outcome.kind === "dropped") {
        phase = "dropped";
        setView((v) => ({ ...v, phase: "dropped" }));
      }
      return { phase, reason };
    } finally {
      inFlight.current = false;
    }
  }, []);

  const reset = useCallback(() => {
    setView((v) => ({ ...IDLE, followUpsLeft: v.followUpsLeft }));
  }, []);

  return { view, start, reset };
}
