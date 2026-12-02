import { describe, expect, it } from "vitest";
import { GET as live } from "@/app/health/live/route";
import { GET as ready } from "@/app/health/ready/route";

describe("health routes", () => {
  it.each([
    ["live", live],
    ["ready", ready],
  ])("%s returns 200 UP", async (_n, handler) => {
    const res = handler();
    expect(res.status).toBe(200);
    expect(await res.json()).toEqual({ status: "UP" });
  });
});

