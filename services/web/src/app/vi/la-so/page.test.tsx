import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const m = vi.hoisted(() => ({
  redirect: vi.fn((url: string) => {
    throw new Error(`REDIRECT:${url}`);
  }),
  getViewer: vi.fn(),
  getProfile: vi.fn(),
  getShare: vi.fn(),
}));
vi.mock("next/navigation", () => ({ redirect: (u: string) => m.redirect(u) }));
vi.mock("@platform/web-core/session", () => ({ getViewer: () => m.getViewer() }));
vi.mock("@/lib/identity", () => ({
  getProfile: (b: string) => m.getProfile(b),
  getShare: (b: string) => m.getShare(b),
}));
vi.mock("@/app/vi/la-so/shareActions", () => ({ createShareAction: vi.fn(), deleteShareAction: vi.fn() }));
vi.mock("@/lib/upstream", () => ({
  getChart: vi.fn(async () => (await import("@/test/chart-fixture.json")).default),
  getBasicReading: vi.fn(async () => ({ sections: [{ id: "greeting", lines: ["Chào con"] }] })),
  getToday: vi.fn(async () => ({ lunar: "15/10", opening: "o", areas: [], closing: "c" })),
}));

import { cleanup, render } from "@testing-library/react";
import Page from "@/app/vi/la-so/page";
import * as upstream from "@/lib/upstream";

const PROFILE = {
  id: "p",
  label: "Lá số của tôi",
  birth: { birth: "1994-03-12T08:30", zone: "Asia/Ho_Chi_Minh", gender: "male" },
  calendar: "VN",
  locked: false,
};

describe("/vi/la-so", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    m.getViewer.mockResolvedValue({ kind: "guest", guestId: "g", token: "tok" });
    m.getShare.mockResolvedValue(null);
    m.getProfile.mockResolvedValue(PROFILE);
  });

  it("shows its own page asking for a chart to an anonymous viewer, and fetches nothing", async () => {
    m.getViewer.mockResolvedValue({ kind: "anon" });
    const { container } = render(await Page());
    expect(container.querySelector("h1")?.textContent).toBe("Lá số tử vi");
    expect(container.querySelector('a[href="/vi"]')?.textContent).toBe("Lập lá số");
    expect(m.redirect).not.toHaveBeenCalled();
    expect(m.getProfile).not.toHaveBeenCalled();
    expect(upstream.getChart).not.toHaveBeenCalled();
  });

  it("asks a viewer without a profile to make one, on its own page", async () => {
    m.getProfile.mockResolvedValue(null);
    const { container } = render(await Page());
    expect(container.querySelector("h1")?.textContent).toBe("Lá số tử vi");
    expect(m.getProfile).toHaveBeenCalledWith("tok");
    expect(upstream.getChart).not.toHaveBeenCalled();
  });

  it("fetches chart and reading from the profile's birth; today has its own page", async () => {
    await Page();
    const birth = { ...PROFILE.birth, calendar: "VN" };
    expect(upstream.getChart).toHaveBeenCalledWith(birth);
    expect(upstream.getBasicReading).toHaveBeenCalledWith(birth);
    expect(upstream.getToday).not.toHaveBeenCalled();
  });

  it("keeps the board and offers a reload when reading-tuvi is slow or down", async () => {
    const { UpstreamError } = await import("@/lib/http");
    vi.mocked(upstream.getBasicReading).mockRejectedValueOnce(new UpstreamError());
    const { container } = render(await Page());
    expect(container.querySelectorAll(".split-left a.cell")).toHaveLength(12);
    expect(container.querySelector(".reading-wait")?.textContent).toContain("đang soạn lời luận");
    expect(container.querySelector(".reading")).toBeNull();
  });

  it("renders the board beside the reading, who it is for, and links to Hôm nay and Hỏi thầy", async () => {
    const { container } = render(await Page());
    expect(container.querySelectorAll(".split-left a.cell")).toHaveLength(12);
    expect(container.querySelector(".split-right .reading")).not.toBeNull();
    expect(container.querySelector(".subject")?.textContent).toContain("12/03/1994");
    const hrefs = Array.from(container.querySelectorAll("a")).map((a) => a.getAttribute("href"));
    expect(hrefs).toContain("/vi/hom-nay");
    expect(hrefs).toContain("/vi/hoi");
  });
});

describe("/vi/la-so house ad", () => {
  afterEach(cleanup);
  const AD = "Hỏi sâu hơn mỗi ngày với thẻ năm, hỏi không giới hạn.";
  const account = (pass: unknown) => ({
    kind: "account",
    accountId: "a",
    emailMasked: "",
    token: "tok",
    isAdmin: false,
    entitlements: { credits: 1, pass, features: [] },
  });
  beforeEach(() => {
    cleanup(); // the suite above leaves its last render mounted
    vi.clearAllMocks();
    m.getProfile.mockResolvedValue(PROFILE);
  });

  it("links to /vi/mua under the today panel for a viewer without a pass", async () => {
    m.getViewer.mockResolvedValue(account(null));
    const { getByRole } = render(await Page());
    expect(getByRole("link", { name: AD }).getAttribute("href")).toBe("/vi/mua");
  });

  it("is hidden for a viewer with an active pass, shown again once it ended", async () => {
    const future = new Date(Date.now() + 86400_000).toISOString();
    m.getViewer.mockResolvedValue(account({ kind: "YEAR", ends_at: future, questions_left: null }));
    const first = render(await Page());
    expect(first.queryByRole("link", { name: AD })).toBeNull();
    first.unmount();
    const past = new Date(Date.now() - 86400_000).toISOString();
    m.getViewer.mockResolvedValue(account({ kind: "MONTH", ends_at: past, questions_left: 0 }));
    const second = render(await Page());
    expect(second.getByRole("link", { name: AD })).toBeTruthy();
  });
});
