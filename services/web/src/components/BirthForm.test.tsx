import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import type { FormState } from "@/app/vi/actions";
import { SUBJECT_KEY } from "@/lib/subject";

vi.mock("@/app/vi/actions", () => ({ submitBirth: vi.fn() }));

import { BirthForm, hourHint, otherCalendar } from "./BirthForm";

beforeEach(() => window.localStorage.clear());
afterEach(cleanup);

const input = (label: RegExp) => screen.getByLabelText(label) as HTMLInputElement;

describe("BirthForm", () => {
  it("renders the fields with required marks, Nam/Nữ visible as two options, and no birthplace by default", () => {
    render(<BirthForm />);
    const name = input(/^Họ tên/);
    expect(name.getAttribute("name")).toBeNull(); // display only: never posted
    expect(input(/^Ngày sinh \*$/)).toHaveProperty("type", "text");
    expect(input(/^Ngày sinh \*$/).getAttribute("inputmode")).toBe("numeric");
    expect(input(/^Giờ sinh/)).toHaveProperty("type", "time");
    expect(input(/^Dương lịch$/).checked).toBe(true);
    expect(input(/^Âm lịch$/)).toHaveProperty("type", "radio");
    expect(input(/^Nam$/)).toHaveProperty("type", "radio");
    expect(input(/^Nữ$/)).toHaveProperty("type", "radio");
    expect(screen.queryByLabelText("Nơi sinh")).toBeNull();
    expect((document.querySelector('input[type="hidden"][name="zone"]') as HTMLInputElement).value).toBe("Asia/Ho_Chi_Minh");
    expect(screen.getByText(/là thông tin bắt buộc/)).toBeTruthy();
    expect(screen.getByRole("button", { name: "Xin Lão Thiên Cơ xem giúp" })).toBeTruthy();
  });

  it("masks the date as dd/mm/yyyy and echoes the lunar date", () => {
    render(<BirthForm />);
    const date = input(/^Ngày sinh \*$/);
    fireEvent.change(date, { target: { value: "15011990" } });
    expect(date.value).toBe("15/01/1990");
    expect(screen.getByText("Âm lịch: 19/12/1989, năm Kỷ Tỵ")).toBeTruthy();
  });

  it("takes a lunar date with a leap month option and echoes the solar date", () => {
    render(<BirthForm />);
    fireEvent.click(input(/^Âm lịch$/));
    fireEvent.change(input(/^Ngày sinh \*$/), { target: { value: "01/04/2020" } });
    expect(screen.getByText("Dương lịch: 23/04/2020")).toBeTruthy();
    fireEvent.click(input(/^Tháng nhuận$/));
    expect(screen.getByText("Dương lịch: 23/05/2020")).toBeTruthy();
  });

  it("flags an impossible date as soon as it is complete", () => {
    render(<BirthForm />);
    fireEvent.change(input(/^Ngày sinh \*$/), { target: { value: "30/02/1994" } });
    expect(screen.getByRole("alert").textContent).toContain("không có trên lịch");
    expect(input(/^Ngày sinh \*$/).getAttribute("aria-invalid")).toBe("true");
  });

  it("shows the birthplace list only when born abroad", () => {
    render(<BirthForm />);
    fireEvent.click(input(/^Sinh ở nước ngoài$/));
    const zone = screen.getByLabelText("Nơi sinh") as HTMLSelectElement;
    expect(zone.value).toBe("Asia/Ho_Chi_Minh");
    expect(within(zone).getAllByRole("option").length).toBeGreaterThan(5);
  });

  it("shows server errors under the matching field", () => {
    const state: FormState = { errors: { date: "Ngày sai.", time: "Giờ sai.", gender: "Chọn giới tính." } };
    render(<BirthForm initialState={state} />);
    for (const [label, msg] of [
      [/^Ngày sinh \*$/, "Ngày sai."],
      [/^Giờ sinh/, "Giờ sai."],
    ] as const) {
      const el = input(label);
      const e = screen.getByText(msg);
      expect(el.getAttribute("aria-describedby")).toBe(e.id);
      expect(el.getAttribute("aria-invalid")).toBe("true");
    }
    expect(screen.getByText("Chọn giới tính.")).toBeTruthy();
  });

  it("keeps submitted values after a failed submit, abroad included", () => {
    const state: FormState = {
      errors: { date: "Ngày sai." },
      values: { date: "19/12/1989", time: "08:30", gender: "female", zone: "Asia/Tokyo", cal: "lunar", leap: "" },
    };
    render(<BirthForm initialState={state} />);
    expect(input(/^Ngày sinh \*$/).value).toBe("19/12/1989");
    expect(input(/^Âm lịch$/).checked).toBe(true);
    expect(input(/^Giờ sinh/).value).toBe("08:30");
    expect(input(/^Nữ$/).checked).toBe(true);
    expect((screen.getByLabelText("Nơi sinh") as HTMLSelectElement).value).toBe("Asia/Tokyo");
  });

  it("fills from the saved profile, and from this browser's draft (with the name) when it is the same person", () => {
    const saved = { birth: "1990-01-15T08:30", gender: "female" as const, zone: "Asia/Ho_Chi_Minh" };
    render(<BirthForm saved={saved} />);
    expect(input(/^Ngày sinh \*$/).value).toBe("15/01/1990");
    cleanup();
    window.localStorage.setItem(
      SUBJECT_KEY,
      JSON.stringify({ name: "Lan", cal: "lunar", date: "19/12/1989", leap: false, time: "08:30", gender: "female", zone: "Asia/Ho_Chi_Minh" }),
    );
    render(<BirthForm saved={saved} />);
    expect(input(/^Họ tên/).value).toBe("Lan");
    expect(input(/^Ngày sinh \*$/).value).toBe("19/12/1989");
    expect(input(/^Âm lịch$/).checked).toBe(true);
  });

  it("ignores a stored draft of another person when a profile is saved", () => {
    window.localStorage.setItem(
      SUBJECT_KEY,
      JSON.stringify({ name: "Khác", cal: "solar", date: "01/01/2000", leap: false, time: "10:00", gender: "male", zone: "Asia/Ho_Chi_Minh" }),
    );
    render(<BirthForm saved={{ birth: "1990-01-15T08:30", gender: "female", zone: "Asia/Ho_Chi_Minh" }} />);
    expect(input(/^Họ tên/).value).toBe("");
    expect(input(/^Ngày sinh \*$/).value).toBe("15/01/1990");
  });

  it("saves the draft on submit and forgets it on request", () => {
    render(<BirthForm />);
    fireEvent.change(input(/^Họ tên/), { target: { value: "An" } });
    fireEvent.change(input(/^Ngày sinh \*$/), { target: { value: "15/01/1990" } });
    fireEvent.submit(input(/^Họ tên/).closest("form")!);
    expect(JSON.parse(window.localStorage.getItem(SUBJECT_KEY)!).name).toBe("An");
    fireEvent.click(screen.getByRole("button", { name: "Xóa thông tin trên máy này" }));
    expect(window.localStorage.getItem(SUBJECT_KEY)).toBeNull();
    expect(input(/^Họ tên/).value).toBe("");
  });

  it("has the storage consent checkbox linking to the privacy page", () => {
    render(<BirthForm />);
    const box = screen.getByRole("checkbox", { name: /Ta được lưu ngày giờ sinh của con \(đã mã hóa\) để lập lá số\./ });
    expect(box).toHaveProperty("name", "consent");
    const label = box.closest("div")!;
    expect(within(label).getByRole("link", { name: "Xem chính sách riêng tư" }).getAttribute("href")).toBe("/vi/chinh-sach-rieng-tu");
  });

  it("shows the consent error as an alert and keeps the box checked after a failed submit", () => {
    render(
      <BirthForm
        initialState={{
          errors: { consent: "Con cần đồng ý để ta lưu ngày giờ sinh." },
          values: { date: "", time: "", gender: "", zone: "", consent: "1" },
        }}
      />,
    );
    expect(screen.getByRole("alert").textContent).toBe("Con cần đồng ý để ta lưu ngày giờ sinh.");
    expect((screen.getByRole("checkbox", { name: /Ta được lưu/ }) as HTMLInputElement).checked).toBe(true);
  });

  it("shows the gentle unavailable message", () => {
    render(<BirthForm initialState={{ errors: {}, unavailable: true }} />);
    expect(screen.getByRole("alert").textContent).toContain("cần một lát");
  });
});

describe("hints", () => {
  it("names the hour branch of a time", () => {
    expect(hourHint("08:30")).toBe("giờ Thìn (07:00–08:59)");
    expect(hourHint("23:10")).toBe("giờ Tý (23:00–00:59)");
    expect(hourHint("00:59")).toBe("giờ Tý (23:00–00:59)");
    expect(hourHint("")).toBe("");
  });

  it("gives the other calendar only for a valid date", () => {
    expect(otherCalendar({ cal: "solar", date: "15/01/1990", leap: false })).toBe("Âm lịch: 19/12/1989, năm Kỷ Tỵ");
    expect(otherCalendar({ cal: "lunar", date: "30/12/2024", leap: false })).toBe("");
    expect(otherCalendar({ cal: "solar", date: "15/01", leap: false })).toBe("");
  });
});
