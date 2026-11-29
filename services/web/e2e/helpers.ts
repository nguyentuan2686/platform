import type { Page } from "@playwright/test";

export const IDENTITY = "http://127.0.0.1:18084";
export const READING = "http://127.0.0.1:18083";
/** Test credentials only (the stub keeps them in memory until /__reset). */
export const TEST_USER = "an.test";
export const TEST_PASSWORD = "một-câu-dễ-nhớ-dài";

export const stub = (path: "/__down" | "/__up" | "/__reset") => fetch(`http://127.0.0.1:18082${path}`, { method: "POST" });

/** The "METHOD /path" calls a stub port received since the last reset. */
export async function stubCalls(base: string): Promise<string[]> {
  return (await fetch(`${base}/__calls`)).json();
}

/** Casts a chart as a guest through the home form (lands on /vi/la-so). */
export async function castChart(page: Page) {
  await page.goto("/vi");
  await page.getByLabel("Ngày sinh", { exact: true }).fill("15/01/1990");
  await page.getByLabel("Giờ sinh", { exact: true }).fill("08:30");
  await page.getByLabel("Nam", { exact: true }).check();
  await page.getByRole("checkbox", { name: /Ta được lưu ngày giờ sinh của con/ }).check();
  await page.getByRole("button", { name: /Xin Lão Thiên Cơ xem giúp/ }).click();
  await page.waitForURL((u) => u.pathname === "/vi/la-so");
}

/**
 * Signs up `username` with a password from /vi/dang-nhap (optionally with ?next=); this browser's guest
 * chart and questions follow into the account. Acknowledges the recovery code and lands on `next`
 * (default /vi/la-so).
 */
export async function signUp(page: Page, next?: string, username = TEST_USER) {
  await page.goto(`/vi/dang-nhap?tab=dang-ky${next ? `&next=${next}` : ""}`);
  await page.getByLabel("Tên đăng nhập").fill(username);
  await page.getByLabel("Mật khẩu", { exact: true }).fill(TEST_PASSWORD);
  await page.getByLabel("Nhập lại mật khẩu").fill(TEST_PASSWORD);
  await page.getByRole("button", { name: "Tạo tài khoản" }).click();
  await page.waitForURL((u) => u.pathname === "/vi/dang-nhap/ma-khoi-phuc");
  await page.getByRole("button", { name: "Tôi đã lưu mã" }).click();
  await page.waitForURL((u) => u.pathname === (next ?? "/vi/la-so"));
}

/** Logs an existing account in by username and password; lands on `next` (default /vi/la-so). */
export async function logIn(page: Page, username: string, next?: string) {
  await page.goto(next ? `/vi/dang-nhap?next=${next}` : "/vi/dang-nhap");
  await page.getByLabel("Tên đăng nhập").fill(username);
  await page.getByLabel("Mật khẩu", { exact: true }).fill(TEST_PASSWORD);
  await page.getByRole("button", { name: "Đăng nhập", exact: true }).click();
  await page.waitForURL((u) => u.pathname === (next ?? "/vi/la-so"));
}

/** A fresh account for later suites (sign-up is the only way in besides Google/Facebook); lands on `next`. */
export const login = (page: Page, next?: string) => signUp(page, next);
