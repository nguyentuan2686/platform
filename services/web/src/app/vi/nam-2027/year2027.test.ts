import { beforeEach, describe, expect, it, vi } from "vitest";

const m = vi.hoisted(() => ({
  redirect: vi.fn((url: string) => {
    throw new Error(`REDIRECT:${url}`);
  }),
  getViewer: vi.fn(),
  getProfile: vi.fn(),
}));
vi.mock("next/navigation", () => ({ redirect: (u: string) => m.redirect(u) }));
vi.mock("@platform/web-core/session", () => ({ getViewer: () => m.getViewer() }));
vi.mock("@/lib/identity", () => ({ getProfile: (t: string) => m.getProfile(t) }));

import Year2027 from "@/app/vi/nam-2027/page";
import { UpstreamError } from "@/lib/http";

beforeEach(() => vi.clearAllMocks());

describe("/vi/nam-2027", () => {
  it("takes a viewer with a saved chart straight to Hỏi thầy with Vận năm and the 2027 question", async () => {
    m.getViewer.mockResolvedValue({ kind: "guest", guestId: "g", token: "t" });
    m.getProfile.mockResolvedValue({ id: "p" });
    await expect(Year2027()).rejects.toThrow("REDIRECT:/vi/hoi?chu-de=VanNam&hoi=nam-2027");
  });

  it.each([
    ["anonymous", { kind: "anon" }, null],
    ["without a chart", { kind: "guest", guestId: "g", token: "t" }, null],
  ])("sends a viewer %s to the birth form, back to the 2027 page after it", async (_n, viewer, profile) => {
    m.getViewer.mockResolvedValue(viewer);
    m.getProfile.mockResolvedValue(profile);
    await expect(Year2027()).rejects.toThrow("REDIRECT:/vi?sau=tu-vi-2027");
  });

  it("falls back to the form when identity is down", async () => {
    m.getViewer.mockRejectedValue(new UpstreamError());
    await expect(Year2027()).rejects.toThrow("REDIRECT:/vi?sau=tu-vi-2027");
  });
});
