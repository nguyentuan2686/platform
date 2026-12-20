import { beforeEach, describe, expect, it, vi } from "vitest";

const m = vi.hoisted(() => ({
  getViewer: vi.fn(),
  getChart: vi.fn(),
  getRelative: vi.fn(),
  createRelative: vi.fn(),
  updateRelative: vi.fn(),
  deleteRelative: vi.fn(),
  revalidatePath: vi.fn(),
  logRefusalOrThrow: vi.fn(),
  redirect: vi.fn((url: string) => {
    throw new Error(`REDIRECT:${url}`);
  }),
}));

vi.mock("next/navigation", () => ({ redirect: (u: string) => m.redirect(u) }));
vi.mock("next/cache", () => ({ revalidatePath: (p: string) => m.revalidatePath(p) }));
vi.mock("@platform/web-core/session", () => ({ getViewer: () => m.getViewer(), clearSessionCookie: vi.fn() }));
vi.mock("@/lib/identity", () => ({
  getRelative: (b: string, id: string) => m.getRelative(b, id),
  createRelative: (b: string, r: unknown) => m.createRelative(b, r),
  updateRelative: (b: string, id: string, r: unknown) => m.updateRelative(b, id, r),
  deleteRelative: (b: string, id: string) => m.deleteRelative(b, id),
}));
vi.mock("@/lib/degrade", () => ({ logRefusalOrThrow: (e: unknown, p: string) => m.logRefusalOrThrow(e, p) }));
vi.mock("@/lib/upstream", async (orig) => ({ ...(await orig<object>()), getChart: (b: unknown) => m.getChart(b) }));

import { deleteRelativeAction, renameRelativeAction, saveRelativeAction } from "@/app/vi/tai-khoan/actions";
import { UpstreamError, UpstreamProblem, UpstreamValidation } from "@/lib/http";

const ID = "6f1c2d3e-4a5b-4c6d-8e9f-0a1b2c3d4e5f";
const ACCOUNT = { kind: "account", token: "acc-token", entitlements: { credits: 1, pass: null, features: [] } };

function form(o: Record<string, string>): FormData {
  const f = new FormData();
  for (const [k, v] of Object.entries(o)) f.set(k, v);
  return f;
}
const SON = { relation: "con_trai", label: "Bé Bin", cal: "solar", date: "09/03/2015", time: "07:05", gender: "male", zone: "Asia/Ho_Chi_Minh", consent: "1" };
const SAVED = {
  id: ID,
  relation: "con_trai",
  label: "Bé Bin",
  birth: { birth: "2015-03-09T07:05", zone: "Asia/Ho_Chi_Minh", gender: "male" },
  calendar: "VN",
  locked: true,
};

beforeEach(() => {
  for (const f of Object.values(m)) f.mockReset();
  m.redirect.mockImplementation((url: string) => {
    throw new Error(`REDIRECT:${url}`);
  });
  m.getViewer.mockResolvedValue(ACCOUNT);
  m.getChart.mockResolvedValue({});
  m.createRelative.mockResolvedValue({ ...SAVED, locked: false });
  m.updateRelative.mockResolvedValue(SAVED);
  m.deleteRelative.mockResolvedValue(undefined);
});

describe("saveRelativeAction", () => {
  it("creates a relative from the form (solar birth, VN calendar) and refreshes the account page", async () => {
    const s = await saveRelativeAction(null, form(SON));
    expect(m.createRelative).toHaveBeenCalledWith("acc-token", {
      relation: "con_trai",
      label: "Bé Bin",
      birth: { birth: "2015-03-09T07:05", zone: "Asia/Ho_Chi_Minh", gender: "male" },
      calendar: "VN",
    });
    expect(m.revalidatePath).toHaveBeenCalledWith("/vi/tai-khoan");
    expect(s?.done).toBe("Đã lưu Bé Bin.");
    expect(s?.values?.label).toBe("Bé Bin");
  });

  it("goes back to the question after adding a relative from it (next=/vi/hoi only, never elsewhere)", async () => {
    await expect(saveRelativeAction(null, form({ ...SON, next: "/vi/hoi" }))).rejects.toThrow("REDIRECT:/vi/hoi");
    expect(m.createRelative).toHaveBeenCalledTimes(1);
    for (const next of ["https://evil.example", "/vi/mua", "//evil.example/vi/hoi"]) {
      const s = await saveRelativeAction(null, form({ ...SON, next }));
      expect(s?.done).toBe("Đã lưu Bé Bin.");
    }
    // an edit stays on the account page
    expect((await saveRelativeAction(null, form({ ...SON, id: ID, next: "/vi/hoi" })))?.done).toBe("Đã lưu Bé Bin.");
    // a refused save stays on the form
    m.createRelative.mockRejectedValueOnce(new UpstreamProblem(409, "relatives_full"));
    expect((await saveRelativeAction(null, form({ ...SON, next: "/vi/hoi" })))?.alert).toContain("tối đa 2 người thân");
  });

  it("updates by id and keeps the relative's calendar", async () => {
    await saveRelativeAction(null, form({ ...SON, id: ID, calendar: "CN", label: "  Bin  " }));
    expect(m.updateRelative).toHaveBeenCalledWith("acc-token", ID, expect.objectContaining({ label: "Bin", calendar: "CN" }));
    expect(m.createRelative).not.toHaveBeenCalled();
  });

  it("refuses a missing relation, an empty or long label and a bad birth, keeping what was typed", async () => {
    const s = await saveRelativeAction(null, form({ ...SON, relation: "", label: "a".repeat(41), date: "31/02/2015" }));
    expect(Object.keys(s?.errors ?? {}).sort()).toEqual(["date", "label", "relation"]);
    expect(s?.values).toMatchObject({ label: "a".repeat(41), date: "31/02/2015", time: "07:05" });
    expect(m.createRelative).not.toHaveBeenCalled();
    const empty = await saveRelativeAction(null, form({ ...SON, label: "   " }));
    expect(empty?.errors?.label).toBeTruthy();
  });

  it("refuses a gender the relation contradicts before calling identity", async () => {
    const s = await saveRelativeAction(null, form({ ...SON, relation: "me", gender: "male" }));
    expect(s?.errors?.relation).toContain("Mẹ");
    expect(m.createRelative).not.toHaveBeenCalled();
  });

  it("maps identity's refusals to gentle messages", async () => {
    m.createRelative.mockRejectedValueOnce(new UpstreamProblem(409, "relatives_full"));
    expect((await saveRelativeAction(null, form(SON)))?.alert).toContain("tối đa 2 người thân");

    m.updateRelative.mockRejectedValueOnce(new UpstreamProblem(409, "profile_locked"));
    expect((await saveRelativeAction(null, form({ ...SON, id: ID })))?.errors?.date).toContain("đã khóa");

    m.updateRelative.mockRejectedValueOnce(new UpstreamProblem(409, "relative_locked"));
    expect((await saveRelativeAction(null, form({ ...SON, id: ID })))?.errors?.relation).toContain("đã khóa");

    m.createRelative.mockRejectedValueOnce(new UpstreamValidation({ relation: "relation_gender_mismatch" }));
    expect((await saveRelativeAction(null, form(SON)))?.errors?.relation).toBeTruthy();

    m.updateRelative.mockRejectedValueOnce(new UpstreamProblem(404, "not_found"));
    expect((await saveRelativeAction(null, form({ ...SON, id: ID })))?.alert).toContain("tải lại trang");
    expect(m.revalidatePath).not.toHaveBeenCalled();
  });

  it("shows a chart-svc refusal of the birth under the date", async () => {
    m.getChart.mockRejectedValueOnce(new UpstreamValidation({ birth: "gap" }));
    const s = await saveRelativeAction(null, form(SON));
    expect(s?.errors?.date).toBeTruthy();
    expect(m.createRelative).not.toHaveBeenCalled();
  });

  it("hands an outage to the shared handler and asks to try again", async () => {
    const down = new UpstreamError();
    m.createRelative.mockRejectedValueOnce(down);
    const s = await saveRelativeAction(null, form(SON));
    expect(m.logRefusalOrThrow).toHaveBeenCalledWith(down, "account-relative");
    expect(s?.alert).toContain("thử lại");
    expect(s?.values?.date).toBe("09/03/2015");
  });

  it("sends a guest to login", async () => {
    m.getViewer.mockResolvedValue({ kind: "guest", token: "g" });
    await expect(saveRelativeAction(null, form(SON))).rejects.toThrow("REDIRECT:/vi/dang-nhap?next=/vi/tai-khoan");
  });
});

describe("renameRelativeAction", () => {
  it("changes only the label of a (locked) relative", async () => {
    m.getRelative.mockResolvedValue(SAVED);
    const s = await renameRelativeAction(null, form({ id: ID, label: "Con Bin" }));
    expect(m.updateRelative).toHaveBeenCalledWith("acc-token", ID, {
      relation: "con_trai",
      label: "Con Bin",
      birth: SAVED.birth,
      calendar: "VN",
    });
    expect(s).toEqual({ done: "Đã đổi tên gọi.", values: { label: "Con Bin" } });
  });

  it("keeps a refused label and says when the relative is gone", async () => {
    const long = await renameRelativeAction(null, form({ id: ID, label: "b".repeat(41) }));
    expect(long?.errors?.label).toBeTruthy();
    expect(long?.values?.label).toBe("b".repeat(41));
    m.getRelative.mockResolvedValue(null);
    expect((await renameRelativeAction(null, form({ id: ID, label: "Bin" })))?.alert).toContain("tải lại trang");
    expect(m.updateRelative).not.toHaveBeenCalled();
  });
});

describe("deleteRelativeAction", () => {
  it("deletes only from the confirmation form", async () => {
    await expect(deleteRelativeAction(form({ id: ID }))).rejects.toThrow("REDIRECT:/vi/tai-khoan");
    expect(m.deleteRelative).not.toHaveBeenCalled();
    await expect(deleteRelativeAction(form({ id: ID, confirm: "1" }))).rejects.toThrow("REDIRECT:/vi/tai-khoan");
    expect(m.deleteRelative).toHaveBeenCalledWith("acc-token", ID);
  });

  it("says a locked relative cannot be deleted; an already deleted one is fine", async () => {
    m.deleteRelative.mockRejectedValueOnce(new UpstreamProblem(409, "relative_locked"));
    await expect(deleteRelativeAction(form({ id: ID, confirm: "1" }))).rejects.toThrow("REDIRECT:/vi/tai-khoan?loi=nguoi-than-khoa");
    m.deleteRelative.mockRejectedValueOnce(new UpstreamProblem(404, "not_found"));
    await expect(deleteRelativeAction(form({ id: ID, confirm: "1" }))).rejects.toThrow("REDIRECT:/vi/tai-khoan");
  });

  it("rethrows an outage", async () => {
    m.deleteRelative.mockRejectedValueOnce(new UpstreamError());
    await expect(deleteRelativeAction(form({ id: ID, confirm: "1" }))).rejects.toBeInstanceOf(UpstreamError);
  });
});
