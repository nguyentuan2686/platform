"use client";

import { useEffect, useState } from "react";

/** Each block fades in over this long (the `.reveal` animation in theme.css)… */
export const BLOCK_FADE_MS = 180;
/** …and the next block follows after a short pause (fade + ~300 ms). */
export const BLOCK_STEP_MS = 480;
/** "Hiện hết" is offered only for readings longer than this many blocks. */
export const SHOW_ALL_OVER = 5;

export function prefersReducedMotion(): boolean {
  return typeof window !== "undefined" && typeof window.matchMedia === "function"
    ? window.matchMedia("(prefers-reduced-motion: reduce)").matches
    : false;
}

/**
 * How many of `total` blocks are on the page: the first `start` at once, then one more every
 * BLOCK_STEP_MS (blocks that arrive later, as in a stream, keep the same pace). Reduced motion, or
 * `showAll()`, puts every block on the page at once.
 */
export function useBlocks(total: number, start = 1): { shown: number; all: boolean; showAll: () => void } {
  const [n, setN] = useState(start);
  const [all, setAll] = useState(false);
  useEffect(() => {
    if (prefersReducedMotion()) setAll(true);
  }, []);
  useEffect(() => {
    if (all || n >= total) return;
    const id = setTimeout(() => setN((x) => x + 1), BLOCK_STEP_MS);
    return () => clearTimeout(id);
  }, [all, n, total]);
  return { shown: all ? total : Math.min(n, total), all, showAll: () => setAll(true) };
}
