import { expect, test } from "@playwright/test";

// Fixture ids of e2e/stub/find.mjs.
const MAIN_ID = "11111111-2222-4333-8444-555555555555";
// A 1x1 white JPEG.
const JPEG = Buffer.from("/9j/4AAQSkZJRgABAQEASABIAAD/2wBDAP//////////////////////////////////////////////////////////////////////////////////////wgALCAABAAEBAREA/8QAFBABAAAAAAAAAAAAAAAAAAAAAP/aAAgBAQABPxA=", "base64");
const todayVN = () => new Date(Date.now() + 7 * 3600_000).toISOString().slice(0, 10);

test.beforeEach(async () => {
  expect((await fetch("http://127.0.0.1:18088/__reset", { method: "POST" })).ok).toBe(true);
});

test("create a pet post with an image in two steps and land on its detail", async ({ page, context, baseURL }) => {
  await context.addCookies([{ name: "find_sid", value: "owner-token", url: baseURL! }]);
  await page.goto("/vat-nuoi");
  await page.getByRole("link", { name: "Đăng tin" }).click();
  await expect(page).toHaveURL(/\/dang-tin\/vat-nuoi$/);
  await expect(page.getByRole("heading", { level: 1, name: "Đăng tin: Vật nuôi" })).toBeVisible();

  await page.getByRole("button", { name: "Tiếp tục" }).click();
  await expect(page.getByText("Chọn loài.")).toBeVisible();
  await page.getByLabel("Loại tin").selectOption({ label: "Lạc mất" });
  await page.getByLabel("Loài").selectOption({ label: "Chó" });
  await page.getByLabel("Tỉnh/thành").fill("Vĩnh");
  await page.getByRole("button", { name: "Vĩnh Phúc (nay thuộc Phú Thọ)" }).click();
  await page.getByLabel("Ngày lạc").fill(todayVN());
  await page.getByRole("button", { name: "Tiếp tục" }).click();

  await expect(page.getByRole("heading", { name: "Bước 2/2: Thêm chi tiết (không bắt buộc)" })).toBeVisible();
  await page.getByLabel("Giống").selectOption({ label: "Corgi" });
  await page.getByLabel("Tiêu đề").fill("Lạc corgi ở Vĩnh Yên");
  await page.getByLabel("Thêm ảnh").setInputFiles({ name: "corgi.jpg", mimeType: "image/jpeg", buffer: JPEG });
  await expect(page.getByText("corgi.jpg")).toBeVisible();
  await page.getByRole("button", { name: "Đăng tin" }).click();

  await expect(page).toHaveURL(/\/tin\/[0-9a-f-]{36}$/);
  await expect(page.getByRole("heading", { level: 1, name: "Lạc corgi ở Vĩnh Yên" })).toBeVisible();
  await expect(page.getByRole("img", { name: "Ảnh 1 của tin: Lạc corgi ở Vĩnh Yên" })).toBeVisible();
  await expect(page.getByText("Vĩnh Phúc (nay thuộc Phú Thọ)")).toBeVisible();
  await expect(page.getByRole("definition").filter({ hasText: "Corgi" })).toBeVisible();
  const calls: string[] = await (await fetch("http://127.0.0.1:18088/__calls")).json();
  expect(calls.filter((c) => /^POST \/find\/posts\/[^/]+\/images$/.test(c))).toHaveLength(1);
});

test("without a profile the form sends the user to /ho-so and back", async ({ page, context, baseURL }) => {
  await context.addCookies([{ name: "find_sid", value: "noprofile-token", url: baseURL! }]);
  await page.goto("/dang-tin/cung-muc-dich");
  await expect(page).toHaveURL(/\/ho-so\?next=%2Fdang-tin%2Fcung-muc-dich$/);
  await page.getByLabel("Giới tính").selectOption({ label: "Nữ" });
  await page.getByLabel("Năm sinh").fill("2000");
  await page.getByRole("checkbox").check();
  await page.getByRole("button", { name: "Lưu hồ sơ" }).click();
  await expect(page).toHaveURL(/\/dang-tin\/cung-muc-dich$/);
  await expect(page.getByRole("heading", { level: 1, name: "Đăng tin: Cùng mục đích" })).toBeVisible();
  await expect(page.getByLabel("Chủ đề")).toBeVisible();
});

test("edit loads the post, keeps values after a failed check and saves", async ({ page, context, baseURL }) => {
  await context.addCookies([{ name: "find_sid", value: "owner-token", url: baseURL! }]);
  await page.goto(`/dang-tin/do-that-lac?sua=${MAIN_ID}`);
  await expect(page.getByRole("heading", { level: 1, name: "Sửa tin: Đồ thất lạc" })).toBeVisible();
  await expect(page.getByLabel("Loại đồ")).toHaveValue("wallet");
  await expect(page.getByText("Vĩnh Phúc (nay thuộc Phú Thọ)")).toBeVisible();
  await page.getByRole("button", { name: "Tiếp tục" }).click();
  await expect(page.getByLabel("Tiêu đề")).toHaveValue("Mất ví da đen ở chợ Vĩnh Yên");
  await expect(page.getByRole("button", { name: "Bỏ qua" })).toHaveCount(0);

  await page.getByLabel("Tiêu đề").fill("Mất ví da đen (đã sửa)");
  await page.getByLabel("Hiệu").fill("Gucci");
  await page.getByRole("button", { name: "Quay lại" }).click();
  const tomorrow = new Date(Date.parse(todayVN()) + 86_400_000).toISOString().slice(0, 10);
  await page.getByLabel("Ngày mất").fill(tomorrow);
  await page.getByRole("button", { name: "Tiếp tục" }).click();
  await expect(page.getByText("Ngày không được ở tương lai.")).toBeVisible();
  await expect(page.getByLabel("Ngày mất")).toHaveValue(tomorrow);
  await page.getByLabel("Ngày mất").fill(todayVN());
  await page.getByRole("button", { name: "Tiếp tục" }).click();
  await expect(page.getByLabel("Tiêu đề")).toHaveValue("Mất ví da đen (đã sửa)");
  await expect(page.getByLabel("Hiệu")).toHaveValue("Gucci");
  await page.getByRole("button", { name: "Lưu thay đổi" }).click();
  await expect(page).toHaveURL(new RegExp(`/tin/${MAIN_ID}$`));
  await expect(page.getByRole("heading", { level: 1, name: "Mất ví da đen (đã sửa)" })).toBeVisible();
  await expect(page.getByRole("definition").filter({ hasText: "Gucci" })).toBeVisible();
});
