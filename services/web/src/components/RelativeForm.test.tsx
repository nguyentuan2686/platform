import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import type { Relative } from "@/lib/identity";

const m = vi.hoisted(() => ({ save: vi.fn(), rename: vi.fn() }));
vi.mock("@/app/vi/tai-khoan/actions", () => ({
  saveRelativeAction: (...a: unknown[]) => m.save(...a),
  renameRelativeAction: (...a: unknown[]) => m.rename(...a),
  deleteRelativeAction: vi.fn(),
}));

import { RelativeForm, RenameRelativeForm } from "./RelativeForm";

afterEach(() => {
  cleanup();
  m.save.mockReset();
  m.rename.mockReset();
});

const SON: Relative = {
  id: "6f1c2d3e-4a5b-4c6d-8e9f-0a1b2c3d4e5f",
  relation: "con_trai",
  label: "Bé Bin",
  birth: { birth: "2015-03-09T07:05", zone: "Asia/Ho_Chi_Minh", gender: "male" },
  calendar: "CN",
  locked: false,
};

const input = (label: string | RegExp) => screen.getByLabelText(label) as HTMLInputElement;
const hidden = (name: string) => document.querySelector(`input[type="hidden"][name="${name}"]`) as HTMLInputElement | null;
const relation = () => screen.getByLabelText("Quan hệ") as HTMLSelectElement;
const submit = () => fireEvent.submit(document.querySelector("form")!);
/** The FormData the action received on its `n`-th call. */
const posted = (fn: ReturnType<typeof vi.fn>, n = 0) => fn.mock.calls[n][1] as FormData;

describe("RelativeForm", () => {
  it("offers the twelve relations with Vietnamese labels", () => {
    render(<RelativeForm />);
    const opts = within(relation()).getAllByRole("option").map((o) => o.textContent);
    expect(opts).toEqual(["Chọn quan hệ", "Con trai", "Con gái", "Vợ", "Chồng", "Bố", "Mẹ", "Anh trai", "Chị gái", "Em trai", "Em gái", "Cháu", "Khác"]);
    expect(screen.getByRole("checkbox", { name: /lưu ngày giờ sinh của người thân/ })).toBeTruthy();
    expect(hidden("id")).toBeNull();
  });

  it("fills and locks the gender from the relation, except Cháu and Khác", () => {
    render(<RelativeForm />);
    fireEvent.change(relation(), { target: { value: "me" } });
    expect(input("Nữ").checked).toBe(true);
    expect(input("Nữ").disabled).toBe(true);
    expect(input("Nam").disabled).toBe(true);
    expect(hidden("gender")?.value).toBe("female");

    fireEvent.change(relation(), { target: { value: "chau" } });
    expect(input("Nam").disabled).toBe(false);
    expect(hidden("gender")).toBeNull();
    fireEvent.click(input("Nam"));
    expect(input("Nam").checked).toBe(true);
    expect(input("Nam").name).toBe("gender");
  });

  it("keeps every typed value after the action answers (React resets the form)", async () => {
    m.save.mockResolvedValue({ errors: { date: "Ngày giờ sinh này chưa lập được lá số. Con xem lại nhé." } });
    render(<RelativeForm />);
    fireEvent.change(relation(), { target: { value: "con_gai" } });
    fireEvent.change(input("Tên gọi"), { target: { value: "Bé Na" } });
    fireEvent.change(input("Ngày"), { target: { value: "01022018" } });
    fireEvent.change(input("Giờ"), { target: { value: "2215" } });
    fireEvent.click(screen.getByRole("checkbox", { name: /lưu ngày giờ sinh/ }));
    submit();

    await waitFor(() => expect(screen.getByRole("alert").textContent).toContain("chưa lập được"));
    const fd = posted(m.save);
    expect([fd.get("relation"), fd.get("label"), fd.get("date"), fd.get("time"), fd.get("gender"), fd.get("consent")]).toEqual([
      "con_gai",
      "Bé Na",
      "01/02/2018",
      "22:15",
      "female",
      "1",
    ]);
    expect(relation().value).toBe("con_gai");
    expect(input("Tên gọi").value).toBe("Bé Na");
    expect([input("Ngày").value, input("Tháng").value, input("Năm").value]).toEqual(["01", "02", "2018"]);
    expect([input("Giờ").value, input("Phút").value]).toEqual(["22", "15"]);
    expect(input("Nữ").checked).toBe(true);
  });

  it("edits a saved relative: prefilled, posts its id and calendar, consent already given; keeps the saved values", async () => {
    m.save.mockResolvedValue({ done: "Đã lưu Bin." });
    render(<RelativeForm relative={SON} />);
    expect(relation().value).toBe("con_trai");
    expect(input("Tên gọi").value).toBe("Bé Bin");
    expect([input("Ngày").value, input("Tháng").value, input("Năm").value]).toEqual(["09", "03", "2015"]);
    expect(screen.queryByRole("checkbox", { name: /lưu ngày giờ sinh/ })).toBeNull();

    fireEvent.change(input("Tên gọi"), { target: { value: "Bin" } });
    submit();
    await waitFor(() => expect(screen.getByRole("status").textContent).toBe("Đã lưu Bin."));
    const fd = posted(m.save);
    expect([fd.get("id"), fd.get("calendar"), fd.get("consent"), fd.get("label")]).toEqual([SON.id, "CN", "1", "Bin"]);
    expect(input("Tên gọi").value).toBe("Bin");
    expect(hidden("time")?.value).toBe("07:05");
  });
});

describe("RenameRelativeForm", () => {
  it("posts only the id and label, and shows the saved label after the form resets", async () => {
    m.rename.mockResolvedValue({ done: "Đã đổi tên gọi.", values: { label: "Con Bin" } });
    render(<RenameRelativeForm relative={{ ...SON, locked: true }} />);
    expect(screen.queryByLabelText("Quan hệ")).toBeNull();
    expect(screen.queryByLabelText("Ngày")).toBeNull();
    fireEvent.change(input("Tên gọi"), { target: { value: " Con Bin " } });
    submit();
    await waitFor(() => expect(screen.getByRole("status").textContent).toBe("Đã đổi tên gọi."));
    expect([...posted(m.rename).keys()].sort()).toEqual(["id", "label"]);
    expect(input("Tên gọi").value).toBe("Con Bin");
  });

  it("keeps a refused label in the field", async () => {
    m.rename.mockResolvedValue({ errors: { label: "Tên gọi cần từ 1 đến 40 ký tự." }, values: { label: "" } });
    render(<RenameRelativeForm relative={{ ...SON, locked: true }} />);
    fireEvent.change(input("Tên gọi"), { target: { value: "" } });
    submit();
    await waitFor(() => expect(screen.getByRole("alert").textContent).toContain("1 đến 40"));
    expect(input("Tên gọi").value).toBe("");
  });
});
