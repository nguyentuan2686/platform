import { afterEach, describe, expect, it } from "vitest";
import { act, cleanup, fireEvent, render, screen } from "@testing-library/react";
import Dialogue from "@/components/Dialogue";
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
const linesOf = (id: string) => sections.find((s) => s.id === id)?.lines ?? [];

const bubble = (c: HTMLElement) => c.querySelector<HTMLElement>("#tong-quan")!;
const text = (c: HTMLElement) => (bubble(c).textContent ?? "").replace(/\s+/g, " ");
const seal = () => screen.queryByRole("img", { name: "Ấn son" });
const btn = (name: RegExp | string) => screen.getByRole("button", { name });
const chips = () => screen.queryAllByRole("button").filter((b) => b.classList.contains("topic-chip"));

afterEach(cleanup);

describe("Dialogue", () => {
  it("opens on Tổng quan: Mệnh's own lines, Thân and Cục, without the chat greeting or closing; seal and disclaimer", () => {
    const { container } = render(<Dialogue sections={sections} />);
    expect(btn("Tổng quan").getAttribute("aria-pressed")).toBe("true");
    const t = text(container);
    for (const id of ["than", "cuc"]) for (const l of linesOf(id)) expect(t).toContain(l);
    expect(t).toContain(line("menh", 1));
    expect(t).not.toContain(line("menh", 0)); // generic meaning: in the glossary
    for (const id of ["greeting", "closing"]) for (const l of linesOf(id)) expect(t).not.toContain(l);
    expect(t).not.toContain("Thái Dương chiếu Phu Thê"); // palaces are under Chi tiết
    expect(chips()).toHaveLength(0); // no palace chips in the overview
    expect(seal()).not.toBeNull();
    expect(container.querySelector("#disclaimer")?.textContent).toContain("tham khảo");
  });

  it("Chi tiết từng cung lists the 11 palaces as chips (no Tổng quan among them) and shows one palace", () => {
    const { container } = render(<Dialogue sections={sections} />);
    fireEvent.click(btn("Chi tiết từng cung"));
    expect(btn("Chi tiết từng cung").getAttribute("aria-pressed")).toBe("true");
    expect(chips()).toHaveLength(11);
    expect(chips().map((c) => c.textContent)).not.toContain("Tổng quan · Mệnh");
    expect(chips().map((c) => c.textContent)).toContain("Công việc");
    expect(chips().filter((c) => c.getAttribute("aria-pressed") === "true")).toHaveLength(1);
    fireEvent.click(btn("Tình duyên"));
    const t = text(container);
    expect(t).toContain("Tình duyên, hôn nhân (cung Phu Thê)");
    expect(t).toContain("Gặp Hóa Kỵ nên dễ hiểu lầm nhỏ.");
    expect(t).not.toContain(line("PhuThe", 0));
    expect(t).not.toContain(line("than", 0));
  });

  it("returns to the last palace read when Chi tiết is picked again", () => {
    const { container } = render(<Dialogue sections={sections} />);
    fireEvent.click(btn("Chi tiết từng cung"));
    fireEvent.click(btn("Công việc"));
    fireEvent.click(btn("Tổng quan"));
    fireEvent.click(btn("Chi tiết từng cung"));
    expect(text(container)).toContain("Con làm việc bền bỉ.");
  });

  it("shows a whole topic at once, fading in the bubble only the first time it is opened", () => {
    const { container } = render(<Dialogue sections={sections} />);
    expect(text(container)).toContain(linesOf("cuc")[0]); // everything at once, no stepwise reveal
    expect(bubble(container).classList.contains("reveal")).toBe(true);
    fireEvent.click(btn("Chi tiết từng cung"));
    fireEvent.click(btn("Tình duyên"));
    expect(bubble(container).classList.contains("reveal")).toBe(true); // first time: fades in
    fireEvent.click(btn("Tổng quan"));
    expect(bubble(container).classList.contains("reveal")).toBe(false); // seen: instant
    fireEvent.click(btn("Chi tiết từng cung"));
    fireEvent.click(btn("Tình duyên"));
    expect(bubble(container).classList.contains("reveal")).toBe(false);
    expect(screen.queryByRole("button", { name: "Hiện hết" })).toBeNull();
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
    expect(btn("Chi tiết từng cung").getAttribute("aria-pressed")).toBe("true");
    expect(text(container)).toContain("Con làm việc bền bỉ.");
    expect(cell.getAttribute("aria-current")).toBe("true");
    fireEvent.click(screen.getByRole("link", { name: "Mệnh" }));
    expect(btn("Tổng quan").getAttribute("aria-pressed")).toBe("true");
    expect(cell.getAttribute("aria-current")).toBeNull();
  });
});
