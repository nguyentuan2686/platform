import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act, cleanup, fireEvent, render, screen } from "@testing-library/react";
import { InkStream } from "./InkStream";
import { BLOCK_STEP_MS } from "./useBlocks";

function motion(reduce: boolean) {
  vi.stubGlobal("matchMedia", (q: string) => ({
    matches: reduce && q.includes("prefers-reduced-motion"),
    media: q,
    addEventListener: () => {},
    removeEventListener: () => {},
  }));
}
const shown = (c: HTMLElement) => Array.from(c.querySelectorAll(".ink-stream .reveal")).map((e) => e.textContent?.trim());
const seal = () => screen.queryByRole("img", { name: "Ấn son" });
const showAll = () => screen.queryByRole("button", { name: "Hiện hết" });
const many = Array.from({ length: 7 }, (_, i) => `Câu thứ ${i + 1}. `);

beforeEach(() => {
  vi.useFakeTimers();
});
afterEach(() => {
  cleanup();
  vi.useRealTimers();
  vi.unstubAllGlobals();
});

describe("InkStream", () => {
  it("shows every sentence at once under reduced motion, and the seal when done", () => {
    motion(true);
    const { container } = render(<InkStream sentences={["Một hai ba. ", "Bốn năm sáu."]} done />);
    expect(shown(container)).toEqual(["Một hai ba.", "Bốn năm sáu."]);
    expect(seal()).toBeTruthy();
    expect(showAll()).toBeNull();
  });

  it("shows a whole sentence at once, the next after BLOCK_STEP_MS", async () => {
    motion(false);
    const { container } = render(<InkStream sentences={["Một hai ba bốn năm. ", "Sáu bảy."]} done />);
    expect(shown(container)).toEqual(["Một hai ba bốn năm."]);
    expect(seal()).toBeNull();
    await act(() => vi.advanceTimersByTimeAsync(BLOCK_STEP_MS));
    expect(shown(container)).toEqual(["Một hai ba bốn năm.", "Sáu bảy."]);
    expect(seal()).toBeTruthy();
  });

  it("keeps the pace for sentences that arrive later", async () => {
    motion(false);
    const { container, rerender } = render(<InkStream sentences={["Một hai."]} done={false} />);
    await act(() => vi.advanceTimersByTimeAsync(2000));
    expect(shown(container)).toHaveLength(1);
    rerender(<InkStream sentences={["Một hai. ", "Ba bốn. ", "Năm."]} done={false} />);
    expect(shown(container)).toHaveLength(1);
    await act(() => vi.advanceTimersByTimeAsync(BLOCK_STEP_MS));
    expect(shown(container)).toHaveLength(2);
    await act(() => vi.advanceTimersByTimeAsync(BLOCK_STEP_MS));
    expect(shown(container)).toHaveLength(3);
  });

  it("offers no 'Hiện hết' for a short answer (5 sentences or fewer)", () => {
    motion(false);
    render(<InkStream sentences={many.slice(0, 5)} done />);
    expect(showAll()).toBeNull();
  });

  it("'Hiện hết' on a long answer reveals everything and then the seal; no seal before that", () => {
    motion(false);
    const { container } = render(<InkStream sentences={many} done />);
    expect(seal()).toBeNull();
    fireEvent.click(showAll()!);
    expect(shown(container)).toHaveLength(7);
    expect(seal()).toBeTruthy();
    expect(showAll()).toBeNull();
  });

  it("shows no seal while the stream is not done, even when every sentence is visible", () => {
    motion(true);
    render(<InkStream sentences={["Một hai."]} done={false} />);
    expect(seal()).toBeNull();
  });

  it("scrolls the newest sentence into view", async () => {
    motion(false);
    const scroll = vi.fn();
    Element.prototype.scrollIntoView = scroll;
    render(<InkStream sentences={["Một hai ba. ", "Bốn."]} done={false} />);
    await act(() => vi.advanceTimersByTimeAsync(BLOCK_STEP_MS));
    expect(scroll).toHaveBeenCalledWith({ block: "nearest" });
  });
});
