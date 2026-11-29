import { expect, test, type Page } from "@playwright/test";
import { IDENTITY, stub } from "./helpers";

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
  // Logout lands on /vi; going on before it does races the POST and the still-logged-in login page redirects away.
  await page.waitForURL((u) => u.pathname === "/vi");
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

async function signUp(page: Page, username: string) {
  await page.goto("/vi/dang-nhap?tab=dang-ky&next=/vi/tai-khoan");
  await page.getByLabel("Tên đăng nhập").fill(username);
  await page.getByLabel("Mật khẩu", { exact: true }).fill(PW);
  await page.getByLabel("Nhập lại mật khẩu").fill(PW);
  await page.getByRole("button", { name: "Tạo tài khoản" }).click();
  await page.waitForURL((u) => u.pathname === "/vi/dang-nhap/ma-khoi-phuc");
}

async function logOutAndLogIn(page: Page, username: string, password: string) {
  await page.goto("/vi/tai-khoan");
  await page.getByRole("button", { name: "Đăng xuất" }).click();
  // Logout lands on /vi; going on before it does races the POST and the still-logged-in login page redirects away.
  await page.waitForURL((u) => u.pathname === "/vi");
  await page.goto("/vi/dang-nhap?next=/vi/tai-khoan");
  await page.getByLabel("Tên đăng nhập").fill(username);
  await page.getByLabel("Mật khẩu", { exact: true }).fill(password);
  await page.getByRole("button", { name: "Đăng nhập", exact: true }).click();
}

test("the recovery code page shows a readable Chép button; Họ tên stays in the field after saving", async ({ page }) => {
  await signUp(page, "ten.hien");
  const copy = page.getByRole("button", { name: "Sao chép mã khôi phục" });
  await expect(copy).toHaveText("Chép");
  // Ink text on the dark page was an empty pill: the label's colour must differ from the page background.
  const [fg, bg] = await copy.evaluate((b) => [getComputedStyle(b).color, getComputedStyle(document.body).backgroundColor]);
  expect(fg).not.toBe(bg);
  expect(fg).not.toBe("rgb(43, 30, 22)"); // --ink
  await page.getByRole("button", { name: "Tôi đã lưu mã" }).click();
  await page.waitForURL((u) => u.pathname === "/vi/tai-khoan");

  await page.getByLabel("Họ tên").fill("  Nguyễn   An ");
  await page.getByRole("button", { name: "Lưu họ tên" }).click();
  await expect(page.getByText("Đã lưu họ tên.")).toBeVisible();
  await expect(page.getByLabel("Họ tên")).toHaveValue("Nguyễn An");
  await page.reload();
  await expect(page.getByLabel("Họ tên")).toHaveValue("Nguyễn An");
});

test("change password: the wrong current one is refused, the new one logs in and the old one no longer does", async ({ page }) => {
  const NEW = "mật-khẩu-mới-đủ-dài";
  await signUp(page, "doi.mk");
  await page.getByRole("button", { name: "Tôi đã lưu mã" }).click();
  await page.waitForURL((u) => u.pathname === "/vi/tai-khoan");

  await page.getByText("Đổi mật khẩu", { exact: true }).first().click(); // opens the <details>
  await page.getByLabel("Mật khẩu hiện tại").first().fill("khong-phai-mat-khau");
  await page.getByLabel("Mật khẩu mới (ít nhất 10 ký tự)").fill(NEW);
  await page.getByLabel("Nhập lại mật khẩu mới").first().fill(NEW);
  await page.getByRole("button", { name: "Đổi mật khẩu" }).click();
  await expect(page.getByText("Mật khẩu hiện tại chưa đúng.")).toBeVisible();

  await page.getByLabel("Mật khẩu hiện tại").first().fill(PW);
  await page.getByLabel("Mật khẩu mới (ít nhất 10 ký tự)").fill(NEW);
  await page.getByLabel("Nhập lại mật khẩu mới").first().fill(NEW);
  await page.getByRole("button", { name: "Đổi mật khẩu" }).click();
  await expect(page.getByText("Đã đổi mật khẩu.", { exact: false })).toBeVisible();

  await logOutAndLogIn(page, "doi.mk", PW);
  await expect(page.getByText("Tên đăng nhập hoặc mật khẩu chưa đúng.")).toBeVisible();
  await page.getByLabel("Mật khẩu", { exact: true }).fill(NEW);
  await page.getByRole("button", { name: "Đăng nhập", exact: true }).click();
  await page.waitForURL((u) => u.pathname === "/vi/tai-khoan");
});

test("Quên mật khẩu: the recovery code sets a new password, logs in and is replaced by a new code", async ({ page }) => {
  const NEW = "khôi-phục-xong-rồi";
  await signUp(page, "quen.mk");
  await page.getByRole("button", { name: "Tôi đã lưu mã" }).click();
  await page.waitForURL((u) => u.pathname === "/vi/tai-khoan");
  await page.getByRole("button", { name: "Đăng xuất" }).click();
  // Logout lands on /vi; going on before it does races the POST and the still-logged-in login page redirects away.
  await page.waitForURL((u) => u.pathname === "/vi");

  await page.goto("/vi/dang-nhap");
  await page.getByRole("link", { name: "Quên mật khẩu?" }).click();
  await page.waitForURL((u) => u.pathname === "/vi/dang-nhap/khoi-phuc");
  await page.getByLabel("Tên đăng nhập", { exact: true }).fill("quen.mk");
  await page.getByLabel("Mã khôi phục").fill("WRONG-WRONG-WRONG-WRONG");
  await page.getByLabel("Mật khẩu mới", { exact: true }).fill(NEW);
  await page.getByLabel("Nhập lại mật khẩu mới").fill(NEW);
  await page.getByRole("button", { name: "Đặt mật khẩu mới" }).click();
  await expect(page.getByText("Tên đăng nhập hoặc mã khôi phục chưa đúng.")).toBeVisible();

  await page.getByLabel("Mã khôi phục").fill("abcde-fghjk-mnpqr-stvwx"); // case and dashes do not matter
  await page.getByLabel("Mật khẩu mới", { exact: true }).fill(NEW);
  await page.getByLabel("Nhập lại mật khẩu mới").fill(NEW);
  await page.getByRole("button", { name: "Đặt mật khẩu mới" }).click();
  await page.waitForURL((u) => u.pathname === "/vi/dang-nhap/ma-khoi-phuc");
  await expect(page.getByText("ZYXWV-TSRQP-NMKJH-GFEDC")).toBeVisible();
  await page.getByRole("button", { name: "Tôi đã lưu mã" }).click();
  await page.waitForURL((u) => u.pathname === "/vi/tai-khoan");

  await logOutAndLogIn(page, "quen.mk", NEW);
  await page.waitForURL((u) => u.pathname === "/vi/tai-khoan");
});

test("Quên mật khẩu with an email: the reset link sets a new password and logs in (the only email flow)", async ({ page }) => {
  const NEW = "đặt-lại-qua-thư-rồi";
  await page.goto("/vi/dang-nhap?tab=dang-ky&next=/vi/tai-khoan");
  await page.getByLabel("Tên đăng nhập").fill("co.email");
  await page.getByLabel("Mật khẩu", { exact: true }).fill(PW);
  await page.getByLabel("Nhập lại mật khẩu").fill(PW);
  await page.getByLabel("Email (không bắt buộc, để lấy lại mật khẩu)").fill("co.email@example.com");
  await page.getByRole("button", { name: "Tạo tài khoản" }).click();
  await page.waitForURL((u) => u.pathname === "/vi/dang-nhap/ma-khoi-phuc");
  await page.getByRole("button", { name: "Tôi đã lưu mã" }).click();
  await page.waitForURL((u) => u.pathname === "/vi/tai-khoan");
  await page.getByRole("button", { name: "Đăng xuất" }).click();
  await page.waitForURL((u) => u.pathname === "/vi");

  await page.goto("/vi/dang-nhap/khoi-phuc");
  await page.getByLabel("Tên đăng nhập hoặc email").fill("co.email@example.com");
  await page.getByRole("button", { name: "Gửi link đặt lại mật khẩu" }).click();
  await expect(page.getByText(/ta đã gửi link đặt lại mật khẩu/)).toBeVisible();
  const { token } = (await (await fetch(`${IDENTITY}/__last-reset-token`)).json()) as { token: string | null };
  expect(token).toBeTruthy();

  const res = await page.goto(`/vi/dang-nhap/dat-lai-mat-khau?token=${token}`);
  expect(res?.headers()["referrer-policy"]).toBe("no-referrer");
  await page.getByLabel("Mật khẩu mới", { exact: true }).fill(NEW);
  await page.getByLabel("Nhập lại mật khẩu mới").fill(NEW);
  await page.getByRole("button", { name: "Đặt mật khẩu mới" }).click();
  await page.waitForURL((u) => u.pathname === "/vi/tai-khoan");

  // The link is single use.
  await page.goto(`/vi/dang-nhap/dat-lai-mat-khau?token=${token}`);
  await page.getByLabel("Mật khẩu mới", { exact: true }).fill(NEW);
  await page.getByLabel("Nhập lại mật khẩu mới").fill(NEW);
  await page.getByRole("button", { name: "Đặt mật khẩu mới" }).click();
  await expect(page.getByText("Link đặt lại mật khẩu đã hết hạn hoặc đã dùng.", { exact: false })).toBeVisible();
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
