import { expect, test, type Locator, type Page } from "@playwright/test";
import { IDENTITY, login, signUp, stub } from "./helpers";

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
