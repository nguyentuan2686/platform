"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import { InkLine } from "@/components/InkLine";
import { Seal } from "@/components/Seal";
import { Sage } from "@/components/Sage";
import { PALACE_LABELS, splitReading, type PalacePart } from "@/lib/palaces";
import type { Section } from "@/lib/types";

export const TICK_MS = 25; // ~25 ms per word (was 60): 2-3x faster
const GAP_TICKS = 6; // pause between lines

type Item = { key: string; kind: "title" | "line"; words: string[]; start: number };
type Block = { id: string; domId: string; items: Item[] };

function prefersReducedMotion(): boolean {
  return typeof window !== "undefined" && typeof window.matchMedia === "function"
    ? window.matchMedia("(prefers-reduced-motion: reduce)").matches
    : false;
}

/** The overview (greeting, Mệnh, Thân, Cục) as timed word items. */
function timeline(parts: { id: string; domId: string; title?: string; lines: string[] }[]) {
  const blocks: Block[] = [];
  const flat: Item[] = [];
  let cursor = 0;
  for (const s of parts) {
    const items: Item[] = [];
    const add = (key: string, kind: Item["kind"], text: string) => {
      const words = text.split(/\s+/).filter(Boolean);
      const item = { key, kind, words, start: cursor };
      cursor += words.length + GAP_TICKS;
      items.push(item);
      flat.push(item);
    };
    if (s.title) add(`${s.id}-t`, "title", s.title);
    s.lines.forEach((l, i) => add(`${s.id}-${i}`, "line", l));
    blocks.push({ id: s.id, domId: s.domId, items });
  }
  return { blocks, flat, total: cursor };
}

function PalaceTopic({ p, open, onToggle }: { p: PalacePart; open: boolean; onToggle: () => void }) {
  const label = PALACE_LABELS[p.key];
  const bodyId = `${p.domId}-body`;
  const lines = p.lines.length > 0 ? p.lines : ["Ta chưa có lời riêng cho cung này."];
  return (
    <section id={p.domId} className="topic-item" data-open={open ? "true" : "false"}>
      <h3 className="topic-h">
        <button type="button" aria-expanded={open} aria-controls={bodyId} onClick={onToggle}>
          <span className="topic-plain">{label?.plain ?? p.title}</span>
          {label && <span className="topic-tech"> (cung {label.technical})</span>}
          <span className="chev" aria-hidden="true" />
        </button>
      </h3>
      <div id={bodyId} className="topic-body">
        {open ? (
          lines.map((l, i) => <p key={i}>{l}</p>)
        ) : (
          <p className="topic-preview">{lines[0]}</p>
        )}
      </div>
      {(open || lines.length > 1 || lines[0].length > 120) && (
        <button type="button" className="more" onClick={onToggle} aria-controls={bodyId}>
          {open ? "Thu gọn" : "Xem thêm"}
        </button>
      )}
    </section>
  );
}

/**
 * Lão Thiên Cơ's basic reading, by topic. The overview inks in word by word (only the lines reached
 * so far are on the page, so the bubble grows instead of standing empty); each palace is a
 * collapsed topic showing its first line with "Xem thêm". A palace's generic meaning is not here:
 * it is in the shared glossary (PalaceGlossary). Board links open their palace.
 */
export default function Dialogue({ sections }: { sections: Section[] }) {
  const split = useMemo(() => splitReading(sections), [sections]);
  const { blocks, flat, total } = useMemo(() => timeline(split.overview), [split]);
  const [tick, setTick] = useState(0);
  const [open, setOpen] = useState<Set<string>>(() => new Set());
  const done = tick >= total;

  useEffect(() => {
    if (prefersReducedMotion()) setTick(total);
  }, [total]);

  useEffect(() => {
    if (done) return;
    const id = setInterval(() => setTick((t) => t + 1), TICK_MS);
    return () => clearInterval(id);
  }, [done]);

  let current = -1;
  for (let i = 0; i < flat.length; i++) if (flat[i].start <= tick) current = i;
  const currentRef = useRef<HTMLElement | null>(null);
  const follow = useRef(true);
  const [focus, setFocus] = useState<string | null>(null);

  // Stop following as soon as the reader takes over; a board link opens its palace.
  useEffect(() => {
    const stop = () => {
      follow.current = false;
    };
    const openId = (hash: string) => {
      follow.current = false;
      setTick(total);
      const id = hash.replace(/^#/, "");
      const p = split.palaces.find((x) => x.domId === id);
      if (p) setOpen((s) => new Set(s).add(p.key));
      if (id) setFocus(id);
    };
    const onKey = (e: KeyboardEvent) => {
      if (["PageUp", "PageDown", "ArrowUp", "ArrowDown", "Home", "End", " "].includes(e.key)) stop();
    };
    const onClick = (e: MouseEvent) => {
      const a = e.target instanceof Element ? e.target.closest<HTMLAnchorElement>('.board a[href^="#"]') : null;
      if (a) openId(a.getAttribute("href") ?? "");
    };
    const onHash = () => openId(window.location.hash);
    window.addEventListener("wheel", stop, { passive: true });
    window.addEventListener("touchmove", stop, { passive: true });
    window.addEventListener("keydown", onKey, { passive: true });
    window.addEventListener("hashchange", onHash);
    document.addEventListener("click", onClick);
    return () => {
      window.removeEventListener("wheel", stop);
      window.removeEventListener("touchmove", stop);
      window.removeEventListener("keydown", onKey);
      window.removeEventListener("hashchange", onHash);
      document.removeEventListener("click", onClick);
    };
  }, [total, split]);

  useEffect(() => {
    if (!focus) return;
    document.getElementById(focus)?.scrollIntoView?.({ block: "start" });
    setFocus(null);
  }, [focus]);

  useEffect(() => {
    if (done || current < 1 || !follow.current) return;
    currentRef.current?.scrollIntoView?.({ block: "nearest" });
  }, [current, done]);

  const count = (it: Item) => Math.max(0, Math.min(it.words.length, tick - it.start));
  const toggle = (key: string) =>
    setOpen((s) => {
      const n = new Set(s);
      if (n.has(key)) n.delete(key);
      else n.add(key);
      return n;
    });
  const allOpen = split.palaces.length > 0 && split.palaces.every((p) => open.has(p.key));

  return (
    <div className="reading">
      <div className="reading-head">
        <Sage mood="read" className="reading-sage" />
        <div className="reading-head-text">
          <h2 className="h-display">Lời Lão Thiên Cơ</h2>
          <p className="fine">Tổng quan trước, rồi từng việc trong đời. Bấm vào một mục để xem thêm.</p>
        </div>
      </div>

      <div className="bubble overview" id="tong-quan">
        {!done && (
          <button type="button" className="tag show-all" onClick={() => setTick(total)}>
            Hiện hết
          </button>
        )}
        {blocks.map((b) => {
          const shown = b.items.filter((it) => it.start <= tick);
          return (
            <section key={b.id} id={b.domId} className="say">
              {shown.map((it) => {
                const idx = flat.indexOf(it);
                const ref = (el: HTMLElement | null) => {
                  if (idx === current) currentRef.current = el;
                };
                return it.kind === "title" ? (
                  <h3 key={it.key} ref={ref} className="say-title">
                    <InkLine words={it.words} count={count(it)} />
                  </h3>
                ) : (
                  <p key={it.key} ref={ref}>
                    <InkLine words={it.words} count={count(it)} />
                  </p>
                );
              })}
            </section>
          );
        })}
      </div>

      {split.palaces.length > 0 && (
        <div className="topics">
          <div className="topics-head">
            <h3 className="topics-title">Từng việc trong đời</h3>
            <button
              type="button"
              className="link-button topics-all"
              onClick={() => setOpen(allOpen ? new Set() : new Set(split.palaces.map((p) => p.key)))}
            >
              {allOpen ? "Thu gọn tất cả" : "Mở tất cả"}
            </button>
          </div>
          {split.palaces.map((p) => (
            <PalaceTopic key={p.key} p={p} open={open.has(p.key)} onToggle={() => toggle(p.key)} />
          ))}
        </div>
      )}

      {split.extra.map((s) => (
        <section key={s.id} id={s.id} className="bubble say">
          {s.title && <h3 className="say-title">{s.title}</h3>}
          {s.lines.map((l, i) => (
            <p key={i}>{l}</p>
          ))}
        </section>
      ))}

      {split.closing && (
        <div className="bubble closing" id="closing">
          {split.closing.lines.map((l, i) => (
            <p key={i}>{l}</p>
          ))}
          {done && <Seal />}
        </div>
      )}
      {done && split.disclaimer && (
        <section id="disclaimer" className="disclaimer">
          {split.disclaimer.lines.map((l, i) => (
            <p key={i}>{l}</p>
          ))}
        </section>
      )}
    </div>
  );
}
