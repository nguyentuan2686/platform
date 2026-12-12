import { describe, expect, it } from "vitest";
import { silentCatchOffenders } from "@platform/web-core/testing/catchPolicy";

/**
 * Hard check for the CLAUDE.md rule "never an empty or log-less catch" (lesson
 * docs/lessons/2026-11-26-swallowed-upstream-errors.md), over this app's src/**. The rule and its own tests live in
 * packages/web-core/src/testing/catchPolicy.ts, which also checks the core's sources.
 */
describe("catch policy", () => {
  it("finds no silent catch in src/**", () => {
    expect(silentCatchOffenders(__dirname)).toEqual([]);
  });
});
