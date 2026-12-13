import { expect, test } from "@playwright/test";

test("desktop landing links to zodiac knowledge and mobile layout fits", async ({ page }) => {
  await page.goto("/");
  await expect(page).toHaveURL(/\/vi$/);
  await expect(page.getByRole("heading", { name: "Bản đồ sao của riêng bạn" })).toBeVisible();
  await expect(page.getByRole("img", { name: "Vòng bản đồ sao minh họa" })).toBeVisible();
  await page.getByRole("link", { name: "Khám phá 12 cung" }).click();
  await page.getByRole("link", { name: /Bạch Dương/ }).click();
  await expect(page.getByRole("heading", { name: "Mặt Trăng ở Bạch Dương" })).toBeVisible();
  await expect(page.getByRole("img", { name: "Chòm sao Bạch Dương" })).toBeVisible();
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto("/vi");
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(390);
  await page.getByRole("link", { name: "Lập bản đồ sao" }).click();
  await expect(page.getByLabel("Ngày sinh")).toBeVisible();
});

test("chart form and SSE render through BFF-shaped fixtures", async ({ page }) => {
  const missing = "Ta có dữ kiện của vị trí này, nhưng kho hiện chưa có đoạn luận tương ứng.";
  const reading = { sections: [
    { id: "opening", status: "available", text: "Lời mở đầu.", items: [{ key: "astro:frame=basic_opening", kind: "frame", text: "Lời mở đầu." }] },
    { id: "sun", status: "available", text: "Dữ kiện Mặt Trời.",
      items: [{ key: "astro:planet=Sun:sign=Pisces", kind: "planet-sign", body: "Sun", sign: "Pisces", text: "Dữ kiện Mặt Trời." }] },
    { id: "planets", status: "limited", text: missing, items: [] },
  ], notices: [], disclaimer: "Chỉ tham khảo." };
  let profile = false;
  const saves: unknown[] = [];
  await page.route("**/api/profile", async (route) => {
    if (route.request().method() === "GET" && !profile) { await route.fulfill({ status: 404, json: { reason: "no_profile" } }); return; }
    if (route.request().method() === "PUT") saves.push(route.request().postDataJSON());
    profile = true;
    await route.fulfill({ json: { id: "test", label: "Hồ sơ thử",
      birth: { birth: "1994-03-12T12:00", timeKnown: false, placeLabel: "Hà Nội", zone: "Asia/Ho_Chi_Minh", lat: 21, lon: 105 },
      houseSystem: "placidus", birthLocked: false } });
  });
  await page.route("**/api/places?*", (route) => route.fulfill({ json: [{ id:"1581130", name:"Hà Nội", country:"Việt Nam", region:"", zone:"Asia/Ho_Chi_Minh", lat:21, lon:105 }] }));
  await page.route("**/api/chart", (route) => route.fulfill({ json: { bodies:[{key:"Sun",lon:350,sign:"Pisces",deg:20,retrograde:false},{key:"Moon",lon:130,sign:"Leo",deg:10,retrograde:false}],timeKnown:false,moonSignUncertain:false,houseSystem:"placidus",aspects:[] } }));
  await page.route("**/api/readings/basic", (route) => route.fulfill({ json: reading }));
  await page.route("**/api/qa/readings", (route) => route.request().method() === "POST"
    ? route.fulfill({ contentType: "text/event-stream", body: 'event:meta\ndata: {}\n\nevent:delta\ndata: {"text":"Ta thấy Mặt Trời."}\n\nevent:done\ndata: {"disclaimer":"Chỉ tham khảo."}\n\n' })
    : route.fulfill({ json: { readings: [] } }));
  await page.route("**/api/qa/free-quota", (route) => route.fulfill({ json: { limit: 3, used: 0, remaining: 3 } }));
  await page.goto("/vi/ban-do-sao");
  await page.getByLabel("Tên hồ sơ").fill("Hồ sơ thử");
  // dd/mm/yyyy segments, not the browser's mm/dd/yyyy date input; an impossible day is refused before any request.
  await expect(page.getByLabel("Ngày sinh")).toBeVisible();
  await page.getByLabel("Ngày", { exact: true }).fill("31021994");
  await expect(page.getByLabel("Năm", { exact: true })).toHaveValue("1994");
  await page.getByRole("button", { name: "Lưu và lập bản đồ sao" }).click();
  await expect(page.getByRole("alert").filter({ hasText: "Ngày này không có trên lịch" })).toBeVisible();
  expect(saves).toHaveLength(0);
  await page.getByLabel("Ngày", { exact: true }).fill("12031994");
  await expect(page.getByLabel("Tháng", { exact: true })).toHaveValue("03");
  await page.getByLabel("Tôi không biết giờ sinh").check();
  await expect(page.getByLabel("Giờ", { exact: true })).toBeDisabled();
  await page.getByLabel("Nơi sinh").fill("ha noi");
  await page.getByRole("button", { name: /Hà Nội/ }).click();
  // The house system waits, collapsed, under the advanced options; the default stays Placidus.
  await expect(page.getByLabel("Hệ nhà")).toBeHidden();
  await page.getByText("Tùy chọn nâng cao").click();
  await expect(page.getByLabel("Hệ nhà")).toHaveValue("placidus");
  await page.getByRole("button", { name: "Lưu và lập bản đồ sao" }).click();
  await expect(page.getByRole("heading", { name: "Bản đồ sao của bạn" })).toBeVisible();
  expect(saves).toEqual([expect.objectContaining({ houseSystem: "placidus",
    birth: expect.objectContaining({ birth: "1994-03-12T12:00", timeKnown: false }) })]);
  await expect(page.getByText("Dữ kiện Mặt Trời.")).toBeVisible();
  // Bộ ba cards, then one titled passage per knowledge entry; a section without a passage is left out.
  await expect(page.getByRole("heading", { name: "Bộ ba" })).toBeVisible();
  await expect(page.locator(".placement").filter({ hasText: "Cung Mọc" })).toContainText("Cần giờ sinh");
  await expect(page.locator(".placement").filter({ hasText: "Mặt Trăng" })).toContainText("Sư Tử");
  await expect(page.getByRole("heading", { name: "Mặt Trời ở Song Ngư · 20°" })).toBeVisible();
  await expect(page.getByRole("img", { name: "Vòng bản đồ sao, có bảng dữ kiện bên dưới" })).toBeVisible();
  await expect(page.getByText(missing)).toHaveCount(0);
  await expect(page.getByRole("heading", { name: "Hành tinh", exact: true })).toHaveCount(0);
  await page.getByRole("navigation", { name: "Điều hướng chính" }).getByRole("link", { name: "Hỏi đáp" }).click();
  await page.getByLabel("Câu hỏi", { exact: true }).fill("Mặt Trời trong lá số nói gì?");
  await page.getByRole("button", { name: "Gửi câu hỏi" }).click();
  await expect(page.getByText("Ta thấy Mặt Trời.")).toBeVisible();
});

test("real local stack saves a profile and answers through the chart and reading services", async ({ page, baseURL }) => {
  test.skip(process.env.ASTRO_STACK !== "1", "Requires the local astrology service stack");
  const signup = await page.request.post("/api/auth/signup", {
    headers: { Origin: new URL(baseURL!).origin },
    data: {
      username: "webastro" + Date.now(),
      password: "local-ai-qa-fixture-password",
      turnstile_token: "XXXX.DUMMY.TOKEN.XXXX",
    },
  });
  expect(signup.status()).toBe(200);
  await page.goto("/vi/ban-do-sao");
  await page.getByLabel("Tên hồ sơ").fill("Hồ sơ kiểm thử");
  await page.getByLabel("Ngày", { exact: true }).fill("03041994");
  await page.getByLabel("Tôi không biết giờ sinh").check();
  await page.getByLabel("Nơi sinh").fill("ha noi");
  await page.getByRole("button", { name: /Hà Nội|Hanoi/i }).first().click();
  await page.getByRole("button", { name: "Lưu và lập bản đồ sao" }).click();
  await expect(page.getByRole("heading", { name: "Bản đồ sao của bạn" })).toBeVisible({ timeout: 30_000 });
  await expect(page.getByRole("heading", { name: "Luận cơ bản" })).toBeVisible();
  await page.goto("/vi/hom-nay");
  await expect(page.getByText(/Ta đếm nhà từ cung Mặt Trời/)).toBeVisible({ timeout: 25_000 });
  await page.goto("/vi/hoi-dap");
  await page.getByLabel("Loại câu hỏi").selectOption("PAID");
  await page.getByLabel("Câu hỏi", { exact: true }).fill("Mặt Trời trong bản đồ sao của tôi nói gì?");
  await page.getByRole("button", { name: "Gửi câu hỏi" }).click();
  await expect(page.getByText(/Mặt Trời nằm ở cung Bạch Dương/)).toBeVisible({ timeout: 30_000 });
});
test("HTTP responses expose public metadata and exclude the private UI from indexing", async ({ request }) => {
  const article = await request.get("/vi/kien-thuc/nha", { headers: { "User-Agent": "Twitterbot" } });
  expect(article.status()).toBe(200);
  const html = await article.text();
  expect(html).toMatch(/<link rel="canonical" href="[^"]*\/vi\/kien-thuc\/nha"/);
  expect(html).toContain('hrefLang="vi"');
  expect(html).toContain('property="og:image"');
  expect(html).toContain('"@type":"Article"');
  const privatePage = await request.get("/vi/tai-khoan", { headers: { "User-Agent": "Twitterbot" } });
  expect(await privatePage.text()).toMatch(/name="robots" content="noindex, nofollow"/);
  const disabledLocale = await request.get("/en");
  expect(disabledLocale.status()).toBe(process.env.ASTRO_MULTI_LOCALE === "1" ? 200 : 404);
});
test("place lookup folds accents and distinguishes duplicate city names", async ({ request }) => {
  const [unaccented, accented, duplicate] = await Promise.all([
    request.get("/api/places", { params: { q: "Ha Noi" } }),
    request.get("/api/places", { params: { q: "Hà Nội" } }),
    request.get("/api/places", { params: { q: "Springfield" } }),
  ]);
  for (const response of [unaccented, accented, duplicate]) expect(response.ok()).toBe(true);
  const results = await unaccented.json();
  expect(results[0]).toMatchObject({ id: "1581130", name: "Hà Nội", zone: "Asia/Bangkok" });
  expect(await accented.json()).toEqual(results);
  const springfields = await duplicate.json() as { region: string }[];
  expect(new Set(springfields.map(({ region }) => region)).size).toBeGreaterThan(1);
  expect(springfields.length).toBeLessThanOrEqual(10);
});

test("public share metadata matches the image and the visible knowledge trail", async ({ request }) => {
  const url = "/vi/kien-thuc/cau-hoi-thuong-gap";
  const response = await request.get(url, { headers: { "User-Agent": "Twitterbot" } });
  expect(response.status()).toBe(200);
  const html = await response.text();
  expect(html).toMatch(/name="twitter:card" content="summary_large_image"/);
  expect(html).toMatch(/property="og:image" content="[^"]+\/sao.png"/);
  expect(html).toContain('"@type":"BreadcrumbList"');
  expect(html).toContain('"@type":"FAQPage"');
  expect(html).toContain("Tôi cần chuẩn bị gì để lập bản đồ sao?");
  const image = await request.get("/sao.png");
  expect(image.ok()).toBe(true);
  expect(image.headers()["content-type"]).toContain("image/png");
  const bytes = await image.body();
  expect([bytes.readUInt32BE(16), bytes.readUInt32BE(20)]).toEqual([1200, 630]);
});

test("keyboard can skip navigation with reduced motion enabled", async ({ page }) => {
  await page.emulateMedia({ reducedMotion: "reduce" });
  await page.goto("/vi");
  await page.keyboard.press("Tab");
  const skip = page.getByRole("link", { name: "Đến nội dung chính" });
  await expect(skip).toBeFocused();
  await expect(skip).toBeInViewport();
  await page.keyboard.press("Enter");
  await expect(page).toHaveURL(/#main$/);
  await expect(page.getByRole("main")).toBeFocused();
});

test("locale selection is explicit, persists from the footer and preserves direct URLs", async ({ page, request, baseURL }) => {
  test.skip(process.env.ASTRO_MULTI_LOCALE !== "1", "Starts the web server with vi, en and zh-Hant enabled");
  const explicit = await request.get("/vi");
  expect(explicit.headers()["set-cookie"]).toBeUndefined();
  await page.goto("/vi");
  await page.getByRole("button", { name: "English" }).click();
  await expect(page).toHaveURL(/\/en$/);
  await expect(page.locator("html")).toHaveAttribute("lang", "en");
  await page.goto("/vi");
  await expect(page.locator("html")).toHaveAttribute("lang", "vi");
  await page.goto("/");
  await expect(page).toHaveURL(/\/en$/);

  const foreign = await request.post("/api/locale/en", { headers: { Origin: "https://example.test" } });
  expect(foreign.status()).toBe(403);
  const unsupported = await request.post("/api/locale/fr", { headers: { Origin: new URL(baseURL!).origin } });
  expect(unsupported.status()).toBe(404);
});

test("public homepage cache is independent of session cookies", async ({ request }) => {
  const warm = await request.get("/vi");
  expect(warm.ok()).toBe(true);
  const second = await request.get("/vi", { headers: { Cookie: "astro_sid=cache-fixture" } });
  expect(second.ok()).toBe(true);
  expect(second.headers()["set-cookie"]).toBeUndefined();
  if (!process.env.PLAYWRIGHT_BASE_URL || process.env.ASTRO_VERIFY_CACHE === "1") {
    expect(second.headers()["x-nextjs-cache"]).toBe("HIT");
    expect(second.headers()["cache-control"]).toContain("s-maxage=3600");
  }
  const account = await request.get("/vi/tai-khoan");
  expect(account.headers()["cache-control"]).toContain("private");
});
