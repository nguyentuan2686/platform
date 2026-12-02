import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, render, screen } from "@testing-library/react";
import { InkStream } from "./InkStream";

const shown = (c: HTMLElement) => Array.from(c.querySelectorAll(".ink-stream .ink-sentence")).map((e) => e.textContent?.trim());
const seal = () => screen.queryByRole("img", { name: "Ấn son" });

afterEach(cleanup);

describe("InkStream", () => {
  it("shows every sentence that has arrived at once, in one bubble that fades in", () => {
    const { container } = render(<InkStream sentences={["Một hai ba. ", "Bốn năm sáu."]} done={false} />);
    expect(shown(container)).toEqual(["Một hai ba.", "Bốn năm sáu."]);
    expect(container.querySelector(".ink-stream .bubble")?.classList.contains("reveal")).toBe(true);
    expect(screen.queryByRole("button", { name: "Hiện hết" })).toBeNull();
  });

  it("adds sentences as they stream in, without waiting on a timer", () => {
    const { container, rerender } = render(<InkStream sentences={["Một hai."]} done={false} />);
    rerender(<InkStream sentences={["Một hai. ", "Ba bốn. ", "Năm."]} done={false} />);
    expect(shown(container)).toEqual(["Một hai.", "Ba bốn.", "Năm."]);
  });

  it("stamps the seal only when the stream is done", () => {
    const { rerender } = render(<InkStream sentences={["Một hai."]} done={false} />);
    expect(seal()).toBeNull();
    rerender(<InkStream sentences={["Một hai."]} done />);
    expect(seal()).toBeTruthy();
  });

  it("scrolls the newest sentence into view while streaming", () => {
    const scroll = vi.fn();
    Element.prototype.scrollIntoView = scroll;
    const { rerender } = render(<InkStream sentences={["Một hai ba."]} done={false} />);
    rerender(<InkStream sentences={["Một hai ba. ", "Bốn."]} done={false} />);
    expect(scroll).toHaveBeenCalledWith({ block: "nearest" });
  });
});
