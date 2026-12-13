"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { Sage } from "@/components/Sage";
import { GUIDE_FIELDS, GUIDE_LINES, pickLine, type GuideContext, type GuideField, type GuidePage } from "@/content/guideLines";

const COLLAPSE_KEY = "ltc.guide.collapsed";
/** Set once the visitor was greeted in this tab: the next pages do not greet again (FC8). */
const GREETED_KEY = "ltc.guide.greeted";
const MOBILE = "(max-width: 699px)";
/** On a phone the bubble folds back to the avatar a while after a line, so it never sits over the form. */
const MOBILE_HIDE_MS = 7000;
const DESKTOP_HIDE_MS = 12000;
const CONTROL = "input, textarea, select";

function readFlag(key: string): boolean {
  try {
    return window.sessionStorage.getItem(key) === "1";
  } catch {
    return false; // catch-ok: storage blocked; the guide just behaves as on a first visit
  }
}
function writeFlag(key: string, v: boolean): void {
  try {
    if (v) window.sessionStorage.setItem(key, "1");
    else window.sessionStorage.removeItem(key);
  } catch {
    // catch-ok: storage blocked; only the remembered state for this tab is lost
  }
}
const isMobile = () => typeof window.matchMedia === "function" && window.matchMedia(MOBILE).matches;

type Box = { left: number; top: number; right: number; bottom: number };
/** Whether two boxes share any area (touching edges do not count). */
export function overlaps(a: Box, b: Box): boolean {
  return a.left < b.right && b.left < a.right && a.top < b.bottom && b.top < a.bottom;
}

/**
 * Lão Thiên Cơ in the corner: a greeting on the first page of the visit, then a one-line explanation
 * of whichever form field (`data-guide="<field>"`) the visitor focuses or clicks. Lines come from
 * content/guideLines. Dismissible to just the avatar (remembered for the tab); the bubble never takes
 * clicks meant for the page, folds away by itself, and never covers a form control: on a phone it
 * folds as soon as a field, box or checkbox is focused (the keyboard needs the room), on a computer
 * when it would sit over the focused control (FA6, FC8).
 */
export function Guide({ page }: { page: GuidePage }) {
  const [line, setLine] = useState<{ text: string; n: number } | null>(null);
  const [collapsed, setCollapsed] = useState(false);
  const [folded, setFolded] = useState(false);
  const shown = useRef<GuideContext | null>(null);
  const last = useRef<string | null>(null);
  const bubbleRef = useRef<HTMLDivElement | null>(null);

  const say = useCallback((ctx: GuideContext) => {
    const text = pickLine(GUIDE_LINES[ctx], last.current);
    last.current = text;
    shown.current = ctx;
    setLine((l) => ({ text, n: (l?.n ?? 0) + 1 }));
  }, []);

  useEffect(() => {
    setCollapsed(readFlag(COLLAPSE_KEY));
    if (readFlag(GREETED_KEY)) return;
    writeFlag(GREETED_KEY, true);
    say(`greet.${page}`);
  }, [page, say]);

  useEffect(() => {
    const onField = (e: Event) => {
      const target = e.target instanceof Element ? e.target : null;
      // A phone: the field and its keyboard need the room, so the bubble steps aside instead of explaining.
      if (target?.matches(CONTROL) && isMobile()) {
        setFolded(true);
        return;
      }
      const el = target?.closest("[data-guide]");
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

  // Fold the bubble away after a while so it never sits over the page (it comes back with the next field),
  // and at once when it covers the control being used.
  useEffect(() => {
    setFolded(false);
    if (!line) return;
    const id = setTimeout(() => setFolded(true), isMobile() ? MOBILE_HIDE_MS : DESKTOP_HIDE_MS);
    return () => clearTimeout(id);
  }, [line]);

  const open = !collapsed && !folded && line !== null;
  useEffect(() => {
    if (!open) return;
    const active = document.activeElement;
    const bubble = bubbleRef.current;
    if (bubble && active instanceof HTMLElement && active.matches(CONTROL) && overlaps(bubble.getBoundingClientRect(), active.getBoundingClientRect())) {
      setFolded(true);
    }
  }, [open, line]);

  const toggle = (v: boolean) => {
    setCollapsed(v);
    writeFlag(COLLAPSE_KEY, v);
    if (!v) {
      setFolded(false);
      if (!line) say(`greet.${page}`); // reopened on a page that did not greet: say hello now
    }
  };

  return (
    <aside className="guide" data-open={open ? "true" : "false"} aria-label="Lão Thiên Cơ dẫn đường">
      {open && (
        <div className="guide-bubble" ref={bubbleRef}>
          <p aria-live="polite">
            <span key={line.n} className="reveal">
              {line.text}
            </span>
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
