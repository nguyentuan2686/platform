import { describe, expect, it, vi } from "vitest";

const m = vi.hoisted(() => ({
  permanentRedirect: vi.fn((url: string) => {
    throw new Error(`PERMANENT:${url}`);
  }),
  redirect: vi.fn(),
}));
vi.mock("next/navigation", () => ({ permanentRedirect: m.permanentRedirect, redirect: m.redirect }));

import Root from "@/app/page";

describe("/", () => {
  it("redirects permanently (308) to /vi, never with a temporary 307", () => {
    expect(() => Root()).toThrow("PERMANENT:/vi");
    expect(m.permanentRedirect).toHaveBeenCalledWith("/vi");
    expect(m.redirect).not.toHaveBeenCalled();
  });
});
