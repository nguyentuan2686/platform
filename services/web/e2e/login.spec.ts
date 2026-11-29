import { expect, test } from "@playwright/test";
import { castChart, IDENTITY, logIn, login, READING, signUp, stub, stubCalls, TEST_PASSWORD, TEST_USER } from "./helpers";

const MERGE = "POST /internal/qa/merge";

test.beforeEach(async () => {
  await stub("/__reset");
});

test("the login page offers username/password and providers only: no email login anywhere", async ({ page, request }) => {
  await page.goto("/vi/dang-nhap");
  await expect(page.getByLabel("Tên đăng nhập")).toBeVisible();
  await expect(page.getByRole("textbox", { name: /email/i })).toHaveCount(0);
  await expect(page.getByRole("button", { name: /link đăng nhập/i })).toHaveCount(0);
  await expect(page.getByRole("button", { name: "Tiếp tục với Google" })).toHaveCount(0); // GOOGLE_LOGIN off here
  expect((await request.get("/vi/dang-nhap/xac-nhan?token=x", { maxRedirects: 0 })).status()).toBe(404);
  // The only email on sign-up is the optional one for password reset (EMAIL_RESET=1 here).
  await page.goto("/vi/dang-nhap?tab=dang-ky");
  await expect(page.getByLabel("Email (không bắt buộc, để lấy lại mật khẩu)")).toBeVisible();
});

test("guest -> password sign-up -> account page with the merged chart and history; logout", async ({ page }) => {
  // 1. A guest casts a chart, then signs up: the chart and Q&A follow into the new account.
  await castChart(page);
  await signUp(page, "/vi/tai-khoan");
  await expect(page.getByText(TEST_USER).first()).toBeVisible();
  await expect(page.locator(".balance-chip")).toHaveText("Còn 1 lượt");
  await expect(page.getByText("Lá số của tôi")).toBeVisible(); // the guest's chart followed
  expect((await stubCalls(READING)).filter((c) => c === MERGE)).toHaveLength(1);

  // 2. Logout revokes the session and clears the cookie.
  await page.getByRole("button", { name: "Đăng xuất" }).click();
  await page.waitForURL((u) => u.pathname === "/vi");
  await expect(page.getByRole("link", { name: "Đăng nhập" }).first()).toBeVisible();
  await expect(page.locator(".balance-chip")).toHaveText("Đăng nhập");
  expect(await stubCalls(IDENTITY)).toContain("DELETE /sessions/current");
});

test("a guest logging into an existing account brings its questions along; next cannot leave the site", async ({
  page,
  browser,
}) => {
  const other = await browser.newContext();
  await signUp(await other.newPage(), undefined, "da.co");
  await other.close();

  await castChart(page);
  await logIn(page, "da.co", "/vi/tai-khoan");
  await expect(page.getByText("Lá số của tôi")).toBeVisible(); // the account had none: the guest's chart moved
  expect((await stubCalls(READING)).filter((c) => c === MERGE)).toHaveLength(1);

  await page.getByRole("button", { name: "Đăng xuất" }).click();
  await page.waitForURL((u) => u.pathname === "/vi");
  await page.goto("/vi/dang-nhap?next=//evil.example");
  await page.getByLabel("Tên đăng nhập").fill("da.co");
  await page.getByLabel("Mật khẩu", { exact: true }).fill(TEST_PASSWORD);
  await page.getByRole("button", { name: "Đăng nhập", exact: true }).click();
  await page.waitForURL((u) => u.pathname === "/vi/la-so"); // the unsafe next falls back
});

test("an invalid optional email on sign-up shows the field error", async ({ page }) => {
  await page.goto("/vi/dang-nhap?tab=dang-ky");
  await page.getByLabel("Tên đăng nhập").fill("sai.email");
  await page.getByLabel("Mật khẩu", { exact: true }).fill(TEST_PASSWORD);
  await page.getByLabel("Nhập lại mật khẩu").fill(TEST_PASSWORD);
  await page.getByLabel("Email (không bắt buộc, để lấy lại mật khẩu)").fill("not-an-email");
  await page.getByRole("button", { name: "Tạo tài khoản" }).click();
  await expect(page.getByText("Email chưa đúng.")).toBeVisible();
});

test("account page: calendar switch and chart deletion behind a confirmation", async ({ page }) => {
  await castChart(page);
  await login(page, "/vi/tai-khoan");
  await expect(page.getByText("Lịch Việt", { exact: true })).toBeVisible();
  await page.getByRole("button", { name: /Đổi lịch/ }).click();
  await expect(page.getByText("Lịch Trung Hoa", { exact: true })).toBeVisible();

  await page.getByRole("button", { name: "Xóa lá số" }).click();
  await expect(page.getByRole("dialog")).toBeVisible();
  await page.getByRole("button", { name: "Thôi" }).click();
  await expect(page.getByRole("dialog")).toBeHidden();
  await expect(page.getByText("Lá số của tôi")).toBeVisible();
  await page.getByRole("button", { name: "Xóa lá số" }).click();
  await page.getByRole("button", { name: "Xóa hẳn" }).click();
  await page.waitForURL((u) => u.pathname === "/vi");
  expect(await stubCalls(READING)).toContain("DELETE /tuvi/qa/readings");
  await page.goto("/vi/tai-khoan");
  await expect(page.getByRole("link", { name: "Lập lá số" })).toBeVisible();
});

test("anonymous /vi/tai-khoan invites to log in", async ({ page }) => {
  await page.goto("/vi/tai-khoan");
  await expect(page.getByRole("heading", { name: "Lưu lá số và nạp lượt" })).toBeVisible();
  await expect(page.locator('main a[href="/vi/dang-nhap?next=/vi/tai-khoan"]')).toBeVisible();
});

test("Google endpoints answer 404 while GOOGLE_LOGIN is off", async ({ request, baseURL }) => {
  const start = await request.post("/api/auth/google", { headers: { origin: baseURL ?? "" }, maxRedirects: 0 });
  expect(start.status()).toBe(404);
  const cb = await request.get("/vi/dang-nhap/google?code=x&state=y", { maxRedirects: 0 });
  expect(cb.status()).toBe(404);
});
