import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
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
const generic = (id: string) => sections.find((s) => s.id === id)!.lines[0];

function mockMotion(reduce: boolean) {
  window.matchMedia = vi.fn((q: string) => ({
    matches: reduce && q.includes("prefers-reduced-motion"),
    media: q,
    addEventListener: vi.fn(),
    removeEventListener: vi.fn(),
  })) as unknown as typeof window.matchMedia;
}
const overviewWords = (c: HTMLElement) => Array.from(c.querySelectorAll<HTMLElement>("#tong-quan .w"));
const seal = () => screen.queryByRole("img", { name: "Ấn son" });
const showAll = () => screen.queryByRole("button", { name: "Hiện hết" });
const topic = (name: RegExp) => screen.getByRole("button", { name });

afterEach(() => {
  cleanup();
  vi.useRealTimers();
});

describe("Dialogue with reduced motion", () => {
  beforeEach(() => mockMotion(true));

  it("shows the whole overview at once, plus the seal and the disclaimer", () => {
    const { container } = render(<Dialogue sections={sections} />);
    const text = (container.querySelector("#tong-quan")!.textContent ?? "").replace(/\s+/g, " ");
    for (const id of ["greeting", "than", "cuc"]) for (const l of sections.find((s) => s.id === id)!.lines) expect(text).toContain(l);
    expect(text).toContain(sections.find((s) => s.id === "menh")!.lines[1]);
    expect(overviewWords(container).every((w) => w.dataset.on === "true")).toBe(true);
    expect(seal()).not.toBeNull();
    expect(showAll()).toBeNull();
    expect(container.querySelector("#disclaimer")?.textContent).toContain("tham khảo");
  });

  it("gives sections the ids the board links to", () => {
    const { container } = render(<Dialogue sections={sections} />);
    for (const id of ["menh", "than", "cuc", "cung-PhuMau", "cung-QuanLoc", "cung-ThienDi", "cung-HuynhDe"]) {
      expect(container.querySelector(`section#${id}`), id).not.toBeNull();
    }
    expect(container.querySelector("#cung-Menh")).toBeNull();
  });

  it("titles palaces in plain words with the technical name, and leaves the generic meaning out", () => {
    const { container } = render(<Dialogue sections={sections} />);
    expect(topic(/Tình duyên, hôn nhân\s*\(cung Phu Thê\)/)).toBeTruthy();
    expect(topic(/Công việc, sự nghiệp\s*\(cung Quan Lộc\)/)).toBeTruthy();
    expect(container.querySelector("#menh h3")?.textContent).toContain("Bản thân, tính cách (cung Mệnh)");
    const all = container.textContent ?? "";
    expect(all).not.toContain(generic("PhuThe"));
    expect(all).not.toContain(generic("menh"));
  });

  it("collapses each palace to a preview and opens it with Xem thêm", () => {
    const { container } = render(<Dialogue sections={sections} />);
    const phuThe = container.querySelector("#cung-PhuThe")!;
    const head = topic(/Tình duyên/);
    expect(head.getAttribute("aria-expanded")).toBe("false");
    expect(phuThe.textContent).toContain("Thái Dương chiếu Phu Thê");
    expect(phuThe.textContent).not.toContain("Gặp Hóa Kỵ");
    fireEvent.click(phuThe.querySelector(".more")!);
    expect(head.getAttribute("aria-expanded")).toBe("true");
    expect(phuThe.textContent).toContain("Gặp Hóa Kỵ");
    fireEvent.click(head);
    expect(head.getAttribute("aria-expanded")).toBe("false");
  });

  it("opens and closes every topic at once", () => {
    render(<Dialogue sections={sections} />);
    fireEvent.click(screen.getByRole("button", { name: "Mở tất cả" }));
    expect(topic(/Tình duyên/).getAttribute("aria-expanded")).toBe("true");
    expect(topic(/Công việc/).getAttribute("aria-expanded")).toBe("true");
    fireEvent.click(screen.getByRole("button", { name: "Thu gọn tất cả" }));
    expect(topic(/Công việc/).getAttribute("aria-expanded")).toBe("false");
  });

  it("puts the disclaimer after the seal", () => {
    const { container } = render(<Dialogue sections={sections} />);
    const s = container.querySelector(".seal-stamp")!;
    const d = container.querySelector("#disclaimer")!;
    expect(s.compareDocumentPosition(d) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
  });
});

describe("Dialogue animating", () => {
  beforeEach(() => {
    mockMotion(false);
    vi.useFakeTimers();
    Element.prototype.scrollIntoView = vi.fn();
  });
  const advance = (ms: number) =>
    act(() => {
      vi.advanceTimersByTime(ms);
    });

  it("only puts lines on the page once reached, so the bubble grows instead of standing empty", () => {
    const { container } = render(<Dialogue sections={sections} />);
    const lines = () => container.querySelectorAll("#tong-quan p, #tong-quan h3").length;
    const first = lines();
    expect(first).toBeLessThanOrEqual(1);
    expect(seal()).toBeNull();
    expect(container.querySelector("#disclaimer")).toBeNull();
    expect(showAll()).not.toBeNull();
    advance(1000);
    expect(lines()).toBeGreaterThan(first);
    advance(10 * 60 * 1000);
    expect(overviewWords(container).every((w) => w.dataset.on === "true")).toBe(true);
    expect(seal()).not.toBeNull();
    expect(showAll()).toBeNull();
  });

  it("types at ~25 ms a word: the first 20 words are in within 800 ms", () => {
    const { container } = render(<Dialogue sections={sections} />);
    advance(800);
    expect(overviewWords(container).filter((w) => w.dataset.on === "true").length).toBeGreaterThanOrEqual(20);
  });

  it("Hiện hết reveals the whole overview and the seal immediately", () => {
    const { container } = render(<Dialogue sections={sections} />);
    advance(100);
    fireEvent.click(showAll()!);
    expect(overviewWords(container).every((w) => w.dataset.on === "true")).toBe(true);
    expect(seal()).not.toBeNull();
    expect(showAll()).toBeNull();
  });

  it("follows the line being revealed until the reader scrolls", () => {
    render(<Dialogue sections={sections} />);
    advance(1500);
    expect(Element.prototype.scrollIntoView).toHaveBeenCalledWith({ block: "nearest" });
    (Element.prototype.scrollIntoView as ReturnType<typeof vi.fn>).mockClear();
    act(() => {
      window.dispatchEvent(new Event("wheel"));
    });
    advance(20000);
    expect(Element.prototype.scrollIntoView).not.toHaveBeenCalledWith({ block: "nearest" });
  });

  it("opens the palace a board link points at", () => {
    render(
      <div>
        <nav className="board">
          <a href="#cung-QuanLoc">Quan Lộc</a>
        </nav>
        <Dialogue sections={sections} />
      </div>,
    );
    advance(100);
    fireEvent.click(screen.getByRole("link", { name: "Quan Lộc" }));
    expect(topic(/Công việc/).getAttribute("aria-expanded")).toBe("true");
    expect(showAll()).toBeNull();
  });
});
