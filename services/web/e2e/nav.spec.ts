import { expect, test } from "@playwright/test";
import { castChart, stub } from "./helpers";

test.beforeEach(async () => {
  await stub("/__reset");
});

/** Where each menu item must land for a guest with a chart (Nạp lượt needs a login first). */
const EXPECTED: { label: string; path: string; h1: RegExp }[] = [
  { label: "Trang chủ", path: "/vi", h1: /Xem tử vi online/ },
  { label: "Hôm nay", path: "/vi/hom-nay", h1: /Vận hôm nay/ },
  { label: "Lá số", path: "/vi/la-so", h1: /Lá số tử vi/ },
  { label: "Hỏi thầy", path: "/vi/hoi", h1: /Con muốn hỏi/ },
  { label: "Xem số", path: "/vi/xem-so", h1: /.+/ },
  { label: "Tử vi 2027", path: "/vi/tu-vi-2027", h1: /2027/ },
  { label: "Kiến thức", path: "/vi/kien-thuc", h1: /Kiến thức tử vi/ },
  { label: "Nạp lượt", path: "/vi/dang-nhap", h1: /nạp lượt/i },
  { label: "Tài khoản", path: "/vi/tai-khoan", h1: /.+/ },
];

/** The desktop menu leaves out Trang chủ (the brand links home) and Tài khoản (the header name or "Đăng nhập"). */
const TOP = EXPECTED.filter((e) => e.label !== "Trang chủ" && e.label !== "Tài khoản");

test("the desktop menu stays on one line and the brand leads home", async ({ page }) => {
  for (const width of [1366, 1100, 900]) {
    await page.setViewportSize({ width, height: 800 });
    await page.goto("/vi/kien-thuc");
    const links = page.getByRole("navigation", { name: "Mục chính" }).getByRole("link");
    await expect(links).toHaveText(TOP.map((e) => e.label));
    const tops = await links.evaluateAll((els) => els.map((el) => Math.round(el.getBoundingClientRect().top)));
    expect(new Set(tops).size, `one line at ${width}px`).toBe(1);
    const header = await page.locator(".site-header").evaluate((el) => el.scrollWidth <= el.clientWidth);
    expect(header, `no horizontal overflow at ${width}px`).toBe(true);
  }
  await page.getByRole("link", { name: "Tử Vi Đẩu Số" }).first().click();
  await page.waitForURL((u) => u.pathname === "/vi");
});

test("every top-menu item opens its own page", async ({ page }) => {
  // One chart plus 14 page loads: the 30 s default per test is too tight for that on a loaded 2-core machine.
  test.setTimeout(120_000);
  await castChart(page);
  for (const e of TOP) {
    await page.goto("/vi/kien-thuc"); // start away from every target but one
    const menu = page.getByRole("navigation", { name: "Mục chính" });
    await menu.getByRole("link", { name: e.label, exact: true }).click();
    await page.waitForURL((u) => u.pathname === e.path);
    await expect(page.getByRole("heading", { level: 1 }), e.label).toHaveText(e.h1);
    if (e.label !== "Nạp lượt") {
      await expect(page.getByRole("navigation", { name: "Mục chính" }).getByRole("link", { name: e.label, exact: true })).toHaveAttribute(
        "aria-current",
        "page",
      );
    }
  }
});

test("on a phone the tab bar and Thêm open their own pages", async ({ page }) => {
  await page.setViewportSize({ width: 375, height: 812 });
  await castChart(page);
  const bar = page.getByRole("navigation", { name: "Điều hướng chính" });
  for (const e of EXPECTED.slice(0, 4)) {
    await bar.getByRole("link", { name: e.label }).click();
    await page.waitForURL((u) => u.pathname === e.path);
    await expect(page.getByRole("heading", { level: 1 }), e.label).toHaveText(e.h1);
  }
  await bar.getByRole("button", { name: /Thêm/ }).click();
  await bar.getByRole("link", { name: /Xem số/ }).click();
  await page.waitForURL((u) => u.pathname === "/vi/xem-so");
});
