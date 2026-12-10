import { afterEach, describe, expect, it } from "vitest";
import { cleanup, render, screen } from "@testing-library/react";
import Year, { metadata } from "@/app/vi/tu-vi-2027/page";
import ZodiacPage, { generateStaticParams } from "@/app/vi/tu-vi-2027/[slug]/page";

afterEach(cleanup);

describe("/vi/tu-vi-2027", () => {
  it("is an indexable article page linking to the 12 signs and to the free chart", () => {
    expect(metadata.robots).toMatchObject({ index: true });
    render(<Year />);
    expect(screen.getByRole("heading", { level: 1 }).textContent).toBe("Tử vi 2027 Đinh Mùi cho 12 con giáp");
    const hrefs = screen.getAllByRole("link").map((a) => a.getAttribute("href"));
    expect(hrefs.filter((h) => h?.startsWith("/vi/tu-vi-2027/tuoi-"))).toHaveLength(12);
    expect(screen.getByRole("link", { name: /Lập lá số miễn phí/ }).getAttribute("href")).toBe("/vi/nam-2027");
  });
});

describe("/vi/tu-vi-2027 with a saved chart", () => {
  it("drops the 'general by sign' note, the chart call to action and the lunar note once the viewer's own year shows", async () => {
    const { vi } = await import("vitest");
    const { waitFor } = await import("@testing-library/react");
    vi.stubGlobal("fetch", vi.fn(async () =>
      Response.json({
        year: 2027,
        can_chi: "Đinh Mùi",
        flow_palace: "Phụ Mẫu",
        areas: [{ topic: "VanNam", level: "binh", level_vi: "bình", summary: "Vận năm của con ở mức bình.", reasons: [] }],
      }),
    ));
    try {
      render(<Year />);
      await waitFor(() => expect(screen.getByRole("heading", { name: "Năm 2027 (Đinh Mùi) của con" })).toBeTruthy());
      const text = document.body.textContent ?? "";
      expect(text).not.toContain("nét chung theo con giáp");
      expect(text).not.toContain("con giáp của năm âm lịch trước");
      expect(screen.queryByRole("link", { name: /Lập lá số miễn phí|Xem năm 2027 của riêng con/ })).toBeNull();
      expect(text).toContain("Năm 2027 là năm Đinh Mùi");
    } finally {
      vi.unstubAllGlobals();
    }
  });
});

describe("/vi/tu-vi-2027/[slug]", () => {
  it("pre-renders the 12 signs", () => {
    expect(generateStaticParams()).toHaveLength(12);
  });

  it("shows the six sections, birth years, the chart call to action and the 11 other signs", async () => {
    render(await ZodiacPage({ params: Promise.resolve({ slug: "tuoi-mui" }) }));
    expect(screen.getByRole("heading", { level: 1 }).textContent).toBe("Tử vi 2027 tuổi Mùi (năm Đinh Mùi)");
    for (const h of ["Tổng quan", "Công việc", "Tiền bạc", "Tình cảm", "Sức khỏe", "Lời khuyên của Lão Thiên Cơ"]) {
      expect(screen.getByRole("heading", { level: 2, name: h })).toBeTruthy();
    }
    expect(document.body.textContent).toContain("Năm tuổi");
    expect(document.body.textContent).toContain("1991, 2003, 2015");
    expect(screen.getByRole("link", { name: /Lập lá số miễn phí/ }).getAttribute("href")).toBe("/vi/nam-2027");
    expect(screen.getAllByRole("link", { name: /^Tuổi / })).toHaveLength(11);
  });
});

describe("Year2027Cta", () => {
  it("says 'Xem năm 2027 của riêng con' when this browser has a saved subject", async () => {
    const { render: r, screen: s, cleanup: c } = await import("@testing-library/react");
    const { Year2027Cta } = await import("@/components/Year2027Cta");
    const { SUBJECT_KEY } = await import("@/lib/subject");
    window.localStorage.setItem(SUBJECT_KEY, JSON.stringify({ name: "", cal: "solar", date: "15/08/1994", leap: false, time: "08:30", gender: "female", zone: "Asia/Ho_Chi_Minh" }));
    r(<Year2027Cta year={2027} newLabel="Lập lá số" />);
    const link = await s.findByRole("link", { name: "Xem năm 2027 của riêng con" });
    expect(link.getAttribute("href")).toBe("/vi/nam-2027");
    window.localStorage.clear();
    c();
  });
});
