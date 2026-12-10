import { describe, expect, it } from "vitest";
import { adClassOffenders } from "@platform/web-core/testing/cssClassPolicy";

/**
 * Hard check: no CSS class in src/** reads like an ad to a content blocker (the "Lập lá số miễn phí" button on
 * /vi/tu-vi-2027 was invisible to the owner's uBlock, 2026-12-09). The rule and its own tests live in
 * packages/web-core/src/testing/cssClassPolicy.ts, which also checks the core's sources.
 */
describe("CSS class names a content blocker would hide", () => {
  it("no class in src uses one", () => {
    expect(adClassOffenders(__dirname)).toEqual([]);
  });
});
