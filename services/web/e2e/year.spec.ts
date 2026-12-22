import { expect, test } from "@playwright/test";
import { castChart, READING, stub, stubCalls } from "./helpers";

test.beforeEach(async () => {
  await stub("/__reset");
});

// the service allows only this year and the next: from 2028 on, 2027 has no own-year view
test.skip(new Date().getFullYear() > 2027, "the 2027 own-year view ends with 2027");

test("an anonymous visitor sees the 12 signs, and the call to action leads to the form and back to 2027", async ({ page }) => {
  await page.goto("/vi/tu-vi-2027");
  await expect(page.getByRole("heading", { name: "Chọn tuổi của con" })).toBeVisible();
  await expect(page.locator(".zodiac-grid a")).toHaveCount(12);
  await expect(page.getByRole("heading", { name: /^Năm 2027/ })).toHaveCount(0);

  await page.getByRole("link", { name: /Lập lá số miễn phí để xem năm 2027/ }).click();
  await page.waitForURL((u) => u.pathname === "/vi" && u.searchParams.get("sau") === "tu-vi-2027");
  await page.getByLabel("Ngày", { exact: true }).fill("15011990");
  await page.getByLabel("Giờ", { exact: true }).fill("0830");
  await page.getByLabel("Nam", { exact: true }).check();
  await page.getByRole("checkbox", { name: /Ta được lưu ngày giờ sinh của con/ }).check();
  await page.getByRole("button", { name: /Xin Lão Thiên Cơ xem giúp/ }).click();
  await page.waitForURL((u) => u.pathname === "/vi/tu-vi-2027");
  await expect(page.getByRole("heading", { name: "Năm 2027 (Đinh Mùi) của con" })).toBeVisible();
});

test("a viewer with a saved chart sees their own 2027 in six areas and can ask more", async ({ page }) => {
  await castChart(page);
  await page.goto("/vi/tu-vi-2027");
  await expect(page.getByRole("heading", { name: "Năm 2027 (Đinh Mùi) của con" })).toBeVisible();
  await expect(page.locator(".year-own > .year-areas > .year-area")).toHaveCount(6);
  await expect(page.getByRole("heading", { name: "Thái Tuế năm Đinh Mùi" })).toBeVisible();
  await expect(page.getByRole("heading", { name: "Lưu Thái Tuế ở cung Tài Bạch" })).toBeVisible();
  await expect(page.getByRole("heading", { name: "Hạn theo tuổi năm Đinh Mùi" })).toBeVisible();
  await expect(page.getByRole("heading", { name: "Sao chiếu mệnh: Kế Đô" })).toBeVisible();
  await expect(page.getByText("Theo cách xem tuổi dân gian, không thuộc Tử Vi Đẩu Số.")).toBeVisible();
  await expect(page.getByRole("heading", { name: /Sự nghiệp: trắc trở/ })).toBeVisible();
  await expect(page.getByText("Vận năm của con ở mức bình, năm êm đềm.")).toBeVisible();
  await expect(page.locator(".zodiac-grid")).toHaveCount(0);
  await expect(page.getByRole("link", { name: "Hỏi thầy sâu hơn về năm 2027" })).toHaveAttribute(
    "href",
    "/vi/hoi?chu-de=VanNam&hoi=nam-2027",
  );
  expect(await stubCalls(READING)).toContain("GET /tuvi/year/2027");
});
