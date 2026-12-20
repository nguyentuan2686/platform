import { expect, test, type Locator, type Page } from "@playwright/test";
import { castChart, IDENTITY, login, signUp, stub } from "./helpers";

test.beforeEach(async () => {
  await stub("/__reset");
});

const card = (page: Page, name: string) => page.getByRole("article", { name, exact: true });

/** Fills the open add/edit form `f`: relation, Tên gọi, dd/mm/yyyy and HH:mm typed as digits. */
async function fill(f: Locator, o: { relation: string; label: string; date: string; time: string }) {
  await f.getByLabel("Quan hệ").selectOption({ label: o.relation });
  await f.getByLabel("Tên gọi").fill(o.label);
  await f.getByLabel("Ngày", { exact: true }).fill(o.date);
  await f.getByLabel("Giờ", { exact: true }).fill(o.time);
}

test("add two relatives, edit and delete one, then a locked one keeps all but its Tên gọi", async ({ page }) => {
  await login(page, "/vi/tai-khoan");
  await expect(page.getByRole("heading", { name: "Người thân" })).toBeVisible();

  // 1. Mẹ: the relation fixes Nữ; a refused submit (no consent) keeps everything typed.
  await page.getByText("Thêm người thân").click();
  const add = page.locator(".relative-add form");
  await fill(add, { relation: "Mẹ", label: "Mẹ", date: "30111962", time: "0500" });
  await expect(add.getByLabel("Nữ", { exact: true })).toBeChecked();
  await expect(add.getByLabel("Nam", { exact: true })).toBeDisabled();
  await add.getByRole("button", { name: "Lưu người thân" }).click();
  await expect(add.getByRole("alert")).toContainText("đồng ý");
  await expect(add.getByLabel("Tên gọi")).toHaveValue("Mẹ");
  await expect(add.getByLabel("Năm", { exact: true })).toHaveValue("1962");
  await expect(add.getByLabel("Quan hệ")).toHaveValue("me");
  await add.getByRole("checkbox", { name: /lưu ngày giờ sinh của người thân/ }).check();
  await add.getByRole("button", { name: "Lưu người thân" }).click();
  const mom = card(page, "Mẹ");
  await expect(mom).toBeVisible();
  await expect(mom).toContainText("30/11/1962 lúc 05:00");
  const href = await mom.getByRole("link", { name: "Xem lá số của Mẹ", exact: true }).getAttribute("href");
  expect(href).toMatch(/^\/vi\/la-so\?nguoi=[0-9a-f-]{36}$/);
  expect(page.url()).not.toContain("1962"); // no birth data in a URL

  // 2. Cháu: the gender is the visitor's choice. Two relatives: no more "Thêm người thân".
  await page.getByText("Thêm người thân").click();
  const add2 = page.locator(".relative-add form");
  await fill(add2, { relation: "Cháu", label: "Bé Bin", date: "09032015", time: "0705" });
  await add2.getByLabel("Nam", { exact: true }).check();
  await add2.getByRole("checkbox", { name: /lưu ngày giờ sinh của người thân/ }).check();
  await add2.getByRole("button", { name: "Lưu người thân" }).click();
  await expect(card(page, "Bé Bin")).toBeVisible();
  await expect(page.getByText("Thêm người thân")).toHaveCount(0);

  // 3. Edit the unlocked one: the new Tên gọi shows on the card and stays in the field.
  const bin = card(page, "Bé Bin");
  await bin.getByText("Sửa thông tin").click();
  await bin.getByLabel("Tên gọi").fill("Bin");
  await bin.getByRole("button", { name: "Lưu thay đổi" }).click();
  const renamed = card(page, "Bin");
  await expect(renamed.getByRole("status")).toHaveText("Đã lưu Bin.");
  await expect(renamed.getByLabel("Tên gọi")).toHaveValue("Bin");
  await expect(renamed.getByLabel("Ngày", { exact: true })).toHaveValue("09");

  // 4. Delete it after the confirmation; a place opens again.
  await renamed.getByRole("button", { name: "Xóa Bin", exact: true }).click();
  await page.getByRole("dialog", { name: "Xóa Bin?" }).getByRole("button", { name: "Xóa hẳn" }).click();
  await expect(card(page, "Bin")).toHaveCount(0);
  await expect(page.getByText("Thêm người thân")).toBeVisible();

  // 5. After the first question about Mẹ (stub control): locked, only Tên gọi changes.
  expect((await fetch(`${IDENTITY}/__lock-relatives`, { method: "POST" })).status).toBe(204);
  await page.reload();
  await expect(mom).toContainText("Đã khóa sau câu hỏi đầu tiên");
  await expect(mom.getByRole("button", { name: /^Xóa/ })).toHaveCount(0);
  await expect(mom.getByText("Sửa thông tin")).toHaveCount(0);
  await expect(mom.getByLabel("Quan hệ")).toHaveCount(0);
  await mom.getByText("Đổi tên gọi").click();
  await mom.getByLabel("Tên gọi").fill("Má");
  await mom.getByRole("button", { name: "Lưu tên gọi" }).click();
  const ma = card(page, "Má");
  await expect(ma.getByRole("status")).toHaveText("Đã đổi tên gọi.");
  await expect(ma.getByLabel("Tên gọi")).toHaveValue("Má");
  await expect(ma).toContainText("30/11/1962 lúc 05:00");
});

test("a relative's chart: picked from the account page, named on the page, by id only; not another account's", async ({ page, browser }) => {
  await login(page, "/vi/tai-khoan");
  await page.getByText("Thêm người thân").click();
  const add = page.locator(".relative-add form");
  await fill(add, { relation: "Mẹ", label: "Má Hai", date: "30111962", time: "0500" });
  await add.getByRole("checkbox", { name: /lưu ngày giờ sinh của người thân/ }).check();
  await add.getByRole("button", { name: "Lưu người thân" }).click();
  await expect(card(page, "Má Hai")).toBeVisible();

  await card(page, "Má Hai").getByRole("link", { name: "Xem lá số của Má Hai", exact: true }).click();
  await page.waitForURL((u) => u.pathname === "/vi/la-so" && u.searchParams.has("nguoi"));
  const url = new URL(page.url());
  expect([...url.searchParams.keys()]).toEqual(["nguoi"]); // only the id, never birth data
  expect(url.search).not.toContain("1962");
  await expect(page.getByRole("heading", { level: 1 })).toHaveText("Lá số của Má Hai (Mẹ)");
  await expect(page.getByRole("region", { name: "Người xem" })).toContainText("30/11/1962");
  await expect(page.locator(".split-left a.cell")).toHaveCount(12);
  await expect(page.locator(".share-panel")).toHaveCount(0); // the public link is the owner's chart only
  const nguoi = url.searchParams.get("nguoi");
  await expect(page.getByRole("link", { name: "Hỏi thầy về lá số này" })).toHaveAttribute("href", `/vi/hoi?nguoi=${nguoi}`);

  // "Lá số của: Tôi / Má Hai (Mẹ)": back to the owner's own (this account has none yet).
  const picker = page.getByRole("navigation", { name: "Lá số của" });
  await expect(picker.getByRole("link", { name: "Má Hai (Mẹ)" })).toHaveAttribute("aria-current", "page");
  await picker.getByRole("link", { name: "Tôi", exact: true }).click();
  await page.waitForURL((u) => u.pathname === "/vi/la-so" && !u.searchParams.has("nguoi"));
  await expect(page.getByRole("heading", { level: 1 })).toHaveText("Lá số tử vi");

  // Another account opening this id gets the not-found page, never Má Hai's chart.
  const other = await browser.newContext({ baseURL: test.info().project.use.baseURL });
  const otherPage = await other.newPage();
  await signUp(otherPage, "/vi/tai-khoan", "binh.test");
  const res = await otherPage.goto(`/vi/la-so?nguoi=${nguoi}`);
  expect(res?.status()).toBe(404);
  await expect(otherPage.getByRole("heading", { level: 1 })).toHaveText("Ta không tìm thấy trang này.");
  await expect(otherPage.getByText("Má Hai")).toHaveCount(0);
  await other.close();
});

const AI = "Nội dung do AI biên soạn từ kho tư liệu.";

/** On /vi/hoi: a topic, the question, the consent once, then the button `button`. */
async function askOn(page: Page, question: string, button: string | RegExp) {
  await page.getByRole("radio", { name: /Gia đạo/ }).check();
  await page.getByLabel("Câu hỏi của con").fill(question);
  const consent = page.getByRole("checkbox", { name: /Con đồng ý gửi lá số ẩn danh/ });
  if (await consent.count()) await consent.check();
  await page.getByRole("button", { name: button, exact: typeof button === "string" }).click();
}

/** Buys "Gia đình năm" on /vi/mua and pays it with the simulated transfer. */
async function buyFamily(page: Page) {
  await page.goto("/vi/mua");
  await page.getByRole("radio", { name: /^Gia đình năm/ }).check();
  await page.getByLabel("Tôi đủ 18 tuổi").check();
  await page.getByRole("button", { name: "Thanh toán 699.000đ" }).click();
  await page.waitForURL((u) => u.pathname.startsWith("/vi/thanh-toan/"));
  await page.getByRole("button", { name: "Giả lập chuyển khoản (môi trường thử)" }).click();
  await expect(page.locator(".balance-chip")).toHaveText("Gia đình năm", { timeout: 10_000 });
}

test("ask about a relative: detected in the question, added from the ask page, then asked with the family pass", async ({ page }) => {
  await castChart(page);
  await login(page, "/vi/tai-khoan"); // the guest's chart follows into the account
  await page.getByText("Thêm người thân").click();
  const add = page.locator(".relative-add form");
  await fill(add, { relation: "Con trai", label: "Bin", date: "09032015", time: "0705" });
  await add.getByRole("checkbox", { name: /lưu ngày giờ sinh của người thân/ }).check();
  await add.getByRole("button", { name: "Lưu người thân" }).click();
  await expect(card(page, "Bin")).toBeVisible();

  // 1. "Tôi" asks with auto-detection: the son is named, no family pass → buy it, or ask on my own chart.
  await page.goto("/vi/hoi");
  const who = page.getByLabel("Hỏi cho");
  await expect(who).toHaveValue("");
  await askOn(page, "Con trai em năm nay học hành thế nào?", /^Hỏi miễn phí/);
  await expect(page.getByText("Muốn ta luận theo lá số riêng của Bin, con cần có gói Gia đình.", { exact: false })).toBeVisible();
  await expect(page.getByRole("link", { name: "Mua gói Gia đình" })).toHaveAttribute("href", "/vi/mua#gia-dinh");
  await page.getByRole("button", { name: "Hỏi theo lá số của tôi" }).click();
  await expect(page.getByText(AI)).toBeVisible({ timeout: 15_000 });
  await expect(page.getByText(/^Luận theo lá số của/)).toHaveCount(0); // the asker's own chart

  // 2. A relative not saved yet: "Thêm thông tin" opens the add form on that relation and comes back with the question.
  await page.getByRole("button", { name: "Hỏi câu khác" }).click();
  await askOn(page, "Vợ em năm nay sức khỏe ra sao?", /^Hỏi miễn phí/);
  await page.getByRole("link", { name: "Thêm thông tin" }).click();
  await page.waitForURL((u) => u.pathname === "/vi/tai-khoan" && u.searchParams.get("them") === "vo");
  const addWife = page.locator(".relative-add form");
  await expect(addWife.getByLabel("Quan hệ")).toHaveValue("vo");
  await addWife.getByLabel("Tên gọi").fill("Na");
  await addWife.getByLabel("Ngày", { exact: true }).fill("21071994");
  await addWife.getByLabel("Giờ", { exact: true }).fill("2210");
  await addWife.getByRole("checkbox", { name: /lưu ngày giờ sinh của người thân/ }).check();
  await addWife.getByRole("button", { name: "Lưu người thân" }).click();
  await page.waitForURL((u) => u.pathname === "/vi/hoi");
  await expect(page.getByLabel("Câu hỏi của con")).toHaveValue("Vợ em năm nay sức khỏe ra sao?");
  await expect(page.getByLabel("Hỏi cho").locator("option")).toHaveText(["Tôi", "Bin (Con trai)", "Na (Vợ)"]);

  // 3. Picking a relative without the pass: an invitation instead of any ask button.
  await page.getByLabel("Hỏi cho").selectOption({ label: "Bin (Con trai)" });
  await expect(page.getByText("Hỏi theo lá số riêng của Bin cần gói Gia đình")).toBeVisible();
  await expect(page.getByRole("button", { name: /^Hỏi miễn phí/ })).toHaveCount(0);
  // "Mua gói Gia đình" lands on the family packs, the first one chosen (never 5 lượt or the year pass).
  await page.locator(".qa-family").getByRole("link", { name: "Mua gói Gia đình" }).click();
  await page.waitForURL((u) => u.pathname === "/vi/mua" && u.hash === "#gia-dinh");
  await expect(page.getByRole("radio", { name: /^Gia đình tháng/ })).toBeChecked();
  await expect(page.getByRole("button", { name: "Thanh toán 89.000đ" })).toBeVisible();

  // 4. With Gia đình năm, from Bin's chart: asked PAID on his chart, said over the answer, in the history.
  await buyFamily(page);
  await page.goto(`/vi/la-so?nguoi=${await binId(page)}`);
  await expect(page.getByRole("link", { name: "Xem vận hôm nay" })).toHaveCount(0); // the owner's day, not Bin's
  await expect(page.getByRole("link", { name: /thẻ năm/ })).toHaveCount(0);
  await page.getByRole("link", { name: "Hỏi thầy về lá số này" }).click();
  await page.waitForURL((u) => u.pathname === "/vi/hoi" && u.searchParams.has("nguoi"));
  await expect(page.getByLabel("Hỏi cho")).toHaveValue(new URL(page.url()).searchParams.get("nguoi") ?? "");
  await askOn(page, "Năm nay cháu học hành thế nào?", "Dùng gói Gia đình");
  await expect(page.getByText(AI)).toBeVisible({ timeout: 15_000 });
  await expect(page.locator(".qa-thread .qa-read-on")).toHaveText("Luận theo lá số của Bin (Con trai)");
  await expect(page.getByLabel("Hỏi cho")).toHaveValue(new URL(page.url()).searchParams.get("nguoi") ?? ""); // still Bin

  await page.goto("/vi/lich-su");
  const row = page.locator(".history-row", { hasText: "Năm nay cháu học hành" });
  await expect(row).toContainText("Luận theo lá số của Bin (Con trai)");
  await row.click();
  await page.waitForURL((u) => u.pathname.startsWith("/vi/hoi/"));
  await expect(page.locator(".qa-read-on")).toHaveText("Luận theo lá số của Bin (Con trai)");
});

/** Bin's id, read from the account page's "Xem lá số" link (the only place it shows). */
async function binId(page: Page): Promise<string> {
  await page.goto("/vi/tai-khoan");
  const href = (await card(page, "Bin").getByRole("link", { name: "Xem lá số của Bin" }).getAttribute("href")) ?? "";
  return new URL(href, "http://x").searchParams.get("nguoi") ?? "";
}

test("M6: a guest whose question names a relative is asked to log in, never to add one", async ({ page }) => {
  await castChart(page);
  await page.goto("/vi/hoi");
  await expect(page.getByLabel("Hỏi cho")).toHaveCount(0);
  await askOn(page, "Mẹ em năm nay sức khỏe ra sao?", /^Hỏi miễn phí/);
  await expect(page.getByRole("link", { name: "Đăng nhập để lưu người thân" })).toHaveAttribute("href", "/vi/dang-nhap?next=/vi/hoi");
  await expect(page.getByRole("link", { name: "Thêm thông tin" })).toHaveCount(0);
  await expect(page.getByRole("button", { name: "Hỏi theo lá số của tôi" })).toBeVisible();
});
