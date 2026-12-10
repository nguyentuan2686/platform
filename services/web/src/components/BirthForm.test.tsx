import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import type { FormState } from "@/app/vi/actions";
import { SUBJECT_KEY } from "@/lib/subject";

vi.mock("@/app/vi/actions", () => ({ submitBirth: vi.fn() }));

import { BirthForm, hourHint, otherCalendar } from "./BirthForm";

beforeEach(() => window.localStorage.clear());
afterEach(cleanup);

const input = (label: RegExp | string) => screen.getByLabelText(label) as HTMLInputElement;
const hidden = (name: string) => document.querySelector(`input[type="hidden"][name="${name}"]`) as HTMLInputElement;
const typeDate = (digits: string) => fireEvent.change(input("Ngày"), { target: { value: digits } });
const typeTime = (digits: string) => fireEvent.change(input("Giờ"), { target: { value: digits } });
const segs = (...labels: string[]) => labels.map((l) => input(l).value);

function fillValid() {
  typeDate("15081994");
  typeTime("0830");
  fireEvent.click(input(/^Nam$/));
  fireEvent.click(screen.getByRole("checkbox", { name: /Ta được lưu/ }));
}

describe("BirthForm", () => {
  it("renders the fields with required marks, Nam/Nữ as two options, and no birthplace by default", () => {
    render(<BirthForm />);
    expect(input(/^Họ tên/).getAttribute("name")).toBeNull(); // display only: never posted
    const date = screen.getByRole("group", { name: /^Ngày sinh$/ });
    expect(within(date).getAllByRole("textbox").map((i) => i.getAttribute("aria-label"))).toEqual(["Ngày", "Tháng", "Năm"]);
    expect(input("Ngày").getAttribute("inputmode")).toBe("numeric");
    expect(within(screen.getByRole("group", { name: /Giờ sinh/ })).getAllByRole("textbox")).toHaveLength(2);
    expect(input("Giờ").getAttribute("placeholder")).toBe("giờ"); // no "--" dashes
    expect(input(/^Dương lịch$/).checked).toBe(true);
    expect(input(/^Nam$/)).toHaveProperty("type", "radio");
    expect(input(/^Nữ$/)).toHaveProperty("type", "radio");
    expect(screen.queryByLabelText("Nơi sinh")).toBeNull();
    expect(hidden("zone").value).toBe("Asia/Ho_Chi_Minh");
    expect(screen.getByText(/là thông tin bắt buộc/)).toBeTruthy();
    expect(screen.getByRole("button", { name: "Xin Lão Thiên Cơ xem giúp" })).toBeTruthy();
  });

  it("carries the page to land on after saving only when one is given", () => {
    const { container, unmount } = render(<BirthForm after="tu-vi-2027" />);
    expect(container.querySelector<HTMLInputElement>('input[type="hidden"][name="sau"]')?.value).toBe("tu-vi-2027");
    unmount();
    const plain = render(<BirthForm />);
    expect(plain.container.querySelector('input[name="sau"]')).toBeNull();
  });

  it("spreads 15081994 over dd/mm/yyyy, posts 15/08/1994 and echoes the lunar date", () => {
    render(<BirthForm />);
    typeDate("15081994");
    expect(segs("Ngày", "Tháng", "Năm")).toEqual(["15", "08", "1994"]);
    expect(hidden("date").value).toBe("15/08/1994");
    expect(screen.getByText("Âm lịch: 09/07/1994, năm Giáp Tuất")).toBeTruthy();
  });

  it("goes back a segment on backspace in an empty one", () => {
    render(<BirthForm />);
    typeDate("1508");
    fireEvent.keyDown(input("Năm"), { key: "Backspace" });
    expect(segs("Ngày", "Tháng")).toEqual(["15", "0"]);
  });

  it("does not pull the focus back to the date once the visitor has moved on to the time", () => {
    const frames: FrameRequestCallback[] = [];
    const raf = vi.spyOn(window, "requestAnimationFrame").mockImplementation((cb) => frames.push(cb));
    try {
      render(<BirthForm />);
      input("Ngày").focus();
      typeDate("15011990"); // queues a jump to Năm on the next frame
      input("Giờ").focus(); // the visitor (or a fast filler) is already in the time field
      frames.splice(0).forEach((cb) => cb(0));
      expect(document.activeElement).toBe(input("Giờ"));
      typeTime("0830");
      frames.splice(0).forEach((cb) => cb(0));
      expect(segs("Giờ", "Phút")).toEqual(["08", "30"]);
      expect(segs("Ngày", "Tháng", "Năm")).toEqual(["15", "01", "1990"]);
    } finally {
      raf.mockRestore();
    }
  });

  it("moves to the next segment at once when one fills, so fast typing never lands in the full one", () => {
    const raf = vi.spyOn(window, "requestAnimationFrame").mockImplementation(() => 0); // no frame ever runs
    try {
      render(<BirthForm />);
      input("Ngày").focus();
      typeDate("1"); // key by key, as a visitor types
      typeDate("15");
      expect(document.activeElement).toBe(input("Tháng"));
      // Leaving Ngày on the jump must not pad the stale "1" over the typed "15".
      expect(segs("Ngày", "Tháng")).toEqual(["15", ""]);
    } finally {
      raf.mockRestore();
    }
  });

  it("sizes each segment for its placeholder, so 'phút' and 'yyyy' are never clipped", () => {
    render(<BirthForm />);
    for (const l of ["Ngày", "Tháng", "Năm", "Giờ", "Phút"]) {
      const el = input(l);
      expect(el.size, l).toBeGreaterThan(el.placeholder.length);
    }
  });

  it("posts the time as HH:mm from the two segments", () => {
    render(<BirthForm />);
    typeTime("0830");
    expect(segs("Giờ", "Phút")).toEqual(["08", "30"]);
    expect(hidden("time").value).toBe("08:30");
    expect(screen.getByText("giờ Thìn (07:00–08:59)")).toBeTruthy();
  });

  it("takes a lunar date with a leap month option and echoes the solar date", () => {
    render(<BirthForm />);
    fireEvent.click(input(/^Âm lịch$/));
    typeDate("01042020");
    expect(screen.getByText("Dương lịch: 23/04/2020")).toBeTruthy();
    fireEvent.click(input(/^Tháng nhuận$/));
    expect(screen.getByText("Dương lịch: 23/05/2020")).toBeTruthy();
  });

  it("flags an impossible date as soon as it is complete", () => {
    render(<BirthForm />);
    typeDate("30021994");
    expect(screen.getByRole("alert").textContent).toContain("không có trên lịch");
    expect(input("Ngày").getAttribute("aria-invalid")).toBe("true");
  });

  it("says next to the button what is missing instead of submitting", () => {
    render(<BirthForm />);
    typeDate("15081994");
    fireEvent.submit(input("Ngày").closest("form")!);
    const why = screen.getByRole("alert").textContent ?? "";
    expect(why).toContain("Con còn thiếu");
    expect(why).toContain("giờ sinh");
    expect(why).toContain("giới tính");
    expect(why).toContain("đồng ý");
    expect(why).not.toContain("ngày sinh");
    expect(window.localStorage.getItem(SUBJECT_KEY)).toBeNull();
  });

  it("shows the birthplace list only when born abroad", () => {
    render(<BirthForm />);
    fireEvent.click(input(/^Sinh ở nước ngoài$/));
    const zone = screen.getByLabelText("Nơi sinh") as HTMLSelectElement;
    expect(zone.value).toBe("Asia/Ho_Chi_Minh");
    expect(within(zone).getAllByRole("option").length).toBeGreaterThan(5);
  });

  it("shows server errors under the matching field and a pointer next to the button", () => {
    const state: FormState = { errors: { date: "Ngày sai.", time: "Giờ sai.", gender: "Chọn giới tính." } };
    render(<BirthForm initialState={state} />);
    expect(input("Ngày").getAttribute("aria-describedby")).toBe(screen.getByText("Ngày sai.").id);
    expect(input("Giờ").getAttribute("aria-describedby")).toBe(screen.getByText("Giờ sai.").id);
    expect(input("Giờ").getAttribute("aria-invalid")).toBe("true");
    expect(screen.getByText("Chọn giới tính.")).toBeTruthy();
    expect(screen.getByText(/con xem dòng chữ đỏ ở trên/)).toBeTruthy();
  });

  it("keeps submitted values after a failed submit, abroad included", () => {
    const state: FormState = {
      errors: { date: "Ngày sai." },
      values: { date: "19/12/1989", time: "08:30", gender: "female", zone: "Asia/Tokyo", cal: "lunar", leap: "" },
    };
    render(<BirthForm initialState={state} />);
    expect(segs("Ngày", "Tháng", "Năm")).toEqual(["19", "12", "1989"]);
    expect(input(/^Âm lịch$/).checked).toBe(true);
    expect(segs("Giờ", "Phút")).toEqual(["08", "30"]);
    expect(input(/^Nữ$/).checked).toBe(true);
    expect((screen.getByLabelText("Nơi sinh") as HTMLSelectElement).value).toBe("Asia/Tokyo");
  });

  it("never refills birth data or the name from this browser: without a saved chart the form starts empty", () => {
    window.localStorage.setItem(
      SUBJECT_KEY,
      JSON.stringify({ name: "Lan", cal: "lunar", date: "19/12/1989", leap: false, time: "08:30", gender: "female", zone: "Asia/Ho_Chi_Minh" }),
    );
    render(<BirthForm />);
    expect(input(/^Họ tên/).value).toBe("");
    expect(hidden("date").value).toBe("");
    expect(hidden("time").value).toBe("");
    expect(input(/^Nữ$/).checked).toBe(false);
    expect(screen.queryByText("Đây là lá số con đã lưu")).toBeNull();
  });

  const saved = { birth: "1990-01-15T08:30", gender: "female" as const, zone: "Asia/Ho_Chi_Minh" };

  it("fills from the viewer's own saved chart only with a banner saying so, and its three choices", () => {
    window.localStorage.setItem(
      SUBJECT_KEY,
      JSON.stringify({ name: "Khác", cal: "solar", date: "01/01/2000", leap: false, time: "10:00", gender: "male", zone: "Asia/Ho_Chi_Minh" }),
    );
    render(<BirthForm saved={saved} />);
    const banner = screen.getByRole("note");
    expect(banner.textContent).toContain("Đây là lá số con đã lưu");
    expect(banner.textContent).toContain("15/01/1990");
    expect(within(banner).getByRole("link", { name: "Dùng lá số này" }).getAttribute("href")).toBe("/vi/la-so");
    expect(within(banner).getByRole("button", { name: "Sửa" })).toBeTruthy();
    expect(within(banner).getByRole("button", { name: "Lập lá số mới (để trống)" })).toBeTruthy();
    expect(hidden("date").value).toBe("15/01/1990"); // the saved chart, not the browser's draft
    expect(input(/^Họ tên/).value).toBe("");
  });

  it("Sửa keeps the saved values to edit and drops the banner", () => {
    render(<BirthForm saved={saved} />);
    fireEvent.click(screen.getByRole("button", { name: "Sửa" }));
    expect(screen.queryByText("Đây là lá số con đã lưu")).toBeNull();
    expect(hidden("date").value).toBe("15/01/1990");
    expect(input(/^Nữ$/).checked).toBe(true);
  });

  it("Lập lá số mới clears every field", () => {
    render(<BirthForm saved={saved} viewerName="Tuấn" />);
    fireEvent.click(screen.getByRole("button", { name: "Lập lá số mới (để trống)" }));
    expect(screen.queryByText("Đây là lá số con đã lưu")).toBeNull();
    expect(input(/^Họ tên/).value).toBe("");
    expect(segs("Ngày", "Tháng", "Năm")).toEqual(["", "", ""]);
    expect(segs("Giờ", "Phút")).toEqual(["", ""]);
    expect(input(/^Nam$/).checked).toBe(false);
    expect(input(/^Nữ$/).checked).toBe(false);
    expect(input(/^Dương lịch$/).checked).toBe(true);
  });

  it("starts Họ tên from the account's display name, and shows no banner after a failed submit", () => {
    render(<BirthForm viewerName="Tuấn" />);
    expect(input(/^Họ tên/).value).toBe("Tuấn");
    cleanup();
    const state: FormState = { errors: { time: "Giờ sai." }, values: { date: "15/01/1990", time: "", gender: "female", zone: "", cal: "solar", leap: "" } };
    render(<BirthForm initialState={state} saved={saved} />);
    expect(screen.queryByText("Đây là lá số con đã lưu")).toBeNull();
  });

  it("asks the browser not to autofill the name or the birth fields", () => {
    render(<BirthForm />);
    expect(input(/^Họ tên/).getAttribute("autocomplete")).toBe("off");
    for (const l of ["Ngày", "Tháng", "Năm", "Giờ", "Phút"]) expect(input(l).getAttribute("autocomplete")).toBe("off");
    expect(input(/^Họ tên/).closest("form")!.getAttribute("autocomplete")).toBe("off");
  });

  it("saves the draft on a complete submit and forgets it on request", () => {
    render(<BirthForm />);
    fireEvent.change(input(/^Họ tên/), { target: { value: "An" } });
    fillValid();
    fireEvent.submit(input(/^Họ tên/).closest("form")!);
    expect(screen.queryByText(/Con còn thiếu/)).toBeNull();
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

  it("shows the consent error and keeps the box checked after a failed submit", () => {
    render(
      <BirthForm
        initialState={{
          errors: { consent: "Con cần đồng ý để ta lưu ngày giờ sinh." },
          values: { date: "", time: "", gender: "", zone: "", consent: "1" },
        }}
      />,
    );
    expect(screen.getByText("Con cần đồng ý để ta lưu ngày giờ sinh.").getAttribute("role")).toBe("alert");
    expect((screen.getByRole("checkbox", { name: /Ta được lưu/ }) as HTMLInputElement).checked).toBe(true);
  });

  it("shows the gentle unavailable message next to the button", () => {
    render(<BirthForm initialState={{ errors: {}, unavailable: true }} />);
    const alert = screen.getByRole("alert");
    expect(alert.textContent).toContain("cần một lát");
    expect(alert.nextElementSibling?.tagName).toBe("BUTTON");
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
