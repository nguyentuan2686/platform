"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import { InkLine } from "@/components/InkLine";
import { Seal } from "@/components/Seal";
import { Sage } from "@/components/Sage";
import { PALACE_LABELS, splitReading, type ReadingPart } from "@/lib/palaces";
import type { Section } from "@/lib/types";

export const TICK_MS = 25; // ~25 ms per word (was 60): 2-3x faster
const GAP_TICKS = 6; // pause between lines
const OVERVIEW = "menh";

type Item = { key: string; kind: "title" | "line"; words: string[]; start: number };
type Block = { id: string; domId: string; items: Item[] };

function prefersReducedMotion(): boolean {
  return typeof window !== "undefined" && typeof window.matchMedia === "function"
    ? window.matchMedia("(prefers-reduced-motion: reduce)").matches
    : false;
}

/** The parts of the selected topic as timed word items. */
function timeline(parts: ReadingPart[]) {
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
    (s.lines.length > 0 ? s.lines : ["Ta chưa có lời riêng cho cung này."]).forEach((l, i) => add(`${s.id}-${i}`, "line", l));
    blocks.push({ id: s.id, domId: s.domId, items });
  }
  return { blocks, flat, total: cursor };
}

/** The domId a board link points at ("#menh", "#cung-PhuThe") → the topic key. */
function keyOfHash(hash: string, palaceKeys: Set<string>): string | null {
  const id = hash.replace(/^#/, "");
  if (id === "menh") return OVERVIEW;
  const k = id.replace(/^cung-/, "");
  return palaceKeys.has(k) ? k : null;
}

/** One topic's words, inked in from the start each time a topic is picked (keyed by the parent). */
function TopicText({ parts, disclaimer }: { parts: ReadingPart[]; disclaimer?: Section }) {
  const { blocks, total } = useMemo(() => timeline(parts), [parts]);
  const [tick, setTick] = useState(0);
  const done = tick >= total;
  useEffect(() => {
    if (prefersReducedMotion()) setTick(total);
  }, [total]);
  useEffect(() => {
    if (done) return;
    const id = setInterval(() => setTick((t) => t + 1), TICK_MS);
    return () => clearInterval(id);
  }, [done]);
  const count = (it: Item) => Math.max(0, Math.min(it.words.length, tick - it.start));
  return (
    <>
      <div className="bubble overview" id="tong-quan" aria-live="polite">
        {!done && (
          <button type="button" className="tag show-all" onClick={() => setTick(total)}>
            Hiện hết
          </button>
        )}
        {blocks.map((b) => {
          const shown = b.items.filter((it) => it.start <= tick);
          return (
            <section key={b.id} id={b.domId} className="say">
              {shown.map((it) =>
                it.kind === "title" ? (
                  <h3 key={it.key} className="say-title">
                    <InkLine words={it.words} count={count(it)} />
                  </h3>
                ) : (
                  <p key={it.key}>
                    <InkLine words={it.words} count={count(it)} />
                  </p>
                ),
              )}
            </section>
          );
        })}
        {done && <Seal />}
      </div>
      {done && disclaimer && (
        <section id="disclaimer" className="disclaimer">
          {disclaimer.lines.map((l, i) => (
            <p key={i}>{l}</p>
          ))}
        </section>
      )}
    </>
  );
}

/**
 * Lão Thiên Cơ's basic reading, one topic at a time. The board (or the compact topic list) picks a
 * topic; the panel shows only that topic's words, inked in (only lines reached so far are on the
 * page, so the bubble grows instead of standing empty). The default is Mệnh with the overview
 * (greeting, Thân, Cục). A palace's generic meaning is in the shared glossary, not here.
 */
export default function Dialogue({ sections }: { sections: Section[] }) {
  const split = useMemo(() => splitReading(sections), [sections]);
  const palaceKeys = useMemo(() => new Set(split.palaces.map((p) => p.key)), [split]);
  const [selected, setSelected] = useState<string>(OVERVIEW);
  const parts: ReadingPart[] = useMemo(() => {
    const overview: ReadingPart[] = [
      ...split.overview,
      ...split.extra.map((s) => ({ id: s.id, domId: s.id, title: s.title, lines: s.lines })),
      ...(split.closing ? [{ id: "closing", domId: "closing", lines: split.closing.lines }] : []),
    ];
    if (selected === OVERVIEW) return overview;
    const p = split.palaces.find((x) => x.key === selected);
    return p ? [p] : overview;
  }, [selected, split]);
  const panel = useRef<HTMLDivElement | null>(null);

  // Board cells pick the topic (no jump down the page); the picked cell is marked on the board.
  useEffect(() => {
    const onClick = (e: MouseEvent) => {
      const a = e.target instanceof Element ? e.target.closest<HTMLAnchorElement>('.board a[href^="#"]') : null;
      if (!a) return;
      const k = keyOfHash(a.getAttribute("href") ?? "", palaceKeys);
      if (!k) return;
      e.preventDefault();
      setSelected(k);
      if (typeof window.matchMedia === "function" && window.matchMedia("(max-width: 899px)").matches) {
        panel.current?.scrollIntoView?.({ block: "start" });
      }
    };
    document.addEventListener("click", onClick);
    const initial = keyOfHash(window.location.hash, palaceKeys);
    if (initial) setSelected(initial);
    return () => document.removeEventListener("click", onClick);
  }, [palaceKeys]);

  useEffect(() => {
    const cells = document.querySelectorAll<HTMLAnchorElement>('.board a[href^="#"]');
    cells.forEach((c) => {
      const on = keyOfHash(c.getAttribute("href") ?? "", palaceKeys) === selected;
      if (on) c.setAttribute("aria-current", "true");
      else c.removeAttribute("aria-current");
    });
  }, [selected, palaceKeys]);

  const topics = [
    { key: OVERVIEW, label: "Tổng quan · Mệnh" },
    ...split.palaces.map((p) => ({ key: p.key, label: PALACE_LABELS[p.key]?.plain.split(",")[0] ?? p.title ?? p.key })),
  ];

  return (
    <div className="reading" ref={panel}>
      <div className="reading-head">
        <Sage mood="read" className="reading-sage" />
        <div className="reading-head-text">
          <h2 className="h-display">Lời Lão Thiên Cơ</h2>
          <p className="fine">Bấm một cung trên lá số, hoặc chọn một mục dưới đây.</p>
        </div>
      </div>

      <nav className="topic-picker" aria-label="Chọn mục để đọc">
        {topics.map((t) => (
          <button key={t.key} type="button" className="topic-chip" aria-pressed={selected === t.key} onClick={() => setSelected(t.key)}>
            {t.label}
          </button>
        ))}
      </nav>

      <TopicText key={selected} parts={parts} disclaimer={split.disclaimer} />
    </div>
  );
}
