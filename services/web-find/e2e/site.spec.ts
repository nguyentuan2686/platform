import { expect, test } from "@playwright/test";

test("app shell: name, footer policy pages, manifest and noindex", async ({ page, request }) => {
  await page.goto("/");
  await expect(page.getByRole("heading", { level: 1, name: "Find Anything" })).toBeVisible();
  await expect(page.getByRole("link", { name: "Đăng nhập" }).first()).toBeVisible();
  await expect(page.locator('meta[name="robots"]')).toHaveAttribute("content", /noindex/);
  await page.getByRole("navigation", { name: "Chân trang" }).getByRole("link", { name: "Chính sách quyền riêng tư" }).click();
  await expect(page.getByRole("heading", { name: "Chính sách quyền riêng tư", level: 1 })).toBeVisible();
  await expect(page.getByText("mã băm không thể đảo ngược")).toBeVisible();
  await page.getByRole("navigation", { name: "Chân trang" }).getByRole("link", { name: "Điều khoản" }).click();
  await expect(page.getByRole("heading", { name: "Điều khoản sử dụng" })).toBeVisible();
  await page.getByRole("navigation", { name: "Chân trang" }).getByRole("link", { name: "Cảm ơn" }).click();
  await expect(page.getByText("Sắp có.")).toBeVisible();
  const manifest = await request.get("/manifest.webmanifest");
  expect(manifest.ok()).toBe(true);
  expect(await manifest.json()).toMatchObject({ name: "Find Anything", display: "standalone" });
  expect((await request.get("/icons/icon-512.png")).ok()).toBe(true);
  await page.setViewportSize({ width: 375, height: 812 });
  await page.goto("/");
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(375);
});

test("BFF refuses unknown routes and cross-site writes", async ({ request, baseURL }) => {
  expect((await request.get("/health/live")).ok()).toBe(true);
  const unknown = await request.get("/api/nope");
  expect(unknown.status()).toBe(404);
  expect((await unknown.json()).reason).toBe("route_not_found");
  const crossSite = await request.post("/api/posts", { headers: { Origin: "https://evil.example.test" }, data: {} });
  expect(crossSite.status()).toBe(403);
  const anon = await request.get("/api/viewer");
  expect(await anon.json()).toEqual({ kind: "anon" });
  const missing = await request.get("/api/profile");
  expect(missing.status()).toBe(401);
  void baseURL;
});

test("sign-up, profile and mail-link pages work through BFF-shaped fixtures", async ({ page }) => {
  let saved: Record<string, unknown> | null = null;
  await page.route("**/api/auth/signup", (route) => route.fulfill({ json: { signedIn: true, recoveryCode: "ABCD-EFGH" } }));
  await page.route("**/api/viewer", (route) => route.fulfill({ json: { kind: "account", account_id: "x", username: "nguoidung" } }));
  await page.route("**/api/profile", async (route) => {
    if (route.request().method() === "PUT") {
      const body = route.request().postDataJSON();
      saved = { gender: body.gender, birth_year: body.birth_year, age: 2026 - body.birth_year, consent_at: "2026-12-12T00:00:00Z" };
      await route.fulfill({ json: saved });
      return;
    }
    await route.fulfill(saved ? { json: saved } : { status: 404, json: { reason: "profile_missing" } });
  });
  await page.goto("/dang-ky");
  await page.getByLabel("Tên đăng nhập").fill("nguoidung");
  await page.getByLabel("Mật khẩu (ít nhất 10 ký tự)").fill("local-fixture-password");
  await page.getByLabel("Tôi đồng ý với").check();
  await page.getByRole("button", { name: "Tạo tài khoản" }).click();
  await expect(page.getByText("ABCD-EFGH")).toBeVisible();
  await page.getByRole("link", { name: "Hoàn tất hồ sơ" }).click();
  await expect(page).toHaveURL(/\/ho-so$/);
  await expect(page.getByText("từ 16 tuổi")).toBeVisible();
  await page.getByLabel("Giới tính").selectOption({ label: "Nữ" });
  await page.getByLabel("Năm sinh").fill("2000");
  await page.getByLabel("Tôi đồng ý để ứng dụng").check();
  await page.getByRole("button", { name: "Lưu hồ sơ" }).click();
  await expect(page.getByText("Đã lưu hồ sơ.")).toBeVisible();
  await expect(page.getByLabel("Năm sinh")).toHaveValue("2000");
  await expect(page.getByLabel("Giới tính")).toHaveValue("FEMALE");

  await page.route("**/api/auth/magic-link/verify", (route) => route.fulfill({ json: { signedIn: true } }));
  await page.goto("/vi/login/verify?token=fixture-token");
  await expect(page).toHaveURL(/\/login\/verify\?token=fixture-token$/);
  await page.getByRole("button", { name: "Đăng nhập" }).click();
  await expect(page.getByText("Đã đăng nhập.")).toBeVisible();
});
