import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act, cleanup, fireEvent, render, screen } from "@testing-library/react";
import { Guide } from "@/components/Guide";
import { GUIDE_LINES } from "@/content/guideLines";

function motion(reduce: boolean, mobile = false) {
  window.matchMedia = vi.fn((q: string) => ({
    matches: (reduce && q.includes("reduced-motion")) || (mobile && q.includes("max-width")),
    media: q,
    addEventListener: vi.fn(),
    removeEventListener: vi.fn(),
  })) as unknown as typeof window.matchMedia;
}
const bubble = () => document.querySelector(".guide-bubble")?.textContent?.replace("×", "").replace(/\s+/g, " ").trim() ?? null;

beforeEach(() => window.sessionStorage.clear());
afterEach(() => {
  cleanup();
  vi.useRealTimers();
});

describe("Guide", () => {
  it("greets with a line of the page's pool", () => {
    motion(true);
    render(<Guide page="home" />);
    expect(GUIDE_LINES["greet.home"]).toContain(bubble());
  });

  it("shows the whole line at once (a short fade, no typing), with motion on too", () => {
    motion(false);
    render(<Guide page="home" />);
    expect(GUIDE_LINES["greet.home"]).toContain(bubble());
    expect(document.querySelector(".guide-bubble .reveal")).not.toBeNull();
  });

  it("explains the field the visitor focuses, and keeps the line while the same field is used", () => {
    motion(true);
    render(
      <div>
        <Guide page="home" />
        <div data-guide="date">
          <input aria-label="d" />
        </div>
        <input aria-label="t" data-guide="time" />
      </div>,
    );
    fireEvent.focusIn(screen.getByLabelText("d"));
    const dateLine = bubble();
    expect(GUIDE_LINES["field.date"]).toContain(dateLine);
    fireEvent.click(screen.getByLabelText("d"));
    expect(bubble()).toBe(dateLine);
    fireEvent.focusIn(screen.getByLabelText("t"));
    expect(GUIDE_LINES["field.time"]).toContain(bubble());
  });

  it("collapses to the avatar, stays collapsed for the tab, and reopens on the avatar", () => {
    motion(true);
    render(<Guide page="ask" />);
    fireEvent.click(screen.getByRole("button", { name: "Thu gọn lời Lão Thiên Cơ" }));
    expect(bubble()).toBeNull();
    cleanup();
    render(<Guide page="ask" />);
    expect(bubble()).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: "Nghe Lão Thiên Cơ nói" }));
    expect(bubble()).not.toBeNull();
  });

  it("folds away by itself on a phone", () => {
    motion(true, true);
    vi.useFakeTimers();
    render(<Guide page="today" />);
    expect(bubble()).not.toBeNull();
    act(() => {
      vi.advanceTimersByTime(8000);
    });
    expect(bubble()).toBeNull();
    expect(screen.getByRole("button", { name: "Nghe Lão Thiên Cơ nói" })).toBeTruthy();
  });
});

describe("Guide on desktop", () => {
  it("folds away after a longer while so it never stays over the page", () => {
    motion(true, false);
    vi.useFakeTimers();
    render(<Guide page="today" />);
    act(() => {
      vi.advanceTimersByTime(8000);
    });
    expect(bubble()).not.toBeNull();
    act(() => {
      vi.advanceTimersByTime(5000);
    });
    expect(bubble()).toBeNull();
    vi.useRealTimers();
  });
});
