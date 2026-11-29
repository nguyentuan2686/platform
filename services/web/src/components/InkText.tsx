"use client";

import { useBlocks } from "@/components/useBlocks";

/**
 * One paragraph shown whole with a short fade. `step` holds it back that many blocks (the second
 * paragraph of a bubble follows the first after the usual pause); reduced motion shows it at once.
 */
export function InkText({ text, step = 0 }: { text: string; step?: number }) {
  const { shown } = useBlocks(step + 1);
  return shown > step ? <span className="reveal">{text}</span> : null;
}
