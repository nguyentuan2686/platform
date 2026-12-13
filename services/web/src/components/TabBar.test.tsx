import { beforeEach, afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen } from "@testing-library/react";

const pathname = vi.hoisted(() => ({ value: "/vi/la-so" }));
vi.mock("next/navigation", () => ({ usePathname: () => pathname.value }));

import { TabBar } from "./TabBar";
import { SiteNav } from "./SiteNav";
import { isActive, NAV } from "@/lib/nav";

afterEach(cleanup);
beforeEach(() => {
  pathname.value = "/vi/la-so";
});

describe("TabBar (phones)", () => {
  it("has Trang chủ, Hôm nay, Lá số, Hỏi thầy and a Thêm button", () => {
    render(<TabBar />);
    const links = screen.getAllByRole("link");
    expect(links.map((l) => l.textContent)).toEqual(["宅Trang chủ", "今Hôm nay", "命Lá số", "問Hỏi thầy"]);
    expect(links.map((l) => l.getAttribute("href"))).toEqual(["/vi", "/vi/hom-nay", "/vi/la-so", "/vi/hoi"]);
    expect(screen.getByRole("button", { name: /Thêm/ }).getAttribute("aria-expanded")).toBe("false");
  });

  it("Thêm opens the other sections", () => {
    render(<TabBar />);
    fireEvent.click(screen.getByRole("button", { name: /Thêm/ }));
    const more = screen.getAllByRole("link").map((l) => l.getAttribute("href"));
    for (const href of ["/vi/xem-so", "/vi/tu-vi-2027", "/vi/kien-thuc", "/vi/mua", "/vi/tai-khoan"]) expect(more).toContain(href);
  });

  it("marks the current tab, and Thêm for a section under it", () => {
    render(<TabBar />);
    expect(screen.getByRole("link", { name: /Lá số/ }).getAttribute("aria-current")).toBe("page");
    expect(screen.getByRole("link", { name: /Trang chủ/ }).getAttribute("aria-current")).toBeNull();
    cleanup();
    pathname.value = "/vi/tai-khoan/giao-dich";
    render(<TabBar />);
    expect(screen.getByRole("button", { name: /Thêm/ }).getAttribute("data-current")).toBe("true");
  });
});

describe("SiteNav (desktop)", () => {
  it("lists every section but Trang chủ and Tài khoản (brand and header name link there), Nạp lượt included", () => {
    render(<SiteNav />);
    expect(screen.getAllByRole("link").map((l) => l.textContent)).toEqual([
      "Hôm nay",
      "Lá số",
      "Hỏi thầy",
      "Xem số",
      "Tử vi 2027",
      "Kiến thức",
      "Nạp lượt",
    ]);
  });
});

describe("isActive", () => {
  const item = (k: string) => NAV.find((n) => n.key === k)!;
  it.each([
    ["home", "/vi", true],
    ["home", "/vi/la-so", false],
    ["ask", "/vi/hoi/33333333-3333-4333-8333-333333333333", true],
    ["ask", "/vi/lich-su", true],
    ["account", "/vi/tai-khoan/giao-dich", true],
    ["learn", "/vi/kien-thuc/cung/menh", true],
    ["today", "/vi/la-so", false],
    ["buy", "/vi/thanh-toan/33333333-3333-4333-8333-333333333333", true],
  ])("%s on %s is %s", (k, path, want) => {
    expect(isActive(item(k), path)).toBe(want);
  });
});
