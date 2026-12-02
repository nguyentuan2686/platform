import { expect, test, type Page } from "@playwright/test";

const CHART_PATH = "/vi/la-so";

async function submit(page: Page) {
  if (new URL(page.url()).pathname !== "/vi") await page.goto("/vi");
  await page.getByLabel("Ngày", { exact: true }).fill("15011990");
  await page.getByLabel("Giờ", { exact: true }).fill("0830");
  await page.getByLabel("Nam", { exact: true }).check();
  await page.getByRole("checkbox", { name: /Ta được lưu ngày giờ sinh của con/ }).check();
  await page.getByRole("button", { name: /Xin Lão Thiên Cơ xem giúp/ }).click();
  await page.waitForURL((u) => u.pathname === CHART_PATH);
}

const stub = (path: "/__down" | "/__up" | "/__reset") => fetch(`http://127.0.0.1:18082${path}`, { method: "POST" });

test.beforeEach(async () => {
  await stub("/__reset");
});
test.afterEach(async () => {
  await stub("/__up");
});

test("submit with consent -> URL is exactly /vi/la-so, board has 12 palaces", async ({ page, baseURL }) => {
  await submit(page);
  const url = page.url();
  expect(url).toBe(`${baseURL}${CHART_PATH}`);
  expect(url).not.toMatch(/1990|0115|0830|08:30/);
  await expect(page.locator(".board a.cell")).toHaveCount(12);
});

test("submit without consent -> consent error, no session", async ({ page, context }) => {
  await page.goto("/vi");
  await page.getByLabel("Ngày", { exact: true }).fill("15011990");
  await page.getByLabel("Giờ", { exact: true }).fill("0830");
  await page.getByLabel("Nam", { exact: true }).check();
  await page.getByRole("button", { name: /Xin Lão Thiên Cơ xem giúp/ }).click();
  await expect(page.locator(".submit-why")).toContainText("đồng ý lưu ngày giờ sinh");
  expect((await context.cookies()).some((c) => c.name === "tv_sid")).toBe(false);
});

test("the reading shows at once with its seal; Tổng quan and Chi tiết are separate, without the chat greeting", async ({ page }) => {
  await submit(page);
  await expect(page.getByRole("img", { name: "Ấn son" })).toBeVisible();
  await expect(page.getByRole("button", { name: "Hiện hết" })).toHaveCount(0);
  await expect(page.locator("#tong-quan")).not.toContainText("Con đến rồi");
  await expect(page.locator(".topic-chip")).toHaveCount(0);
  await page.getByRole("button", { name: "Chi tiết từng cung" }).click();
  await expect(page.locator(".topic-chip")).toHaveCount(11);
});

test("Hôm nay has its own page with 4 areas", async ({ page }) => {
  await submit(page);
  await page.goto("/vi/hom-nay");
  await expect(page.locator(".today-areas li")).toHaveCount(4);
  await expect(page.getByRole("button", { name: "Chia sẻ vận hôm nay" })).toBeVisible();
});

test("the name stays in the browser; the form refills only from the saved chart, under a banner", async ({ page }) => {
  const posted: string[] = [];
  page.on("request", (r) => {
    if (r.method() === "POST") posted.push(`${r.url()} ${r.postData() ?? ""}`);
  });
  await page.goto("/vi");
  await page.getByLabel("Họ tên").fill("Nguyễn Văn An");
  await submit(page);
  const subject = page.locator(".subject");
  await expect(subject).toContainText("Nguyễn Văn An");
  await expect(subject).toContainText("15/01/1990");
  await expect(subject).toContainText("19/12/1989");
  await expect(subject).toContainText("Kỷ Tỵ");
  expect(page.url()).not.toContain("Nguy");
  expect(posted.join("\n")).not.toContain("Nguy");
  // Back on the form: the saved chart fills it, with a banner saying so; the name is not refilled.
  await page.goto("/vi");
  await expect(page.getByRole("note")).toContainText("Đây là lá số con đã lưu");
  await expect(page.getByLabel("Họ tên")).toHaveValue("");
  await expect(page.getByLabel("Ngày", { exact: true })).toHaveValue("15");
  await expect(page.getByLabel("Năm", { exact: true })).toHaveValue("1990");
  await page.getByRole("button", { name: "Lập lá số mới (để trống)" }).click();
  await expect(page.getByLabel("Ngày", { exact: true })).toHaveValue("");
  await expect(page.getByRole("note")).toHaveCount(0);
});

test("every page links to Hỏi thầy", async ({ page }) => {
  for (const path of ["/vi", "/vi/kien-thuc", "/vi/tu-vi-2027"]) {
    await page.goto(path);
    await expect(page.locator("header").getByRole("link", { name: /Hỏi thầy/ }).filter({ visible: true }).first()).toBeVisible();
  }
});

test("the saved chart survives a reload and is linked from /vi", async ({ page }) => {
  await submit(page);
  await page.goto("/vi");
  await page.getByRole("link", { name: "Xem lá số của con" }).click();
  await page.waitForURL((u) => u.pathname === CHART_PATH);
  await expect(page.locator(".board a.cell")).toHaveCount(12);
});

test("/vi/la-so without a session stays on its own page and asks for a chart", async ({ page }) => {
  await page.goto(CHART_PATH);
  await expect(page.getByRole("heading", { level: 1 })).toHaveText("Lá số tử vi");
  await expect(page.getByRole("link", { name: "Lập lá số" })).toHaveAttribute("href", "/vi");
  expect(new URL(page.url()).pathname).toBe(CHART_PATH);
});

test("session cookie is httpOnly", async ({ page, context }) => {
  await submit(page);
  const visible = await page.evaluate(() => document.cookie);
  expect(visible).not.toContain("tv_sid");
  const sid = (await context.cookies()).find((c) => c.name === "tv_sid");
  expect(sid).toBeDefined();
  expect(sid?.httpOnly).toBe(true);
  expect(sid?.sameSite).toBe("Lax");
  expect(sid?.path).toBe("/");
});

test("the top menu marks Lá số current on /vi/la-so", async ({ page }) => {
  await submit(page);
  await expect(page.getByRole("navigation", { name: "Mục chính" }).getByRole("link", { name: "Lá số", exact: true })).toHaveAttribute(
    "aria-current",
    "page",
  );
});

for (const path of ["/vi", CHART_PATH, "/vi/chinh-sach-rieng-tu"]) {
  test(`375px has no horizontal scroll on ${path}`, async ({ page }) => {
    await page.setViewportSize({ width: 375, height: 1500 });
    if (path === CHART_PATH) await submit(page);
    else await page.goto(path);
    await page.evaluate(() => document.fonts.ready);
    const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
    // Name the elements past the right edge, so a failure says what to fix.
    const culprits = await page.evaluate(() =>
      [...document.querySelectorAll("body *")]
        .filter((el) => el.getBoundingClientRect().right > window.innerWidth + 0.5)
        .slice(0, 8)
        .map((el) => `${el.tagName.toLowerCase()}.${[...el.classList].join(".")} right=${Math.round(el.getBoundingClientRect().right)}`),
    );
    expect(overflow, culprits.join("\n")).toBeLessThanOrEqual(0);
    await page.screenshot({ path: `e2e/out/${path.replaceAll("/", "_")}-375.png`, fullPage: false });
  });
}

test("upstream down -> themed page, no stack trace", async ({ page }) => {
  await submit(page);
  await stub("/__down");
  const res = await page.goto(page.url());
  console.log(`status during outage: ${res?.status()}`);
  await expect(page.getByText("Lão Thiên Cơ cần một lát")).toBeVisible();
  const body = await page.locator("body").innerText();
  expect(body).not.toMatch(/UpstreamError|at \w+ \(|node_modules|Error:/);
});

test("typing 15081994 digit by digit jumps dd -> mm -> yyyy and the form submits", async ({ page, baseURL }) => {
  await page.goto("/vi");
  await page.getByLabel("Ngày", { exact: true }).pressSequentially("15081994");
  await expect(page.getByLabel("Ngày", { exact: true })).toHaveValue("15");
  await expect(page.getByLabel("Tháng", { exact: true })).toHaveValue("08");
  await expect(page.getByLabel("Năm", { exact: true })).toHaveValue("1994");
  await expect(page.getByLabel("Năm", { exact: true })).toBeFocused();
  await page.getByLabel("Giờ", { exact: true }).pressSequentially("0830");
  await expect(page.getByLabel("Phút", { exact: true })).toHaveValue("30");
  await page.getByLabel("Nữ", { exact: true }).check();
  await page.getByRole("checkbox", { name: /Ta được lưu ngày giờ sinh của con/ }).check();
  await page.getByRole("button", { name: /Xin Lão Thiên Cơ xem giúp/ }).click();
  await page.waitForURL((u) => u.pathname === CHART_PATH);
  expect(page.url()).toBe(`${baseURL}${CHART_PATH}`);
  await expect(page.locator(".subject")).toContainText("15/08/1994");
});

test("submitting with fields missing says why next to the button", async ({ page }) => {
  await page.goto("/vi");
  await page.getByLabel("Ngày", { exact: true }).pressSequentially("15081994");
  await page.getByRole("button", { name: /Xin Lão Thiên Cơ xem giúp/ }).click();
  await expect(page.locator(".submit-why")).toContainText("Con còn thiếu");
  await expect(page.locator(".submit-why")).toContainText("giờ sinh");
  expect(new URL(page.url()).pathname).toBe("/vi");
});
