import { expect, test } from "@playwright/test";
import { READING, signUp, stub } from "./helpers";

/** Stores one answered paid reading in the reading-tuvi stub (test control, nobody's history). */
const seed = (question: string, answer: string, topic: string) =>
  fetch(`${READING}/__admin-qa-seed`, {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ question, answer, topic }),
  });

test.beforeEach(async () => {
  await stub("/__reset");
  await seed("Năm nay chuyện tình duyên của tôi thế nào?", "Con à, tình duyên năm nay thuận, mùa thu dễ gặp người hợp ý.", "TinhDuyen");
  await seed("Tài lộc tháng sau ra sao?", "Tài lộc của con bình ổn.", "TaiLoc");
});

test("a non-admin account gets 404 on the Hỏi đáp review", async ({ page }) => {
  await signUp(page);
  const res = await page.goto("/vi/quan-tri/hoi-dap");
  expect(res?.status()).toBe(404);
});

test("an admin (identity's admin flag) searches, reads a thread and rates it, on a phone", async ({ browser }) => {
  const ctx = await browser.newContext({ viewport: { width: 390, height: 844 } });
  const page = await ctx.newPage();
  await signUp(page, undefined, "admin.test");

  await page.goto("/vi/quan-tri/hoi-dap");
  await expect(page.getByRole("heading", { name: "Hỏi đáp" })).toBeVisible();
  await expect(page.getByText("Năm nay chuyện tình duyên của tôi thế nào?")).toBeVisible();
  await expect(page.getByText("Tài lộc tháng sau ra sao?")).toBeVisible();
  await expect(page.getByText(/Hôm nay: \d+ câu/)).toBeVisible();
  const overflow = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
  expect(overflow).toBeLessThanOrEqual(0);

  await page.getByLabel("Tìm trong câu hỏi và trả lời").fill("tinh duyen");
  await page.getByRole("button", { name: "Lọc" }).click();
  await page.waitForURL((u) => u.searchParams.get("q") === "tinh duyen");
  await expect(page.getByText("Tài lộc tháng sau ra sao?")).toHaveCount(0);
  await page.getByText("Năm nay chuyện tình duyên của tôi thế nào?").click();

  await page.waitForURL((u) => /^\/vi\/quan-tri\/hoi-dap\/[0-9a-f-]{36}$/.test(u.pathname));
  await expect(page.getByRole("heading", { name: "Tình duyên" })).toBeVisible();
  await expect(page.getByText("Con à, tình duyên năm nay thuận, mùa thu dễ gặp người hợp ý.")).toBeVisible();
  await page.getByLabel("Nhận xét của bạn").fill("Nên nói rõ tháng nào");
  await page.getByRole("button", { name: "Kém" }).click();
  await expect(page.getByText("Đã lưu đánh giá.")).toBeVisible();
  await expect(page.getByLabel("Nhận xét của bạn")).toHaveValue("Nên nói rõ tháng nào");
  await expect(page.getByRole("button", { name: "Kém" })).toHaveAttribute("aria-pressed", "true");

  await page.getByRole("link", { name: "‹ Danh sách hỏi đáp" }).click();
  await page.waitForURL((u) => u.pathname === "/vi/quan-tri/hoi-dap");
  await expect(page.getByRole("link", { name: /Tình duyên · Trả phí .* · Kém/ })).toBeVisible();
  await ctx.close();
});
