import { expect, test, type Page } from "@playwright/test";

const MAILPIT = "http://localhost:8025";
const AI = "Nội dung do AI biên soạn từ kho tư liệu.";
const QUESTION = "Năm nay công việc của tôi sẽ ra sao?";
const LOCK = "Mỗi tài khoản một lá số. Ngày giờ sinh đã khóa sau lượt hỏi đầu tiên.";

/** A test address only; unique per run so the newest Mailpit message for it is ours. */
const EMAIL = `e2e-${Date.now()}@example.com`;

/** Test credentials only; unique per run (the real identity-svc keeps accounts). */
const USER = `e2e.${Date.now()}`;
const PASSWORD = "một-câu-dễ-nhớ-dài";
const NEW_PASSWORD = "mật-khẩu-mới-đủ-dài";

/** Reads the newest link matching `pattern` from the Mailpit messages to EMAIL, waiting on the end state. */
async function mailLinkPath(pattern: RegExp): Promise<string> {
  let path = "";
  await expect
    .poll(
      async () => {
        const list = (await (await fetch(`${MAILPIT}/api/v1/messages`)).json()) as {
          messages: { ID: string; To: { Address: string }[] }[];
        };
        // Newest first (Mailpit's order): the first message to EMAIL with a matching link is ours.
        for (const msg of list.messages.filter((m) => m.To.some((t) => t.Address === EMAIL))) {
          const full = (await (await fetch(`${MAILPIT}/api/v1/message/${msg.ID}`)).json()) as { Text: string };
          path = pattern.exec(full.Text)?.[0] ?? "";
          if (path) return path;
        }
        return "";
      },
      { timeout: 30_000 },
    )
    .not.toBe("");
  return path;
}

/** Casts a chart as a guest. A fresh birth minute per run keeps the per-chart free quota unused. */
async function castFreshChart(page: Page) {
  const minute = String(Math.floor(Math.random() * 60)).padStart(2, "0");
  const hour = String(Math.floor(Math.random() * 24)).padStart(2, "0");
  const day = String(1 + Math.floor(Math.random() * 28)).padStart(2, "0");
  await page.goto("/vi");
  await page.getByLabel("Ngày sinh", { exact: true }).fill(`${day}/03/1988`);
  await page.getByLabel("Giờ sinh", { exact: true }).fill(`${hour}:${minute}`);
  await page.getByLabel("Nam", { exact: true }).check();
  await page.getByRole("checkbox", { name: /Ta được lưu ngày giờ sinh của con/ }).check();
  await page.getByRole("button", { name: /Xin Lão Thiên Cơ xem giúp/ }).click();
  await page.waitForURL((u) => u.pathname === "/vi/la-so");
  await expect(page.locator(".board a.cell")).toHaveCount(12);
}

async function ask(page: Page, kind: "free" | "paid") {
  await page.goto("/vi/hoi");
  await page.getByRole("radio", { name: /Sự nghiệp/ }).check();
  await page.getByLabel("Câu hỏi của con").fill(QUESTION);
  const consent = page.getByRole("checkbox", { name: /Con đồng ý gửi lá số ẩn danh/ });
  if (await consent.count()) await consent.check();
  await page.getByRole("button", { name: kind === "paid" ? "Dùng 1 lượt để hỏi" : /^Hỏi miễn phí/ }).click();
  await expect(page.getByText(AI)).toBeVisible({ timeout: 60_000 });
  await expect(page.getByRole("img", { name: "Ấn son" })).toBeVisible({ timeout: 60_000 });
}

test("guest chart + free question -> password sign-up merge -> buy 1 lượt -> paid answer -> lock line -> public share -> reset by mail", async ({
  page,
  browser,
}) => {
  await page.emulateMedia({ reducedMotion: "reduce" }); // the whole answer at once, no ink animation
  // 1-2. A guest casts a chart and asks one free question.
  await castFreshChart(page);
  await ask(page, "free");

  // 3. Password sign-up with the optional email (only for password reset); after it the free question is still in
  // the history (merge). The verification link arrives in Mailpit.
  await page.goto("/vi/dang-nhap?tab=dang-ky&next=/vi/lich-su");
  await page.getByLabel("Tên đăng nhập").fill(USER);
  await page.getByLabel("Mật khẩu", { exact: true }).fill(PASSWORD);
  await page.getByLabel("Nhập lại mật khẩu").fill(PASSWORD);
  await page.getByLabel("Email (không bắt buộc, để lấy lại mật khẩu)").fill(EMAIL);
  await page.getByRole("button", { name: "Tạo tài khoản" }).click();
  await page.waitForURL((u) => u.pathname === "/vi/dang-nhap/ma-khoi-phuc");
  await page.getByRole("button", { name: "Tôi đã lưu mã" }).click();
  await page.waitForURL((u) => u.pathname === "/vi/lich-su");
  await expect(page.locator(".history-row")).toHaveCount(1);
  await expect(page.locator(".history-row").first()).toContainText("Miễn phí");

  // 4. Buy CREDIT_1 and pay with the dev simulator: the balance goes from 1 to 2.
  await page.goto("/vi/mua");
  await expect(page.locator(".balance-chip")).toHaveText("Còn 1 lượt");
  await page.getByRole("radio", { name: /^1 lượt/ }).check();
  await page.getByLabel("Tôi đủ 18 tuổi").check();
  await page.getByRole("button", { name: "Thanh toán 29.000đ" }).click();
  await page.waitForURL((u) => u.pathname.startsWith("/vi/thanh-toan/"));
  await page.getByRole("button", { name: "Giả lập chuyển khoản (môi trường thử)" }).click();
  await expect(page.getByText("Đã nhận tiền. Lượt của con đã được cộng.")).toBeVisible({ timeout: 30_000 });
  await expect(page.locator(".balance-chip")).toHaveText("Còn 2 lượt", { timeout: 30_000 });

  // 5. A paid question is answered.
  await ask(page, "paid");

  // 6. The account page shows the lock line.
  await page.goto("/vi/tai-khoan");
  await expect(page.getByText(LOCK)).toBeVisible();

  // 7. Share: the public page opens for a visitor with no cookies.
  await page.goto("/vi/la-so");
  await page.getByRole("button", { name: "Tạo link công khai" }).click();
  const link = await page.getByLabel("Link công khai").inputValue();
  expect(link).toMatch(/\/vi\/chia-se\/[A-Za-z0-9_-]{22}$/);
  const visitor = await browser.newContext({ baseURL: "http://localhost:3001" });
  const vp = await visitor.newPage();
  const res = await vp.goto(new URL(link).pathname);
  expect(res?.status()).toBe(200);
  await expect(vp.locator(".board a.cell")).toHaveCount(12);
  expect((await visitor.cookies()).length).toBe(0);
  await visitor.close();

  // 8. The only email flow: verify the address, then "Quên mật khẩu" mails a reset link that sets a new password.
  await page.goto(await mailLinkPath(/\/vi\/tai-khoan\/xac-minh-email\?token=[A-Za-z0-9_-]+/));
  await page.getByRole("button", { name: "Xác minh email này" }).click();
  await expect(page.getByText("Email đã được xác minh.", { exact: false })).toBeVisible();
  await page.goto("/vi/tai-khoan");
  await page.getByRole("button", { name: "Đăng xuất" }).click();
  await page.waitForURL((u) => u.pathname === "/vi");
  await page.goto("/vi/dang-nhap/khoi-phuc");
  await page.getByLabel("Tên đăng nhập hoặc email").fill(USER);
  await page.getByRole("button", { name: "Gửi link đặt lại mật khẩu" }).click();
  await expect(page.getByText(/ta đã gửi link đặt lại mật khẩu/)).toBeVisible();
  await page.goto(await mailLinkPath(/\/vi\/dang-nhap\/dat-lai-mat-khau\?token=[A-Za-z0-9_-]+/));
  await page.getByLabel("Mật khẩu mới", { exact: true }).fill(NEW_PASSWORD);
  await page.getByLabel("Nhập lại mật khẩu mới").fill(NEW_PASSWORD);
  await page.getByRole("button", { name: "Đặt mật khẩu mới" }).click();
  await page.waitForURL((u) => u.pathname === "/vi/tai-khoan"); // the reset logs in
  await expect(page.locator(".balance-chip")).toHaveText("Còn 1 lượt");
});
