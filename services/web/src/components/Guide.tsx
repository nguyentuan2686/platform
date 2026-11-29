"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { InkText } from "@/components/InkText";
import { Sage } from "@/components/Sage";
import { GUIDE_FIELDS, GUIDE_LINES, pickLine, type GuideContext, type GuideField, type GuidePage } from "@/content/guideLines";

const COLLAPSE_KEY = "ltc.guide.collapsed";
const MOBILE = "(max-width: 699px)";
/** On a phone the bubble folds back to the avatar a while after a line, so it never sits over the form. */
const MOBILE_HIDE_MS = 7000;
const DESKTOP_HIDE_MS = 12000;

function readCollapsed(): boolean {
  try {
    return window.sessionStorage.getItem(COLLAPSE_KEY) === "1";
  } catch {
    return false; // catch-ok: storage blocked; the guide just starts open
  }
}
function writeCollapsed(v: boolean): void {
  try {
    if (v) window.sessionStorage.setItem(COLLAPSE_KEY, "1");
    else window.sessionStorage.removeItem(COLLAPSE_KEY);
  } catch {
    // catch-ok: storage blocked; only the remembered state for this tab is lost
  }
}
const isMobile = () => typeof window.matchMedia === "function" && window.matchMedia(MOBILE).matches;

/**
 * Lão Thiên Cơ in the corner: a greeting on arrival, then a one-line explanation of whichever form
 * field (`data-guide="<field>"`) the visitor focuses or clicks. Lines come from content/guideLines.
 * Dismissible to just the avatar (remembered for the tab); the bubble never takes clicks meant for the
 * page, and on phones it folds away by itself.
 */
export function Guide({ page }: { page: GuidePage }) {
  const [line, setLine] = useState<{ text: string; n: number } | null>(null);
  const [collapsed, setCollapsed] = useState(false);
  const shown = useRef<GuideContext | null>(null);
  const last = useRef<string | null>(null);

  const say = useCallback((ctx: GuideContext) => {
    const text = pickLine(GUIDE_LINES[ctx], last.current);
    last.current = text;
    shown.current = ctx;
    setLine((l) => ({ text, n: (l?.n ?? 0) + 1 }));
  }, []);

  useEffect(() => {
    setCollapsed(readCollapsed());
    say(`greet.${page}`);
  }, [page, say]);

  useEffect(() => {
    const onField = (e: Event) => {
      const el = e.target instanceof Element ? e.target.closest("[data-guide]") : null;
      const field = el?.getAttribute("data-guide") as GuideField | null | undefined;
      if (!field || !(GUIDE_FIELDS as readonly string[]).includes(field)) return;
      if (shown.current === `field.${field}`) return; // same field: keep the line, no retyping on each keystroke
      say(`field.${field}`);
    };
    document.addEventListener("focusin", onField);
    document.addEventListener("click", onField);
    return () => {
      document.removeEventListener("focusin", onField);
      document.removeEventListener("click", onField);
    };
  }, [say]);

  // Fold the bubble away after a while so it never sits over the page (it comes back with the next field).
  const [folded, setFolded] = useState(false);
  useEffect(() => {
    setFolded(false);
    if (!line) return;
    const id = setTimeout(() => setFolded(true), isMobile() ? MOBILE_HIDE_MS : DESKTOP_HIDE_MS);
    return () => clearTimeout(id);
  }, [line]);

  const toggle = (v: boolean) => {
    setCollapsed(v);
    writeCollapsed(v);
    if (!v) setFolded(false);
  };
  const open = !collapsed && !folded && line !== null;

  return (
    <aside className="guide" data-open={open ? "true" : "false"} aria-label="Lão Thiên Cơ dẫn đường">
      {open && (
        <div className="guide-bubble">
          <p aria-live="polite">
            <InkText key={line.n} text={line.text} />
          </p>
          <button type="button" className="guide-close" aria-label="Thu gọn lời Lão Thiên Cơ" onClick={() => toggle(true)}>
            ×
          </button>
        </div>
      )}
      <button
        type="button"
        className="guide-avatar"
        aria-label={open ? "Lão Thiên Cơ" : "Nghe Lão Thiên Cơ nói"}
        aria-expanded={open}
        onClick={() => (open ? toggle(true) : toggle(false))}
      >
        <Sage mood="greet" />
      </button>
    </aside>
  );
}
