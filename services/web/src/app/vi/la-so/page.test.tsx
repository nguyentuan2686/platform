import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const m = vi.hoisted(() => ({
  redirect: vi.fn((url: string) => {
    throw new Error(`REDIRECT:${url}`);
  }),
  getViewer: vi.fn(),
  getProfile: vi.fn(),
  getShare: vi.fn(),
  getRelative: vi.fn(),
  listRelatives: vi.fn<(bearer: string) => Promise<unknown[]>>(async () => []),
  notFound: vi.fn(() => {
    throw new Error("NOT_FOUND");
  }),
}));
vi.mock("next/navigation", () => ({ redirect: (u: string) => m.redirect(u), notFound: () => m.notFound() }));
vi.mock("@platform/web-core/session", () => ({ getViewer: () => m.getViewer() }));
vi.mock("@/lib/identity", () => ({
  getProfile: (b: string) => m.getProfile(b),
  getShare: (b: string) => m.getShare(b),
  getRelative: (b: string, id: string) => m.getRelative(b, id),
  listRelatives: (b: string) => m.listRelatives(b),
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
    const { container } = render(await Page({}));
    expect(container.querySelector("h1")?.textContent).toBe("Lá số tử vi");
    expect(container.querySelector('a[href="/vi"]')?.textContent).toBe("Lập lá số");
    expect(m.redirect).not.toHaveBeenCalled();
    expect(m.getProfile).not.toHaveBeenCalled();
    expect(upstream.getChart).not.toHaveBeenCalled();
  });

  it("asks a viewer without a profile to make one, on its own page", async () => {
    m.getProfile.mockResolvedValue(null);
    const { container } = render(await Page({}));
    expect(container.querySelector("h1")?.textContent).toBe("Lá số tử vi");
    expect(m.getProfile).toHaveBeenCalledWith("tok");
    expect(upstream.getChart).not.toHaveBeenCalled();
  });

  it("fetches chart and reading from the profile's birth; today has its own page", async () => {
    await Page({});
    const birth = { ...PROFILE.birth, calendar: "VN" };
    expect(upstream.getChart).toHaveBeenCalledWith(birth);
    expect(upstream.getBasicReading).toHaveBeenCalledWith(birth);
    expect(upstream.getToday).not.toHaveBeenCalled();
  });

  it("keeps the board and offers a reload when reading-tuvi is slow or down", async () => {
    const { UpstreamError } = await import("@/lib/http");
    vi.mocked(upstream.getBasicReading).mockRejectedValueOnce(new UpstreamError());
    const { container } = render(await Page({}));
    expect(container.querySelectorAll(".split-left a.cell")).toHaveLength(12);
    expect(container.querySelector(".reading-wait")?.textContent).toContain("đang soạn lời luận");
    expect(container.querySelector(".reading")).toBeNull();
  });

  it("renders the board beside the reading, who it is for, and links to Hôm nay and Hỏi thầy", async () => {
    const { container } = render(await Page({}));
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
    const { getByRole } = render(await Page({}));
    expect(getByRole("link", { name: AD }).getAttribute("href")).toBe("/vi/mua");
  });

  it("is hidden for a viewer with an active pass, shown again once it ended", async () => {
    const future = new Date(Date.now() + 86400_000).toISOString();
    m.getViewer.mockResolvedValue(account({ kind: "YEAR", ends_at: future, questions_left: null }));
    const first = render(await Page({}));
    expect(first.queryByRole("link", { name: AD })).toBeNull();
    first.unmount();
    const past = new Date(Date.now() - 86400_000).toISOString();
    m.getViewer.mockResolvedValue(account({ kind: "MONTH", ends_at: past, questions_left: 0 }));
    const second = render(await Page({}));
    expect(second.getByRole("link", { name: AD })).toBeTruthy();
  });
});

describe("/vi/la-so?nguoi=<id> (a relative's chart)", () => {
  afterEach(cleanup);
  const ID = "0b6c6a52-3f0e-4a4b-9a55-2d1c1f0e9a11";
  const MOM = {
    id: ID,
    relation: "me",
    label: "Má Hai",
    birth: { birth: "1962-11-30T05:00", zone: "Asia/Ho_Chi_Minh", gender: "female" },
    calendar: "VN",
    locked: false,
  };
  const account = {
    kind: "account",
    accountId: "a",
    emailMasked: "",
    token: "tok",
    isAdmin: false,
    entitlements: { credits: 0, pass: null, features: [] },
  };
  const at = (nguoi?: string) => Page({ searchParams: Promise.resolve(nguoi === undefined ? {} : { nguoi }) });
  beforeEach(() => {
    cleanup();
    vi.clearAllMocks();
    m.getViewer.mockResolvedValue(account);
    m.getProfile.mockResolvedValue(PROFILE);
    m.getShare.mockResolvedValue(null);
    m.getRelative.mockResolvedValue(MOM);
    m.listRelatives.mockResolvedValue([MOM]);
  });

  it("reads the relative's birth from identity by id and charts it; no share panel, not editable", async () => {
    const { container, getByRole } = render(await at(ID));
    expect(m.getRelative).toHaveBeenCalledWith("tok", ID);
    const birth = { ...MOM.birth, calendar: "VN" };
    expect(upstream.getChart).toHaveBeenCalledWith(birth);
    expect(upstream.getBasicReading).toHaveBeenCalledWith(birth);
    expect(getByRole("heading", { level: 1 }).textContent).toBe("Lá số của Má Hai (Mẹ)");
    expect(container.querySelector(".subject-name")?.textContent).toContain("Má Hai");
    expect(container.querySelector(".subject")?.textContent).toContain("30/11/1962");
    expect(container.querySelector(".subject-edit")).toBeNull();
    expect(container.querySelector(".share-panel")).toBeNull();
    expect(m.getShare).not.toHaveBeenCalled();
    expect(getByRole("link", { name: "Hỏi thầy về lá số này" }).getAttribute("href")).toBe(`/vi/hoi?nguoi=${ID}`);
  });

  it("never links the owner's Vận hôm nay on a relative's chart (it would be the owner's day)", async () => {
    const { container } = render(await at(ID));
    const hrefs = Array.from(container.querySelectorAll("a")).map((a) => a.getAttribute("href"));
    expect(hrefs).not.toContain("/vi/hom-nay");
    expect(container.textContent).not.toContain("Xem vận hôm nay");
  });

  it("promotes the Gia đình pass (not the year pass) on a relative's chart, and hides it with the pass", async () => {
    const YEAR_AD = "Hỏi sâu hơn mỗi ngày với thẻ năm, hỏi không giới hạn.";
    const FAMILY_AD = "Hỏi thầy theo lá số riêng của Má Hai với gói Gia đình.";
    const first = render(await at(ID));
    expect(first.getByRole("link", { name: FAMILY_AD }).getAttribute("href")).toBe("/vi/mua#gia-dinh");
    expect(first.queryByRole("link", { name: YEAR_AD })).toBeNull();
    first.unmount();
    // a year pass does not pay for a relative: the family ad stays
    const future = new Date(Date.now() + 86400_000).toISOString();
    const yearPass = { kind: "YEAR", ends_at: future, questions_left: null };
    m.getViewer.mockResolvedValue({ ...account, entitlements: { credits: 0, pass: yearPass, features: ["daily_detail"] } });
    const second = render(await at(ID));
    expect(second.getByRole("link", { name: FAMILY_AD })).toBeTruthy();
    second.unmount();
    const familyPass = { kind: "FAMILY_YEAR", ends_at: future, questions_left: null };
    m.getViewer.mockResolvedValue({ ...account, entitlements: { credits: 0, pass: familyPass, features: ["daily_detail", "family"] } });
    const third = render(await at(ID));
    expect(third.queryByRole("link", { name: FAMILY_AD })).toBeNull();
    expect(third.queryByRole("link", { name: YEAR_AD })).toBeNull();
  });

  it("keeps the person in the reload link when the reading is late", async () => {
    const { UpstreamError } = await import("@/lib/http");
    vi.mocked(upstream.getBasicReading).mockRejectedValueOnce(new UpstreamError());
    const { getByRole } = render(await at(ID));
    expect(getByRole("link", { name: "Tải lại để đọc lời luận" }).getAttribute("href")).toBe(`/vi/la-so?nguoi=${ID}`);
  });

  it("works for an account without a chart of its own", async () => {
    m.getProfile.mockResolvedValue(null);
    const { getByRole } = render(await at(ID));
    expect(getByRole("heading", { level: 1 }).textContent).toBe("Lá số của Má Hai (Mẹ)");
  });

  it("offers 'Lá số của: Tôi / <tên> (<quan hệ>)', marking the one on screen", async () => {
    const { getByRole } = render(await at(ID));
    const nav = getByRole("navigation", { name: "Lá số của" });
    const self = nav.querySelector('a[href="/vi/la-so"]');
    const mom = nav.querySelector(`a[href="/vi/la-so?nguoi=${ID}"]`);
    expect(self?.textContent).toBe("Tôi");
    expect(mom?.textContent).toBe("Má Hai (Mẹ)");
    expect(mom?.getAttribute("aria-current")).toBe("page");
    expect(self?.getAttribute("aria-current")).toBeNull();
  });

  it("shows the picker on the owner's own chart too, with Tôi current", async () => {
    const { getByRole } = render(await at());
    expect(m.getRelative).not.toHaveBeenCalled();
    expect(getByRole("heading", { level: 1 }).textContent).toBe("Lá số tử vi");
    const self = getByRole("navigation", { name: "Lá số của" }).querySelector('a[href="/vi/la-so"]');
    expect(self?.getAttribute("aria-current")).toBe("page");
    expect(getByRole("link", { name: "Hỏi thầy về lá số này" }).getAttribute("href")).toBe("/vi/hoi");
  });

  it("has no picker without relatives, and a failed list (logged) only hides it", async () => {
    m.listRelatives.mockResolvedValue([]);
    const first = render(await at());
    expect(first.queryByRole("navigation", { name: "Lá số của" })).toBeNull();
    first.unmount();
    const { UpstreamError } = await import("@/lib/http");
    m.listRelatives.mockRejectedValue(new UpstreamError());
    const { queryByRole, getByRole } = render(await at(ID));
    expect(queryByRole("navigation", { name: "Lá số của" })).toBeNull();
    expect(getByRole("heading", { level: 1 }).textContent).toBe("Lá số của Má Hai (Mẹ)");
  });

  it("answers not found for an id that is not this account's, and charts nothing", async () => {
    m.getRelative.mockResolvedValue(null);
    await expect(at(ID)).rejects.toThrow("NOT_FOUND");
    expect(upstream.getChart).not.toHaveBeenCalled();
  });

  it("never looks relatives up for a guest: the guest's own chart, as before", async () => {
    m.getViewer.mockResolvedValue({ kind: "guest", guestId: "g", token: "tok" });
    const { getByRole, queryByRole } = render(await at(ID));
    expect(m.getRelative).not.toHaveBeenCalled();
    expect(m.listRelatives).not.toHaveBeenCalled();
    expect(getByRole("heading", { level: 1 }).textContent).toBe("Lá số tử vi");
    expect(queryByRole("navigation", { name: "Lá số của" })).toBeNull();
    expect(upstream.getChart).toHaveBeenCalledWith({ ...PROFILE.birth, calendar: "VN" });
  });
});
