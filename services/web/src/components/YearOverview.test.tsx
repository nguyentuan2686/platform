import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, render, screen, waitFor } from "@testing-library/react";
import { YearOverview } from "./YearOverview";
import { YEAR_ASK } from "@/lib/year2027";

const OVERVIEW = {
  year: 2027,
  can_chi: "Đinh Mùi",
  flow_palace: "Thiên Di",
  areas: [
    { topic: "VanNam", level: "binh", level_vi: "bình", summary: "Vận năm của con ở mức bình.", reasons: ["Lưu niên ở cung Thiên Di."] },
    { topic: "TinhDuyen", level: "thuan", level_vi: "thuận", summary: "Tình duyên của con thuận.", reasons: [] },
  ],
};

let fetchMock: ReturnType<typeof vi.fn>;
beforeEach(() => {
  fetchMock = vi.fn(async () => Response.json(OVERVIEW));
  vi.stubGlobal("fetch", fetchMock);
});
afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

const grid = <ul data-testid="grid"><li>Tuổi Tý</li></ul>;

describe("YearOverview", () => {
  it("shows the generic grid first (the static HTML) and asks for the viewer's own year", async () => {
    fetchMock.mockImplementationOnce(() => new Promise(() => {}));
    render(<YearOverview year={2027}>{grid}</YearOverview>);
    expect(screen.getByTestId("grid")).toBeTruthy();
    expect(fetchMock).toHaveBeenCalledWith("/api/year/2027", expect.objectContaining({ cache: "no-store" }));
  });

  it("replaces the grid with the viewer's six areas and a way to ask more", async () => {
    render(<YearOverview year={2027}>{grid}</YearOverview>);
    await waitFor(() => expect(screen.getByRole("heading", { name: "Năm 2027 (Đinh Mùi) của con" })).toBeTruthy());
    expect(screen.queryByTestId("grid")).toBeNull();
    expect(screen.getByText("Vận năm của con ở mức bình.")).toBeTruthy();
    expect(screen.getByText("Lưu niên ở cung Thiên Di.")).toBeTruthy();
    expect(screen.getByRole("heading", { name: /Tình duyên/ }).textContent).toContain("thuận");
    expect(screen.getByRole("link", { name: "Hỏi thầy sâu hơn về năm 2027" }).getAttribute("href")).toBe(YEAR_ASK);
  });

  const RING = [
    { star: "ThaiTue", name_vi: "lưu Thái Tuế", palace: "Tài Bạch", text: "Tiền bạc cần giữ." },
    { star: "TangMon", name_vi: "lưu Tang Môn", palace: "Phu Thê", text: null },
  ];
  const FOLK = { intro: "Đây là cách xem tuổi dân gian.", items: [{ kind: "sao", label: "Sao chiếu mệnh: Kế Đô", text: "Giữ hòa khí." }] };
  const NOTE = "Theo cách xem tuổi dân gian, không thuộc Tử Vi Đẩu Số.";
  const show = async (extra: object) => {
    fetchMock.mockImplementationOnce(async () => Response.json({ ...OVERVIEW, ...extra }));
    render(<YearOverview year={2027}>{grid}</YearOverview>);
    await screen.findByRole("heading", { name: /^Năm 2027/ });
  };

  it("shows the Thái Tuế ring and the folk omens, named after the lunar year", async () => {
    await show({ lunar_year: 2027, lunar_can_chi: "Đinh Mùi", thai_tue: RING, folk: FOLK });
    expect(screen.getByRole("heading", { name: "Thái Tuế năm Đinh Mùi" })).toBeTruthy();
    expect(screen.getByRole("heading", { name: "Lưu Thái Tuế ở cung Tài Bạch" })).toBeTruthy();
    expect(screen.getByText("Tiền bạc cần giữ.")).toBeTruthy();
    expect(screen.getByRole("heading", { name: "Lưu Tang Môn ở cung Phu Thê" })).toBeTruthy();
    expect(screen.getByRole("heading", { name: "Hạn theo tuổi năm Đinh Mùi" })).toBeTruthy();
    expect(screen.getByRole("heading", { name: "Sao chiếu mệnh: Kế Đô" })).toBeTruthy();
    expect(screen.getByText(NOTE)).toBeTruthy();
    expect(screen.queryByText(/Chưa tới Tết/)).toBeNull();
  });

  it("before Tết names the lunar year the page still reads", async () => {
    await show({ lunar_year: 2026, lunar_can_chi: "Bính Ngọ", thai_tue: RING, folk: null });
    expect(screen.getByText(/Chưa tới Tết nên thầy vẫn xem theo năm Bính Ngọ\. Sau Tết.*Đinh Mùi/)).toBeTruthy();
    expect(screen.getByRole("heading", { name: "Thái Tuế năm Bính Ngọ" })).toBeTruthy();
  });

  it("hides the folk part while it is off and the ring when there is none", async () => {
    await show({ thai_tue: [], folk: null });
    expect(screen.queryByText(/Thái Tuế năm/)).toBeNull();
    expect(screen.queryByText(/Hạn theo tuổi/)).toBeNull();
    expect(screen.queryByText(NOTE)).toBeNull();
  });

  it.each([
    ["no chart or no session", () => new Response(null, { status: 204 })],
    ["a service failure", () => Response.json({ reason: "unavailable" }, { status: 503 })],
    ["a body that is not an overview", () => Response.json({ hello: 1 })],
  ])("keeps the grid on %s", async (_name, res) => {
    fetchMock.mockImplementationOnce(async () => res());
    render(<YearOverview year={2027}>{grid}</YearOverview>);
    await waitFor(() => expect(fetchMock).toHaveBeenCalled());
    await new Promise((r) => setTimeout(r, 0));
    expect(screen.getByTestId("grid")).toBeTruthy();
    expect(screen.queryByText(/của con$/)).toBeNull();
  });

  it("keeps the grid when the request itself fails", async () => {
    fetchMock.mockImplementationOnce(async () => {
      throw new TypeError("offline");
    });
    render(<YearOverview year={2027}>{grid}</YearOverview>);
    await waitFor(() => expect(fetchMock).toHaveBeenCalled());
    await new Promise((r) => setTimeout(r, 0));
    expect(screen.getByTestId("grid")).toBeTruthy();
  });
});
