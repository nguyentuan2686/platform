"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import { Seal } from "@/components/Seal";
import { Sage } from "@/components/Sage";
import { SHOW_ALL_OVER, useBlocks } from "@/components/useBlocks";
import { PALACE_LABELS, splitReading, type ReadingPart } from "@/lib/palaces";
import type { Section } from "@/lib/types";

const OVERVIEW = "menh";

/** One block of speech: a paragraph, the section's title riding on its first paragraph. */
type Block = { key: string; partId: string; title?: string; text: string };

/** The parts of the selected topic as reveal blocks. */
function toBlocks(parts: ReadingPart[]): Block[] {
  return parts.flatMap((s) =>
    (s.lines.length > 0 ? s.lines : ["Ta chưa có lời riêng cho cung này."]).map((text, i) => ({
      key: `${s.id}-${i}`,
      partId: s.id,
      title: i === 0 ? s.title : undefined,
      text,
    })),
  );
}

/** The domId a board link points at ("#menh", "#cung-PhuThe") → the topic key. */
function keyOfHash(hash: string, palaceKeys: Set<string>): string | null {
  const id = hash.replace(/^#/, "");
  if (id === "menh") return OVERVIEW;
  const k = id.replace(/^cung-/, "");
  return palaceKeys.has(k) ? k : null;
}

/** One topic, a paragraph at a time from the start each time a topic is picked (keyed by the parent). */
function TopicText({ parts, disclaimer }: { parts: ReadingPart[]; disclaimer?: Section }) {
  const blocks = useMemo(() => toBlocks(parts), [parts]);
  const { shown, all, showAll } = useBlocks(blocks.length);
  const done = shown >= blocks.length;
  const visible = blocks.slice(0, shown);
  return (
    <>
      <div className="bubble overview" id="tong-quan" aria-live="polite">
        {!done && !all && blocks.length > SHOW_ALL_OVER && (
          <button type="button" className="tag show-all" onClick={showAll}>
            Hiện hết
          </button>
        )}
        {parts.map((part) => {
          const mine = visible.filter((b) => b.partId === part.id);
          if (mine.length === 0) return null;
          return (
            <section key={part.id} id={part.domId} className="say">
              {mine.map((b) => (
                <div key={b.key} className="reveal">
                  {b.title && <h3 className="say-title">{b.title}</h3>}
                  <p>{b.text}</p>
                </div>
              ))}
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
 * topic; the panel shows only that topic's words, a paragraph at a time (only blocks reached so far are on
 * the page, so the bubble grows instead of standing empty). The default is Mệnh with the overview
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
