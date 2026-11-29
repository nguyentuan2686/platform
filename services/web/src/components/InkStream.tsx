"use client";

import { useEffect, useRef } from "react";
import { Seal } from "@/components/Seal";

/**
 * The streamed answer, like a chat message: the bubble fades in once, and each sentence shows as
 * soon as the model has written it (a soft fade, no typing and no timer between sentences). Reduced
 * motion shows it without any fade. The seal is stamped when the stream is done.
 */
export function InkStream({ sentences, done }: { sentences: string[]; done: boolean }) {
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
    if (done || !follow.current) return;
    current.current?.scrollIntoView?.({ block: "nearest" });
  }, [sentences.length, done]);

  return (
    <div className="ink-stream">
      <div className="bubble reveal">
        <p>
          {sentences.map((s, i) => (
            <span key={i} className="ink-sentence" ref={i === sentences.length - 1 ? current : undefined}>
              {i > 0 && " "}
              {s.trim()}
            </span>
          ))}
        </p>
        {done && <Seal />}
      </div>
    </div>
  );
}
