"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { Seal } from "@/components/Seal";
import { Sage } from "@/components/Sage";
import { PALACE_LABELS, splitReading, type ReadingPart } from "@/lib/palaces";
import type { Section } from "@/lib/types";

const OVERVIEW = "menh";
/** The opener and closer of reading-tuvi's basic reading: chat flourish, not part of the chart view. */
const FLOURISH = new Set(["greeting", "closing"]);

/** The domId a board link points at ("#menh", "#cung-PhuThe") → the topic key. */
function keyOfHash(hash: string, palaceKeys: Set<string>): string | null {
  const id = hash.replace(/^#/, "");
  if (id === "menh") return OVERVIEW;
  const k = id.replace(/^cung-/, "");
  return palaceKeys.has(k) ? k : null;
}

/**
 * One topic's words, all at once in one bubble. The bubble fades in the first time the topic is
 * opened (`fresh`, captured at mount: the parent keys this by topic); a topic seen before shows
 * instantly. Reduced motion never animates (CSS).
 */
function TopicText({ parts, disclaimer, fresh }: { parts: ReadingPart[]; disclaimer?: Section; fresh: boolean }) {
  const [animate] = useState(fresh);
  return (
    <>
      <div className={`bubble overview${animate ? " reveal" : ""}`} id="tong-quan" aria-live="polite">
        {parts.map((part) => (
          <section key={part.id} id={part.domId} className="say">
            {part.title && <h3 className="say-title">{part.title}</h3>}
            {(part.lines.length > 0 ? part.lines : ["Ta chưa có lời riêng cho cung này."]).map((l, i) => (
              <p key={i}>{l}</p>
            ))}
          </section>
        ))}
        <Seal />
      </div>
      {disclaimer && (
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
 * Lão Thiên Cơ's basic reading. "Tổng quan" (Mệnh, Thân, Cục) and "Chi tiết" (one palace at a time,
 * picked from the chips or the board) are two separate views. A palace's generic meaning is in
 * the shared glossary, not here; the chat greeting and closing are left out of the chart view.
 */
export default function Dialogue({ sections }: { sections: Section[] }) {
  const split = useMemo(() => splitReading(sections), [sections]);
  const palaceKeys = useMemo(() => new Set(split.palaces.map((p) => p.key)), [split]);
  const [selected, setSelected] = useState<string>(OVERVIEW);
  const [lastPalace, setLastPalace] = useState<string | undefined>(split.palaces[0]?.key);
  const [seen, setSeen] = useState<Set<string>>(() => new Set());
  const pick = useCallback((k: string) => {
    setSelected(k);
    if (k !== OVERVIEW) setLastPalace(k);
  }, []);
  useEffect(() => {
    setSeen((s) => (s.has(selected) ? s : new Set(s).add(selected)));
  }, [selected]);

  const parts: ReadingPart[] = useMemo(() => {
    const overview: ReadingPart[] = [
      ...split.overview.filter((p) => !FLOURISH.has(p.id)),
      ...split.extra.filter((s) => !FLOURISH.has(s.id)).map((s) => ({ id: s.id, domId: s.id, title: s.title, lines: s.lines })),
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
      pick(k);
      if (typeof window.matchMedia === "function" && window.matchMedia("(max-width: 899px)").matches) {
        panel.current?.scrollIntoView?.({ block: "start" });
      }
    };
    document.addEventListener("click", onClick);
    const initial = keyOfHash(window.location.hash, palaceKeys);
    if (initial) pick(initial);
    return () => document.removeEventListener("click", onClick);
  }, [palaceKeys, pick]);

  useEffect(() => {
    const cells = document.querySelectorAll<HTMLAnchorElement>('.board a[href^="#"]');
    cells.forEach((c) => {
      const on = keyOfHash(c.getAttribute("href") ?? "", palaceKeys) === selected;
      if (on) c.setAttribute("aria-current", "true");
      else c.removeAttribute("aria-current");
    });
  }, [selected, palaceKeys]);

  const detail = selected !== OVERVIEW;
  const chips = split.palaces.map((p) => ({ key: p.key, label: PALACE_LABELS[p.key]?.plain.split(",")[0] ?? p.title ?? p.key }));

  return (
    <div className="reading" ref={panel}>
      <div className="reading-head">
        <Sage mood="read" className="reading-sage" />
        <div className="reading-head-text">
          <h2 className="h-display">Lời Lão Thiên Cơ</h2>
          <p className="fine">Xem tổng quan, hoặc bấm một cung trên lá số để đọc chi tiết.</p>
        </div>
      </div>

      <div className="reading-mode" role="group" aria-label="Phần đọc">
        <button type="button" aria-pressed={!detail} onClick={() => pick(OVERVIEW)}>
          Tổng quan
        </button>
        <button type="button" aria-pressed={detail} disabled={!lastPalace} onClick={() => lastPalace && pick(lastPalace)}>
          Chi tiết từng cung
        </button>
      </div>

      {detail && (
        <nav className="topic-picker" aria-label="Chọn cung để đọc">
          {chips.map((t) => (
            <button key={t.key} type="button" className="topic-chip" aria-pressed={selected === t.key} onClick={() => pick(t.key)}>
              {t.label}
            </button>
          ))}
        </nav>
      )}

      <TopicText key={selected} parts={parts} disclaimer={split.disclaimer} fresh={!seen.has(selected)} />
    </div>
  );
}
