import { act, cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";

const nav = vi.hoisted(() => ({ pathname: "/admin" }));
vi.mock("next/navigation", () => ({ usePathname: () => nav.pathname }));

import { AdminShell } from "./ui/AdminShell";
import { BarChart } from "./ui/BarChart";
import { BarList } from "./ui/BarList";
import { DataTable } from "./ui/DataTable";
import { LineChart } from "./ui/LineChart";
import { StatCard } from "./ui/StatCard";

afterEach(cleanup);

const days = (values: number[]) => values.map((value, i) => ({ day: `2026-12-${String(i + 1).padStart(2, "0")}`, value }));

describe("AdminShell (sidebar)", () => {
  const sections = [
    { key: "home", label: "Tổng quan", href: "/admin", icon: "dashboard" as const },
    { key: "qa", label: "Hỏi đáp", href: "/admin/qa", icon: "qa" as const, badge: 4 },
  ];

  it("shows a badge count next to a section and the footer below the links", () => {
    render(
      <AdminShell
        sections={sections}
        current="home"
        label="Mục quản trị"
        brand={{ label: "Lão Thiên Cơ", href: "/admin" }}
        footer={<a href="https://giamsat.example">Grafana</a>}
      />,
    );
    const navEl = screen.getByRole("navigation", { name: "Mục quản trị" });
    const qa = within(navEl).getByRole("link", { name: /Hỏi đáp/ });
    expect(qa.textContent).toContain("4");
    expect(within(qa).getByText("4").getAttribute("aria-label")).toBe("4 việc cần xử lý");
    expect(screen.getByRole("link", { name: "Grafana" })).toBeTruthy();
    expect(screen.getByRole("link", { name: /Lão Thiên Cơ/ }).getAttribute("href")).toBe("/admin");
  });

  it("hides a zero badge", () => {
    render(<AdminShell sections={[{ ...sections[1], badge: 0 }]} label="Mục" />);
    expect(screen.getByRole("link", { name: "Hỏi đáp" }).textContent).toBe("Hỏi đáp");
  });

  it("opens and closes the phone menu with its button", () => {
    render(<AdminShell sections={sections} current="home" label="Mục quản trị" menuLabel="Mở menu" />);
    const button = screen.getByRole("button", { name: "Mở menu" });
    const panel = document.getElementById(button.getAttribute("aria-controls") ?? "");
    expect(button.getAttribute("aria-expanded")).toBe("false");
    expect(panel?.getAttribute("data-open")).toBe("false");
    fireEvent.click(button);
    expect(button.getAttribute("aria-expanded")).toBe("true");
    expect(panel?.getAttribute("data-open")).toBe("true");
    fireEvent.keyDown(document, { key: "Escape" });
    expect(button.getAttribute("aria-expanded")).toBe("false");
  });

  it("closes the phone menu after a navigation", () => {
    const { rerender } = render(<AdminShell sections={sections} current="home" label="Mục" menuLabel="Mở menu" />);
    fireEvent.click(screen.getByRole("button", { name: "Mở menu" }));
    nav.pathname = "/admin/qa";
    act(() => rerender(<AdminShell sections={sections} current="qa" label="Mục" menuLabel="Mở menu" />));
    expect(screen.getByRole("button", { name: "Mở menu" }).getAttribute("aria-expanded")).toBe("false");
    nav.pathname = "/admin";
  });
});

describe("StatCard", () => {
  it("shows the figure, the windows and the change against the previous period", () => {
    render(
      <StatCard
        label="Người dùng"
        value="1.234"
        caption="tổng"
        parts={[
          { label: "Hôm nay", value: "3" },
          { label: "7 ngày", value: "21" },
        ]}
        delta={{ current: 120, previous: 100, label: "so với 30 ngày trước" }}
      />,
    );
    const card = screen.getByRole("group", { name: "Người dùng" });
    expect(within(card).getByText("1.234")).toBeTruthy();
    expect(within(card).getByText("Hôm nay")).toBeTruthy();
    const delta = within(card).getByText("▲ 20%");
    expect(delta.closest("[data-dir]")?.getAttribute("data-dir")).toBe("up");
    expect(delta.closest("[data-good]")?.getAttribute("data-good")).toBe("true");
  });

  it("marks a rise as bad for figures that should go down", () => {
    render(<StatCard label="Chi phí" value="1" delta={{ current: 2, previous: 1, label: "x", goodWhen: "down" }} />);
    expect(screen.getByText("▲ 100%").closest("[data-good]")?.getAttribute("data-good")).toBe("false");
  });

  it("says it could not load instead of a figure", () => {
    render(<StatCard label="Doanh thu" error="Không tải được" />);
    const card = screen.getByRole("group", { name: "Doanh thu" });
    expect(within(card).getByText("Không tải được")).toBeTruthy();
  });

  it("links the card when given an href", () => {
    render(<StatCard label="Chưa trả lời" value="2" href="/admin/qa?status=unanswered" />);
    expect(screen.getByRole("link", { name: /Chưa trả lời/ }).getAttribute("href")).toBe("/admin/qa?status=unanswered");
  });
});

describe("LineChart", () => {
  it("draws one path per series with a title and a readable table of the values", () => {
    render(
      <LineChart
        title="Câu hỏi 30 ngày"
        series={[
          { name: "Câu hỏi", tone: "gold", points: days([1, 2, 3]) },
          { name: "Đã trả lời", tone: "jade", points: days([1, 1, 3]) },
        ]}
      />,
    );
    const svg = screen.getByRole("img", { name: "Câu hỏi 30 ngày" });
    expect(svg.querySelectorAll("path[data-series]").length).toBe(2);
    const table = screen.getByRole("table", { name: "Câu hỏi 30 ngày" });
    expect(within(table).getByRole("columnheader", { name: "Đã trả lời" })).toBeTruthy();
    expect(within(table).getAllByRole("row")).toHaveLength(4);
    expect(within(table).getByRole("rowheader", { name: "03/12" })).toBeTruthy();
    expect(screen.getAllByText("Câu hỏi").length).toBeGreaterThan(0);
  });

  it("formats values in the table and survives an all-zero series", () => {
    render(<LineChart title="Doanh thu" format={(n) => `${n}đ`} series={[{ name: "Doanh thu", tone: "gold", points: days([0, 0]) }]} />);
    expect(screen.getAllByText("0đ").length).toBeGreaterThan(0);
    expect(document.body.innerHTML).not.toMatch(/NaN|undefined/);
  });
});

describe("BarChart", () => {
  it("draws one bar per day with a title and a table", () => {
    render(<BarChart title="Doanh thu 30 ngày" points={days([0, 5, 10])} />);
    const svg = screen.getByRole("img", { name: "Doanh thu 30 ngày" });
    expect(svg.querySelectorAll("rect[data-day]").length).toBe(3);
    expect(within(screen.getByRole("table", { name: "Doanh thu 30 ngày" })).getAllByRole("row")).toHaveLength(4);
  });
});

describe("BarList", () => {
  it("lists rows with their value and a bar proportional to the largest", () => {
    render(
      <BarList
        label="Trang xem nhiều"
        rows={[
          { label: "/vi", value: 40 },
          { label: "/vi/la-so", value: 10 },
        ]}
      />,
    );
    const list = screen.getByRole("list", { name: "Trang xem nhiều" });
    const items = within(list).getAllByRole("listitem");
    expect(items).toHaveLength(2);
    expect(items[1].querySelector<HTMLElement>("[data-bar]")?.style.width).toBe("25%");
    expect(within(items[0]).getByText("40")).toBeTruthy();
  });

  it("shows the empty text without rows", () => {
    render(<BarList label="Nguồn" rows={[]} empty="Chưa có lượt xem" />);
    expect(screen.getByText("Chưa có lượt xem")).toBeTruthy();
  });
});

describe("DataTable", () => {
  type Row = { id: string; code: string; amount: number };
  const columns = [
    { key: "code", label: "Mã đơn", render: (r: Row) => r.code },
    { key: "amount", label: "Số tiền", align: "end" as const, render: (r: Row) => `${r.amount}đ` },
  ];

  it("renders a captioned table whose cells carry their column label for the phone layout", () => {
    render(<DataTable caption="Đơn gần nhất" columns={columns} rows={[{ id: "1", code: "TV1", amount: 5 }]} rowKey={(r) => r.id} />);
    const table = screen.getByRole("table", { name: "Đơn gần nhất" });
    const cell = within(table).getByText("5đ");
    expect(cell.getAttribute("data-label")).toBe("Số tiền");
    expect(cell.getAttribute("data-align")).toBe("end");
  });

  it("shows the empty text without rows", () => {
    render(<DataTable caption="Đơn" columns={columns} rows={[]} rowKey={(r) => r.id} empty="Chưa có đơn" />);
    expect(screen.getByText("Chưa có đơn")).toBeTruthy();
  });
});

describe("BarList with bad figures", () => {
  it("draws missing, NaN and all-zero values as empty bars, never NaN%", () => {
    render(
      <BarList
        label="Cách đăng nhập"
        rows={[
          { label: "Google", value: Number.NaN },
          { label: "Facebook", value: undefined as unknown as number },
          { label: "Mật khẩu", value: 0 },
        ]}
      />,
    );
    const bars = [...document.querySelectorAll<HTMLElement>("[data-bar]")].map((b) => b.style.width);
    expect(bars).toEqual(["0%", "0%", "0%"]);
    expect(document.body.innerHTML).not.toMatch(/NaN/);
  });
});
