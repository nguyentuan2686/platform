"use client";

import { useEffect, useRef } from "react";
import { Seal } from "@/components/Seal";
import { SHOW_ALL_OVER, useBlocks } from "@/components/useBlocks";

/**
 * The streamed answer: each sentence appears whole with a short fade, one after another at the
 * block pace (sentences still being written join the queue). Reduced motion shows everything at
 * once; "Hiện hết" is offered only for long answers. The seal is stamped when the stream is done
 * and every sentence is visible.
 */
export function InkStream({ sentences, done }: { sentences: string[]; done: boolean }) {
  const { shown, all, showAll } = useBlocks(sentences.length);
  const caughtUp = shown >= sentences.length;

  // Follow the newest sentence, until the reader scrolls away.
  const current = useRef<HTMLSpanElement | null>(null);
  const follow = useRef(true);
  useEffect(() => {
    const stop = () => {
      follow.current = false;
    };
    window.addEventListener("wheel", stop, { passive: true });
    window.addEventListener("touchmove", stop, { passive: true });
    return () => {
      window.removeEventListener("wheel", stop);
      window.removeEventListener("touchmove", stop);
    };
  }, []);
  useEffect(() => {
    if (all || !follow.current) return;
    current.current?.scrollIntoView?.({ block: "nearest" });
  }, [shown, all]);

  return (
    <div className="ink-stream">
      <div className="bubble">
        <p>
          {sentences.slice(0, shown).map((s, i) => (
            <span key={i} className="reveal" ref={i === shown - 1 ? current : undefined}>
              {i > 0 && " "}
              {s.trim()}
            </span>
          ))}
        </p>
        {done && caughtUp && <Seal />}
      </div>
      {!all && !caughtUp && sentences.length > SHOW_ALL_OVER && (
        <button type="button" className="btn show-all" onClick={showAll}>
          Hiện hết
        </button>
      )}
    </div>
  );
}
