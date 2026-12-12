import { devices, expect, test, type Page } from "@playwright/test";
import { IDENTITY, READING, signUp, stub } from "./helpers";

const PAYMENT = "http://127.0.0.1:18085";
const post = (url: string, body: unknown) =>
  fetch(url, { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify(body) });
/** One reading in the reading-tuvi stub (test control, nobody's history); a status other than ANSWERED leaves it unanswered. */
const seedQa = (question: string, topic: string, status?: string) =>
  post(`${READING}/__admin-qa-seed`, { question, answer: "Câu trả lời của thầy.", topic, ...(status ? { status } : {}) });

const PAGES = [
  "/vi/quan-tri",
  "/vi/quan-tri/truy-cap",
  "/vi/quan-tri/nguoi-dung",
  "/vi/quan-tri/nguoi-dung/00000000-0000-4000-8000-000000000001",
  "/vi/quan-tri/thanh-toan",
  "/vi/quan-tri/hoi-dap",
];

const overflow = (page: Page) => page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);

test.beforeEach(async () => {
  await stub("/__reset");
});

test("anonymous visitors and non-admin accounts get 404 on every admin page", async ({ page, browser }) => {
  const anon = await browser.newContext();
  const anonPage = await anon.newPage();
  for (const path of PAGES) expect((await anonPage.goto(path))?.status(), path).toBe(404);
  await anon.close();

  await signUp(page);
  for (const path of PAGES) expect((await page.goto(path))?.status(), path).toBe(404);
});

test("an admin sees the dashboard with every upstream's numbers and opens the unanswered questions", async ({ page }) => {
  await seedQa("Sự nghiệp năm sau của tôi ra sao?", "SuNghiep", "FAILED");
  await seedQa("Gia đạo có yên không?", "GiaDao");
  await signUp(page, undefined, "admin.dash");

  await page.goto("/vi/quan-tri");
  await expect(page.getByRole("heading", { level: 1, name: "Tổng quan" })).toBeVisible();
  // seeded totals of the stubs (+1 account: this admin)
  await expect(page.getByRole("group", { name: "Người dùng" })).toContainText("1.285");
  await expect(page.getByRole("group", { name: "Doanh thu" })).toContainText("182.430.000đ");
  await expect(page.getByRole("group", { name: "Lượt truy cập" })).toContainText("lượt xem 30 ngày");
  await expect(page.getByRole("group", { name: "Chưa trả lời" })).toContainText("1");
  await expect(page.getByRole("img", { name: "Doanh thu 30 ngày" })).toBeVisible();
  await expect(page.getByRole("img", { name: "Câu hỏi và trả lời" })).toBeVisible();
  await expect(page.getByRole("list", { name: "Phễu 30 ngày" })).toContainText("Đơn đã trả");
  await expect(page.getByText(/NaN|undefined/)).toHaveCount(0);
  const nav = page.getByRole("navigation", { name: "Mục quản trị" });
  await expect(nav.getByRole("link", { name: /Hỏi đáp/ })).toContainText("1");

  await page.getByRole("link", { name: "Xử lý: Câu hỏi chưa trả lời" }).click();
  await page.waitForURL((u) => u.pathname === "/vi/quan-tri/hoi-dap" && u.searchParams.get("status") === "unanswered");
  await expect(page.getByText("Sự nghiệp năm sau của tôi ra sao?")).toBeVisible();
  await expect(page.getByText("Gia đạo có yên không?")).toHaveCount(0);
  await page.getByRole("navigation", { name: "Lọc theo trạng thái" }).getByRole("link", { name: "Tất cả" }).click();
  await page.waitForURL((u) => u.pathname === "/vi/quan-tri/hoi-dap" && !u.searchParams.has("status"));
  await expect(page.getByText("Gia đạo có yên không?")).toBeVisible();
});

test("the dashboard still renders when payment-svc is down, with its cards marked", async ({ page }) => {
  await signUp(page, undefined, "admin.down");
  // the web calls payment-svc server side: take only the payment stub down
  await post(`${PAYMENT}/__down?only=payment-svc`, {});
  await page.goto("/vi/quan-tri");
  await post(`${PAYMENT}/__up`, {});
  await expect(page.getByRole("heading", { level: 1, name: "Tổng quan" })).toBeVisible();
  await expect(page.getByRole("group", { name: "Doanh thu" })).toContainText("Không tải được");
});

test("the page-view beacon reaches /api/pv and web flushes the counts to identity-svc", async ({ browser }) => {
  const ctx = await browser.newContext({ userAgent: devices["Desktop Chrome"].userAgent });
  // the beacon skips automated browsers: present this one as a person's
  await ctx.addInitScript(() => Object.defineProperty(Navigator.prototype, "webdriver", { get: () => false }));
  const page = await ctx.newPage();
  const beacon = page.waitForRequest((r) => r.url().endsWith("/api/pv") && r.method() === "POST");
  await page.goto("/vi/kien-thuc");
  expect(JSON.parse((await beacon).postData() ?? "{}")).toEqual({ path: "/vi/kien-thuc", ref: "" });

  await expect
    .poll(
      async () => {
        const batches = (await (await fetch(`${IDENTITY}/__page-views`)).json()) as { views: { path: string; referrer: string }[]; visitors: unknown[] }[];
        return batches.flatMap((b) => b.views).find((v) => v.path === "/vi/kien-thuc") ?? null;
      },
      { timeout: 30_000 },
    )
    .toMatchObject({ path: "/vi/kien-thuc", referrer: "(truc tiep)" });
  const batches = (await (await fetch(`${IDENTITY}/__page-views`)).json()) as { visitors: { hash: string }[] }[];
  expect(batches.flatMap((b) => b.visitors).every((v) => /^[0-9a-f]{64}$/.test(v.hash))).toBe(true);
  await ctx.close();
});

test("the payment queue's actions work from /vi/quan-tri/thanh-toan", async ({ page }) => {
  await post(`${PAYMENT}/__admin-pay-seed`, { amount: 50000, content: "CK KHONG CO MA" });
  await signUp(page, undefined, "admin.pay");
  await page.goto("/vi/quan-tri/thanh-toan");
  await expect(page.getByRole("heading", { level: 1, name: "Thanh toán" })).toBeVisible();
  await expect(page.getByText("CK KHONG CO MA")).toBeVisible();
  await expect(page.getByRole("group", { name: "Doanh thu" })).toContainText("đ");
  await page.getByLabel("Cách đóng").selectOption("IGNORED");
  await page.getByRole("button", { name: "Đóng" }).click();
  // the action revalidates the page: the closed transfer leaves the queue (its form and message with it)
  await expect(page.getByText("CK KHONG CO MA")).toHaveCount(0);
  await expect(page.getByText("Không có giao dịch chưa khớp.")).toBeVisible();
});

test("an admin finds an account and opens its read-only detail", async ({ page }) => {
  await signUp(page, undefined, "admin.users");
  const res = await page.goto("/vi/quan-tri/nguoi-dung");
  expect(res?.headers()["referrer-policy"]).toBe("no-referrer");
  await expect(page.getByRole("group", { name: "Tài khoản" })).toContainText("1.285");
  await page.getByLabel("Email, tên đăng nhập, tên hiển thị hoặc mã tài khoản").fill("minhanh");
  await page.getByRole("button", { name: "Tìm" }).click();
  await page.waitForURL((u) => u.searchParams.get("q") === "minhanh");
  await expect(page.getByRole("link", { name: "Ngọc Lan" })).toHaveCount(0);
  await page.getByRole("link", { name: "Nguyễn Minh Anh" }).click();
  await page.waitForURL((u) => /\/vi\/quan-tri\/nguoi-dung\/[0-9a-f-]{36}$/.test(u.pathname));
  await expect(page.getByRole("heading", { level: 1, name: "Nguyễn Minh Anh" })).toBeVisible();
  await expect(page.getByText("minhanh@example.com")).toBeVisible();
  await expect(page.getByRole("heading", { name: "Sổ lượt hỏi" })).toBeVisible();
  await expect(page.getByText("TVD4821")).toBeVisible();
});

test("on a phone the admin menu opens as a drawer and nothing scrolls sideways", async ({ browser }) => {
  const ctx = await browser.newContext({ viewport: { width: 390, height: 844 } });
  const page = await ctx.newPage();
  await signUp(page, undefined, "admin.phone");
  await page.goto("/vi/quan-tri");
  await expect(page.getByRole("heading", { level: 1, name: "Tổng quan" })).toBeVisible();
  expect(await overflow(page)).toBeLessThanOrEqual(0);
  const users = page.getByRole("navigation", { name: "Mục quản trị" }).getByRole("link", { name: "Người dùng" });
  await expect(users).toBeHidden();
  const menu = page.getByRole("button", { name: "Mở menu quản trị" });
  await menu.click();
  await expect(menu).toHaveAttribute("aria-expanded", "true");
  await users.click();
  await page.waitForURL((u) => u.pathname === "/vi/quan-tri/nguoi-dung");
  await expect(page.getByRole("button", { name: "Mở menu quản trị" })).toHaveAttribute("aria-expanded", "false");
  expect(await overflow(page)).toBeLessThanOrEqual(0);
  for (const path of ["/vi/quan-tri/thanh-toan", "/vi/quan-tri/truy-cap"]) {
    await page.goto(path);
    expect(await overflow(page), path).toBeLessThanOrEqual(0);
  }
  await ctx.close();
});
