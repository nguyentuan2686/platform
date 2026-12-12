import { expect, test, type Page } from "@playwright/test";
import { signUp, stub } from "./helpers";

test.beforeEach(async () => {
  await stub("/__reset");
});

/** Boxes of the visible header items that overlap one another (brand, name, chip, ask link). */
async function overlaps(page: Page): Promise<string[]> {
  return page.evaluate(() => {
    const items = [...document.querySelectorAll<HTMLElement>(".site-header .brand, .header-name, .balance-chip, .ask-link")]
      .map((e) => ({ name: e.className, r: e.getBoundingClientRect() }))
      .filter((b) => b.r.width > 0 && b.r.height > 0);
    const out: string[] = [];
    for (let i = 0; i < items.length; i++)
      for (let j = i + 1; j < items.length; j++) {
        const a = items[i].r;
        const b = items[j].r;
        if (a.left < b.right - 1 && b.left < a.right - 1 && a.top < b.bottom - 1 && b.top < a.bottom - 1)
          out.push(`${items[i].name} / ${items[j].name}`);
      }
    return out;
  });
}

for (const width of [320, 360, 390]) {
  test(`signed-in header items do not overlap at ${width} px, admin and regular`, async ({ browser }) => {
    for (const user of ["admin.test", undefined]) {
      const ctx = await browser.newContext({ viewport: { width, height: 800 } });
      const page = await ctx.newPage();
      await signUp(page, undefined, user);
      await page.goto("/vi");
      await expect(page.locator(".balance-chip")).toBeVisible();
      expect(await overlaps(page)).toEqual([]);
      const overflow = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
      expect(overflow).toBeLessThanOrEqual(0);
      await ctx.close();
    }
  });
}
