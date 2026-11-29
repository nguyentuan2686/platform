"use client";

import { useEffect, useMemo, useState } from "react";
import { InkLine } from "@/components/InkLine";
import { TICK_MS } from "@/components/Dialogue";

/** One paragraph that inks in word by word at the reading's speed (all at once with reduced motion). */
export function InkText({ text, delayTicks = 0 }: { text: string; delayTicks?: number }) {
  const words = useMemo(() => text.split(/\s+/).filter(Boolean), [text]);
  const [tick, setTick] = useState(0);
  const end = delayTicks + words.length;
  useEffect(() => {
    if (typeof window.matchMedia === "function" && window.matchMedia("(prefers-reduced-motion: reduce)").matches) {
      setTick(end);
      return;
    }
    const id = setInterval(
      () =>
        setTick((t) => {
          if (t >= end) clearInterval(id);
          return Math.min(t + 1, end);
        }),
      TICK_MS,
    );
    return () => clearInterval(id);
  }, [end]);
  const count = Math.max(0, tick - delayTicks);
  // Only words reached so far are on the page (plus the one inking in): the bubble grows, never stands empty.
  return <InkLine words={words.slice(0, Math.min(words.length, count + 1))} count={count} />;
}
