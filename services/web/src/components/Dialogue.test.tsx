import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act, cleanup, fireEvent, render, screen } from "@testing-library/react";
import Dialogue from "@/components/Dialogue";
import { BLOCK_FADE_MS, BLOCK_STEP_MS, SHOW_ALL_OVER } from "@/components/useBlocks";
import fixture from "@/test/reading-fixture.json";
import type { BasicReading, Section } from "@/lib/types";

const base = fixture as unknown as BasicReading;
// The fixture's palaces carry only the generic line; give Phu Thê and Quan Lộc lines of their own.
const sections: Section[] = base.sections.map((s) =>
  s.id === "PhuThe"
    ? { ...s, lines: [...s.lines, "Thái Dương chiếu Phu Thê: người thương thẳng thắn.", "Gặp Hóa Kỵ nên dễ hiểu lầm nhỏ."] }
    : s.id === "QuanLoc"
      ? { ...s, lines: [...s.lines, "Con làm việc bền bỉ."] }
      : s,
);
const line = (id: string, i: number) => sections.find((s) => s.id === id)!.lines[i];

function mockMotion(reduce: boolean) {
  window.matchMedia = vi.fn((q: string) => ({
    matches: reduce && q.includes("prefers-reduced-motion"),
    media: q,
    addEventListener: vi.fn(),
    removeEventListener: vi.fn(),
  })) as unknown as typeof window.matchMedia;
}
const text = (c: HTMLElement) => (c.querySelector("#tong-quan")?.textContent ?? "").replace(/\s+/g, " ");
const blocks = (c: HTMLElement) => Array.from(c.querySelectorAll<HTMLElement>("#tong-quan .reveal"));
const seal = () => screen.queryByRole("img", { name: "Ấn son" });
const showAll = () => screen.queryByRole("button", { name: "Hiện hết" });
const chip = (name: RegExp | string) => screen.getByRole("button", { name });

afterEach(() => {
  cleanup();
  vi.useRealTimers();
});

describe("Dialogue with reduced motion", () => {
  beforeEach(() => mockMotion(true));

  it("opens on Tổng quan · Mệnh: greeting, Mệnh's own lines, Thân, Cục and closing, with seal and disclaimer", () => {
    const { container } = render(<Dialogue sections={sections} />);
    expect(chip("Tổng quan · Mệnh").getAttribute("aria-pressed")).toBe("true");
    const t = text(container);
    for (const id of ["greeting", "than", "cuc", "closing"]) for (const l of sections.find((s) => s.id === id)!.lines) expect(t).toContain(l);
    expect(t).toContain(line("menh", 1));
    expect(t).not.toContain(line("menh", 0)); // generic meaning: in the glossary
    expect(t).not.toContain("Thái Dương chiếu Phu Thê"); // other topics are not on the page
    expect(seal()).not.toBeNull();
    expect(container.querySelector("#disclaimer")?.textContent).toContain("tham khảo");
  });

  it("shows only the picked topic, titled in plain words, without its generic meaning", () => {
    const { container } = render(<Dialogue sections={sections} />);
    fireEvent.click(chip("Tình duyên"));
    expect(chip("Tình duyên").getAttribute("aria-pressed")).toBe("true");
    const t = text(container);
    expect(t).toContain("Tình duyên, hôn nhân (cung Phu Thê)");
    expect(t).toContain("Gặp Hóa Kỵ nên dễ hiểu lầm nhỏ.");
    expect(t).not.toContain(line("PhuThe", 0));
    expect(t).not.toContain(line("greeting", 0));
  });

  it("lists Tổng quan and the 11 other palaces as compact chips", () => {
    render(<Dialogue sections={sections} />);
    const chips = screen.getAllByRole("button").filter((b) => b.classList.contains("topic-chip"));
    expect(chips).toHaveLength(12);
    expect(chips.map((c) => c.textContent)).toContain("Công việc");
  });

  it("a board cell picks its palace instead of jumping down the page, and is marked on the board", () => {
    const { container } = render(
      <div>
        <nav className="board">
          <a href="#cung-QuanLoc">Quan Lộc</a>
          <a href="#menh">Mệnh</a>
        </nav>
        <Dialogue sections={sections} />
      </div>,
    );
    const cell = screen.getByRole("link", { name: "Quan Lộc" });
    const ev = new MouseEvent("click", { bubbles: true, cancelable: true });
    act(() => {
      cell.dispatchEvent(ev);
    });
    expect(ev.defaultPrevented).toBe(true);
    expect(text(container)).toContain("Con làm việc bền bỉ.");
    expect(cell.getAttribute("aria-current")).toBe("true");
    fireEvent.click(screen.getByRole("link", { name: "Mệnh" }));
    expect(chip("Tổng quan · Mệnh").getAttribute("aria-pressed")).toBe("true");
    expect(cell.getAttribute("aria-current")).toBeNull();
  });
});

describe("Dialogue animating", () => {
  beforeEach(() => {
    mockMotion(false);
    vi.useFakeTimers();
  });
  const advance = (ms: number) =>
    act(() => {
      vi.advanceTimersByTime(ms);
    });

  const overviewBlocks = ["greeting", "than", "cuc", "closing"].reduce((n, id) => n + sections.find((s) => s.id === id)!.lines.length, 0) + sections.find((s) => s.id === "menh")!.lines.length - 1;

  it("shows a whole paragraph at once, one more every BLOCK_STEP_MS, so the bubble grows instead of standing empty", () => {
    const { container } = render(<Dialogue sections={sections} />);
    expect(blocks(container)).toHaveLength(1);
    expect(blocks(container)[0].textContent).toContain(line("greeting", 0)); // the whole first paragraph, no word-by-word
    expect(blocks(container)[0].classList.contains("reveal")).toBe(true);
    expect(seal()).toBeNull();
    advance(BLOCK_STEP_MS - 1);
    expect(blocks(container)).toHaveLength(1);
    advance(1);
    expect(blocks(container)).toHaveLength(2);
    for (let i = 0; i < overviewBlocks; i++) advance(BLOCK_STEP_MS);
    expect(blocks(container)).toHaveLength(overviewBlocks);
    expect(seal()).not.toBeNull();
    expect(showAll()).toBeNull();
  });

  it("paces blocks with a short fade and pause: 150-200 ms fade, 250-400 ms pause", () => {
    expect(BLOCK_FADE_MS).toBeGreaterThanOrEqual(150);
    expect(BLOCK_FADE_MS).toBeLessThanOrEqual(200);
    expect(BLOCK_STEP_MS - BLOCK_FADE_MS).toBeGreaterThanOrEqual(250);
    expect(BLOCK_STEP_MS - BLOCK_FADE_MS).toBeLessThanOrEqual(400);
  });

  it("offers Hiện hết only for a topic of more than 5 blocks; it reveals the topic and the seal at once", () => {
    expect(overviewBlocks).toBeGreaterThan(SHOW_ALL_OVER);
    const { container } = render(<Dialogue sections={sections} />);
    fireEvent.click(showAll()!);
    expect(blocks(container)).toHaveLength(overviewBlocks);
    expect(seal()).not.toBeNull();
    fireEvent.click(chip("Tình duyên")); // 2 blocks of its own: starts over, no Hiện hết
    expect(seal()).toBeNull();
    expect(blocks(container)).toHaveLength(1);
    expect(showAll()).toBeNull();
    advance(BLOCK_STEP_MS);
    expect(text(container)).toContain("Gặp Hóa Kỵ nên dễ hiểu lầm nhỏ.");
    expect(seal()).not.toBeNull();
  });
});
