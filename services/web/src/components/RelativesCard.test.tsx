import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, render, screen, within } from "@testing-library/react";
import type { Relative } from "@/lib/identity";

vi.mock("@/app/vi/tai-khoan/actions", () => ({
  saveRelativeAction: vi.fn(),
  renameRelativeAction: vi.fn(),
  deleteRelativeAction: vi.fn(),
}));

import { RelativesCard } from "./RelativesCard";

afterEach(cleanup);

const rel = (over: Partial<Relative>): Relative => ({
  id: "6f1c2d3e-4a5b-4c6d-8e9f-0a1b2c3d4e5f",
  relation: "con_trai",
  label: "Bé Bin",
  birth: { birth: "2015-03-09T07:05", zone: "Asia/Ho_Chi_Minh", gender: "male" },
  calendar: "VN",
  locked: false,
  ...over,
});
const MOM = rel({ id: "0a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d", relation: "me", label: "Mẹ", locked: true, birth: { birth: "1962-11-30T05:00", zone: "Asia/Ho_Chi_Minh", gender: "female" } });

const card = (name: string) => screen.getByRole("article", { name });

describe("RelativesCard", () => {
  it("invites to add the first relative", () => {
    render(<RelativesCard relatives={[]} />);
    expect(screen.getByRole("heading", { name: "Người thân" })).toBeTruthy();
    expect(screen.getByText("Thêm người thân")).toBeTruthy();
    expect(screen.queryAllByRole("article")).toHaveLength(0);
  });

  it("opens Thêm người thân on the relation the ask page names, and carries the way back", () => {
    const { container } = render(<RelativesCard relatives={[]} add={{ relation: "con_trai", next: "/vi/hoi" }} />);
    expect(container.querySelector("details.relative-add")?.hasAttribute("open")).toBe(true);
    expect((screen.getByLabelText("Quan hệ") as HTMLSelectElement).value).toBe("con_trai");
    expect((screen.getByLabelText("Nam") as HTMLInputElement).checked).toBe(true);
    expect((container.querySelector('input[name="next"]') as HTMLInputElement).value).toBe("/vi/hoi");
  });

  it("shows an unlocked relative with its chart link, edit and delete, and still offers a second one", () => {
    render(<RelativesCard relatives={[rel({})]} />);
    const c = within(card("Bé Bin"));
    expect(c.getByText("Con trai", { selector: "dd" })).toBeTruthy();
    expect(c.getByText("09/03/2015 lúc 07:05 (dương lịch)")).toBeTruthy();
    expect(c.getByRole("link", { name: "Xem lá số của Bé Bin" }).getAttribute("href")).toBe("/vi/la-so?nguoi=6f1c2d3e-4a5b-4c6d-8e9f-0a1b2c3d4e5f");
    expect(c.getByText("Sửa thông tin")).toBeTruthy();
    expect(c.getByRole("button", { name: "Xóa Bé Bin" })).toBeTruthy();
    expect(c.queryByText(/Đã khóa/)).toBeNull();
    expect(screen.getByText("Thêm người thân")).toBeTruthy();
  });

  it("at two relatives hides Thêm người thân; a locked one allows only a new Tên gọi", () => {
    render(<RelativesCard relatives={[rel({}), MOM]} />);
    expect(screen.queryByText("Thêm người thân")).toBeNull();
    const c = within(card("Mẹ"));
    expect(c.getByText(/^Đã khóa sau câu hỏi đầu tiên/)).toBeTruthy();
    expect(c.getByText("Đổi tên gọi")).toBeTruthy();
    expect(c.queryByText("Sửa thông tin")).toBeNull();
    expect(c.queryByRole("button", { name: /^Xóa/ })).toBeNull();
    expect(c.queryByLabelText("Quan hệ")).toBeNull();
    expect(c.getByLabelText("Tên gọi")).toBeTruthy();
    expect(c.getByRole("link", { name: "Xem lá số của Mẹ" })).toBeTruthy();
    // two cards: every action names its person (one "Xem lá số" per card)
    expect(screen.getAllByRole("link", { name: /^Xem lá số của / }).map((a) => a.getAttribute("aria-label"))).toEqual(["Xem lá số của Bé Bin", "Xem lá số của Mẹ"]);
  });

  it("says when the list could not load, and when a locked relative could not be deleted", () => {
    render(<RelativesCard relatives={null} notice="locked" />);
    expect(screen.getByText(/Chưa tải được danh sách người thân/)).toBeTruthy();
    expect(screen.getByRole("alert").textContent).toContain("không xóa được");
    expect(screen.queryByText("Thêm người thân")).toBeNull();
  });
});
