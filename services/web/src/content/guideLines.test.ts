import { describe, expect, it } from "vitest";
import { GUIDE_FIELDS, GUIDE_LINES, GUIDE_PAGES, pickLine } from "@/content/guideLines";

const PROMISE = /chắc chắn sẽ|đảm bảo|cam kết|sẽ giàu|sẽ gặp|trúng số|phát tài/i;

describe("guide lines", () => {
  it("has at least 2 lines for every form field and every page greeting", () => {
    for (const f of GUIDE_FIELDS) expect(GUIDE_LINES[`field.${f}`].length, f).toBeGreaterThanOrEqual(2);
    for (const p of GUIDE_PAGES) expect(GUIDE_LINES[`greet.${p}`].length, p).toBeGreaterThanOrEqual(2);
  });

  it("has no duplicate or empty lines and makes no promises", () => {
    for (const [ctx, lines] of Object.entries(GUIDE_LINES)) {
      expect(new Set(lines).size, ctx).toBe(lines.length);
      for (const l of lines) {
        expect(l.trim().length, ctx).toBeGreaterThan(10);
        expect(l, ctx).not.toMatch(PROMISE);
      }
    }
  });

  it("covers every data-guide field the forms use", async () => {
    const { readFileSync } = await import("node:fs");
    const src = ["src/components/BirthForm.tsx", "src/components/QaAsk.tsx"].map((f) => readFileSync(f, "utf8")).join("\n");
    const used = [...src.matchAll(/data-guide="([a-z]+)"/g)].map((m) => m[1]);
    expect(used.length).toBeGreaterThan(5);
    for (const u of used) expect(GUIDE_FIELDS as readonly string[]).toContain(u);
  });
});

describe("pickLine", () => {
  it("never returns the same line twice in a row when there are alternatives", () => {
    for (const lines of Object.values(GUIDE_LINES)) {
      let last: string | null = null;
      for (let i = 0; i < 200; i++) {
        const next = pickLine(lines, last);
        expect(next).not.toBe(last);
        expect(lines).toContain(next);
        last = next;
      }
    }
  });

  it("is not stuck: with a fixed random it still avoids the previous line", () => {
    const lines = ["a", "b", "c"];
    expect(pickLine(lines, "a", () => 0)).toBe("b");
    expect(pickLine(lines, "c", () => 0.99)).toBe("b");
  });

  it("repeats a lone line and handles an empty pool", () => {
    expect(pickLine(["only"], "only")).toBe("only");
    expect(pickLine([], null)).toBe("");
  });
});
