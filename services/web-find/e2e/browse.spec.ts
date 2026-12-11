import { expect, test } from "@playwright/test";

// Fixture ids of e2e/stub/find.mjs.
const MAIN_ID = "11111111-2222-4333-8444-555555555555";
const IMAGE_ID = "66666666-7777-4888-8999-000000000000";
const MAIN_TITLE = "Mất ví da đen ở chợ Vĩnh Yên";
const WARNING = "Cảnh báo: Không chuyển tiền cọc, phí ship trước hay bất kỳ khoản nào để nhận lại đồ/vật nuôi; không gửi mã OTP cho bất kỳ ai.";

test.beforeEach(async () => {
  expect((await fetch("http://127.0.0.1:18088/__reset", { method: "POST" })).ok).toBe(true);
});

test("home: four domain buttons, latest posts and a remembered province", async ({ page }) => {
  await page.goto("/");
  const domains = page.getByRole("navigation", { name: "Chuyên mục" }).getByRole("link");
  await expect(domains).toHaveText([/Đồ thất lạc/, /Vật nuôi/, /Cùng mục đích/, /Ở ghép/]);
  await expect(page.getByRole("link", { name: /Mất ví da đen/ })).toBeVisible();
  await page.getByLabel("Tỉnh/thành").fill("Vĩnh Phúc");
  await page.getByRole("button", { name: "Vĩnh Phúc (nay thuộc Phú Thọ)" }).click();
  await expect(page.getByRole("heading", { name: "Tin mới ở Vĩnh Phúc (nay thuộc Phú Thọ)" })).toBeVisible();
  await page.reload();
  await expect(page.getByRole("heading", { name: "Tin mới ở Vĩnh Phúc (nay thuộc Phú Thọ)" })).toBeVisible();
  await page.getByRole("button", { name: "Bỏ chọn" }).click();
  await expect(page.getByRole("heading", { name: "Tin mới", exact: true })).toBeVisible();
  await domains.filter({ hasText: "Ở ghép" }).click();
  await expect(page).toHaveURL(/\/o-ghep$/);
  await expect(page.getByText("Chưa có tin nào phù hợp.")).toBeVisible();
});

test("list pages with Xem thêm and a side filter, then the detail with the scam warning", async ({ page }) => {
  await page.goto("/do-that-lac");
  await expect(page.getByRole("heading", { level: 1, name: "Đồ thất lạc" })).toBeVisible();
  await expect(page.getByRole("link", { name: "Đăng tin" })).toHaveAttribute("href", "/dang-tin/do-that-lac");
  const cards = page.locator(".post-list .post-card");
  await expect(cards).toHaveCount(20);
  await page.getByRole("button", { name: "Xem thêm" }).click();
  await expect(cards).toHaveCount(25);
  await expect(page.getByRole("button", { name: "Xem thêm" })).toHaveCount(0);

  await page.getByLabel("Loại tin").selectOption({ label: "Nhặt được" });
  await expect(page).toHaveURL(/side=FOUND/);
  await expect(cards).toHaveCount(12);
  await page.getByLabel("Loại tin").selectOption({ label: "Mất" });
  await expect(page).toHaveURL(/side=LOST/);

  await page.getByRole("link", { name: new RegExp(MAIN_TITLE) }).click();
  await expect(page).toHaveURL(new RegExp(`/tin/${MAIN_ID}$`));
  await expect(page.getByRole("heading", { level: 1, name: MAIN_TITLE })).toBeVisible();
  await expect(page.getByRole("note")).toHaveText(WARNING);
  await expect(page.getByText("Phường Vĩnh Yên, Vĩnh Phúc (nay thuộc Phú Thọ) · gần chợ Vĩnh Yên")).toBeVisible();
  await expect(page.getByRole("definition").filter({ hasText: "Ví / bóp" })).toBeVisible();
  await expect(page.getByRole("definition").filter({ hasText: "Đen" })).toBeVisible();
  await expect(page.getByRole("img", { name: `Ảnh 1 của tin: ${MAIN_TITLE}` })).toBeVisible();
  await expect(page.getByRole("button", { name: "Liên hệ (sắp có)" })).toBeDisabled();
  await expect(page.getByRole("button", { name: "Chia sẻ" })).toBeEnabled();
  await expect(page.getByRole("button", { name: "Đã tìm thấy" })).toHaveCount(0);
});

test("detail has Open Graph meta with an absolute image URL", async ({ page, request, baseURL }) => {
  await page.goto(`/tin/${MAIN_ID}`);
  await expect(page.locator('meta[property="og:title"]')).toHaveAttribute("content", MAIN_TITLE);
  await expect(page.locator('meta[property="og:description"]')).toHaveAttribute("content", /Ví da màu đen/);
  await expect(page.locator('meta[property="og:image"]')).toHaveAttribute("content", `${baseURL}/api/images/${IMAGE_ID}`);
  const image = await request.get(`/api/images/${IMAGE_ID}`);
  expect(image.status()).toBe(200);
  expect(image.headers()["content-type"]).toContain("image/jpeg");
  expect((await request.get("/tin/aaaaaaaa-0000-4000-8000-000000000000")).status()).toBe(404);
  expect((await request.get("/tin/not-a-uuid")).status()).toBe(404);
});

test("owner: Của tôi lists status and expiry; detail marks found, renews and deletes", async ({ page, context, baseURL }) => {
  await context.addCookies([{ name: "find_sid", value: "owner-token", url: baseURL! }]);
  await page.goto("/cua-toi");
  await expect(page.getByRole("heading", { level: 1, name: "Tin của tôi" })).toBeVisible();
  const mine = page.locator(".post-card").filter({ hasText: MAIN_TITLE });
  await expect(mine).toContainText("Đang mở · hết hạn 11/01/2027");
  await mine.getByRole("link").click();
  await expect(page).toHaveURL(new RegExp(`/tin/${MAIN_ID}$`));
  await expect(page.getByRole("link", { name: "Sửa" })).toHaveAttribute("href", `/dang-tin/do-that-lac?sua=${MAIN_ID}`);

  await page.getByRole("button", { name: "Gia hạn" }).click();
  await expect(page.getByText("Đã gia hạn tin thêm 30 ngày.")).toBeVisible();
  await expect(page.getByRole("definition").filter({ hasText: "11/02/2027" })).toBeVisible();

  await page.getByRole("button", { name: "Đã tìm thấy" }).click();
  await expect(page.getByText("Trạng thái: Đã tìm thấy")).toBeVisible();
  await expect(page.getByRole("button", { name: "Đã tìm thấy" })).toHaveCount(0);

  page.once("dialog", (dialog) => void dialog.accept());
  await page.getByRole("button", { name: "Xóa" }).click();
  await expect(page).toHaveURL(/\/cua-toi$/);
  await expect(page.locator(".post-card").filter({ hasText: MAIN_TITLE })).toHaveCount(0);
});

test("Của tôi asks a visitor to sign in", async ({ page }) => {
  await page.goto("/cua-toi");
  await expect(page.getByRole("main").getByRole("link", { name: "đăng nhập" })).toHaveAttribute("href", "/dang-nhap");
});
