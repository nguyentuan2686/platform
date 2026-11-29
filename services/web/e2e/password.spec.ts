import { expect, test } from "@playwright/test";
import { stub } from "./helpers";

const PW = "một-câu-dễ-nhớ-dài";

test.beforeEach(async () => {
  await stub("/__reset");
});

test("sign up -> recovery code shown once -> account lists the username; log out and log in again", async ({ page }) => {
  await page.goto("/vi/dang-nhap?next=/vi/tai-khoan");
  await page.getByRole("link", { name: "Đăng ký" }).click();
  await expect(page).toHaveURL(/tab=dang-ky/);
  await page.getByLabel("Tên đăng nhập").fill("an.test");
  await page.getByLabel("Mật khẩu", { exact: true }).fill(PW);
  await page.getByLabel("Nhập lại mật khẩu").fill(PW);
  await page.getByRole("button", { name: "Tạo tài khoản" }).click();

  await page.waitForURL((u) => u.pathname === "/vi/dang-nhap/ma-khoi-phuc");
  await expect(page.getByText("ABCDE-FGHJK-MNPQR-STVWX")).toBeVisible();
  await page.getByRole("button", { name: "Tôi đã lưu mã" }).click();
  await page.waitForURL((u) => u.pathname === "/vi/tai-khoan");
  await expect(page.getByRole("heading", { name: "Cách đăng nhập" })).toBeVisible();
  await expect(page.getByText("an.test").first()).toBeVisible();

  // The code is gone once acknowledged.
  await page.goto("/vi/dang-nhap/ma-khoi-phuc");
  await expect(page.getByText("ABCDE-FGHJK-MNPQR-STVWX")).toHaveCount(0);

  await page.goto("/vi/tai-khoan");
  await page.getByRole("button", { name: "Đăng xuất" }).click();
  await page.goto("/vi/dang-nhap?next=/vi/tai-khoan");
  await page.getByLabel("Tên đăng nhập").fill("an.test");
  await page.getByLabel("Mật khẩu", { exact: true }).fill("sai-mat-khau-roi");
  await page.getByRole("button", { name: "Đăng nhập", exact: true }).click();
  await expect(page.getByText("Tên đăng nhập hoặc mật khẩu chưa đúng.")).toBeVisible();
  await expect(page.getByLabel("Tên đăng nhập")).toHaveValue("an.test");

  await page.getByLabel("Mật khẩu", { exact: true }).fill(PW);
  await page.getByRole("button", { name: "Đăng nhập", exact: true }).click();
  await page.waitForURL((u) => u.pathname === "/vi/tai-khoan");
});

test("a taken username is explained on the field; no Facebook button while FACEBOOK_LOGIN is off", async ({ page }) => {
  for (let i = 0; i < 2; i++) {
    await page.context().clearCookies();
    await page.goto("/vi/dang-nhap?tab=dang-ky");
    await page.getByLabel("Tên đăng nhập").fill("trung.ten");
    await page.getByLabel("Mật khẩu", { exact: true }).fill(PW);
    await page.getByLabel("Nhập lại mật khẩu").fill(PW);
    await page.getByRole("button", { name: "Tạo tài khoản" }).click();
    if (i === 0) await page.waitForURL((u) => u.pathname === "/vi/dang-nhap/ma-khoi-phuc");
  }
  await expect(page.getByText("Tên đăng nhập này đã có người dùng")).toBeVisible();
  await expect(page.getByRole("button", { name: "Tiếp tục với Facebook" })).toHaveCount(0);
});

test("the data deletion page is public and linked from the privacy page", async ({ page }) => {
  await page.goto("/vi/chinh-sach-rieng-tu");
  await page.getByRole("link", { name: "hướng dẫn xóa dữ liệu" }).click();
  await expect(page.getByRole("heading", { name: "Hướng dẫn xóa dữ liệu" })).toBeVisible();
});
