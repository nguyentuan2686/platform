import { expect, test } from "@playwright/test";
import { castChart, stub } from "./helpers";

test.beforeEach(async () => {
  await stub("/__reset");
});

test("pages send the security headers and run without a CSP violation", async ({ page }) => {
  test.setTimeout(90_000);
  const violations: string[] = [];
  page.on("console", (m) => {
    if (/Content Security Policy/i.test(m.text())) violations.push(m.text());
  });

  const res = await page.goto("/vi");
  const headers = res!.headers();
  expect(headers["content-security-policy"]).toContain("frame-ancestors 'none'");
  expect(headers["x-frame-options"]).toBe("DENY");
  expect(headers["x-content-type-options"]).toBe("nosniff");
  expect(headers["strict-transport-security"]).toBe("max-age=31536000");

  // The interactive pages: casting a chart (client JS + API calls), then the chart, Q&A and login pages.
  await castChart(page);
  for (const path of ["/vi/la-so", "/vi/hoi", "/vi/hom-nay", "/vi/dang-nhap"]) {
    await page.goto(path);
    await expect(page.getByRole("heading", { level: 1 })).toBeVisible();
  }
  expect(violations).toEqual([]);
});
