import { describe, expect, it, vi } from "vitest";
import { act, render } from "@testing-library/react";
import TodayPanel from "@/components/TodayPanel";
import { BLOCK_STEP_MS } from "@/components/useBlocks";
import type { TodayReading } from "@/lib/types";

const today: TodayReading = {
  date: "2026-11-25",
  lunar: "15/10",
  dayCanChi: "Giáp Tý",
  character: "LaoThienCo",
  opening: "Hôm nay ta xem nhanh cho con vài điều.",
  areas: [
    { area: "SucKhoe", label: "Sức khỏe", level: "LuuY", line: "Nghỉ ngơi đủ giấc." },
    { area: "CongViec", label: "Công việc", level: "Thuan", line: "Việc gì cũng trôi chảy." },
    { area: "TienBac", label: "Tiền bạc", level: "Binh", line: "Giữ tay, đừng vội." },
    { area: "DiLai", label: "Đi lại", level: "Thuan", line: "Đường đi thuận lợi." },
  ],
  closing: "Thế thôi, con đi làm việc đi.",
};

describe("TodayPanel", () => {
  it("renders the four areas in the fixed order with Vietnamese level labels", () => {
    const { container } = render(<TodayPanel today={today} />);
    const items = Array.from(container.querySelectorAll("li"));
    expect(items).toHaveLength(4);
    expect(items.map((li) => li.querySelector(".area-name")?.textContent)).toEqual([
      "Công việc",
      "Đi lại",
      "Tiền bạc",
      "Sức khỏe",
    ]);
    expect(items.map((li) => li.querySelector(".level")?.textContent)).toEqual(["Thuận", "Thuận", "Bình", "Lưu ý"]);
    expect(items[0].textContent).toContain("Việc gì cũng trôi chảy.");
  });

  it("renders the heading, opening and closing lines", () => {
    window.matchMedia = ((q: string) => ({ matches: q.includes("reduced-motion"), media: q, addEventListener() {}, removeEventListener() {} })) as unknown as typeof window.matchMedia;
    const { container } = render(<TodayPanel today={today} />);
    expect(container.querySelector("h2")?.textContent).toContain("Hôm nay");
    expect(container.textContent).toContain("15/10");
    expect(container.textContent).toContain(today.opening);
    expect(container.textContent).toContain(today.closing);
  });

  it("shows the opening whole at once and the closing one block later", () => {
    window.matchMedia = ((q: string) => ({ matches: false, media: q, addEventListener() {}, removeEventListener() {} })) as unknown as typeof window.matchMedia;
    vi.useFakeTimers();
    try {
      const { container } = render(<TodayPanel today={today} />);
      expect(container.textContent).toContain(today.opening);
      expect(container.textContent).not.toContain(today.closing);
      act(() => {
        vi.advanceTimersByTime(BLOCK_STEP_MS);
      });
      expect(container.textContent).toContain(today.closing);
    } finally {
      vi.useRealTimers();
    }
  });
});

describe("todayShareText", () => {
  it("shares the date and the four levels, nothing about the birth", async () => {
    const { todayShareText } = await import("@/components/TodayPanel");
    expect(todayShareText(today)).toBe(
      "Vận hôm nay 25/11/2026 (15/10 âm lịch) theo Lão Thiên Cơ: Công việc thuận, Đi lại thuận, Tiền bạc bình, Sức khỏe lưu ý.",
    );
  });
});
