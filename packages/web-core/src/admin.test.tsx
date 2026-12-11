import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const m = vi.hoisted(() => ({
  getViewer: vi.fn(),
  notFound: vi.fn(() => {
    throw new Error("NOT_FOUND");
  }),
}));
vi.mock("next/navigation", () => ({ notFound: () => m.notFound(), usePathname: () => "/admin" }));
vi.mock("./session", () => ({ getViewer: () => m.getViewer() }));

import { requireAdmin } from "./admin";
import { AdminShell } from "./ui/AdminShell";

const account = (isAdmin: boolean) => ({ kind: "account", accountId: "acc-1", isAdmin, token: "t" });

beforeEach(() => {
  process.env.ADMIN_API_TOKEN = "local-test-admin";
  m.getViewer.mockReset();
});
afterEach(() => {
  cleanup();
  delete process.env.ADMIN_API_TOKEN;
});

describe("requireAdmin", () => {
  it("lets an admin account through", async () => {
    m.getViewer.mockResolvedValue(account(true));
    expect(await requireAdmin()).toEqual({ accountId: "acc-1" });
  });

  it("answers 404 to a non-admin, a guest, and to everyone without an admin token", async () => {
    m.getViewer.mockResolvedValue(account(false));
    await expect(requireAdmin()).rejects.toThrow("NOT_FOUND");
    m.getViewer.mockResolvedValue({ kind: "guest", guestId: "g", token: "t" });
    await expect(requireAdmin()).rejects.toThrow("NOT_FOUND");
    m.getViewer.mockResolvedValue(account(true));
    delete process.env.ADMIN_API_TOKEN;
    await expect(requireAdmin()).rejects.toThrow("NOT_FOUND");
  });
});

describe("AdminShell", () => {
  const sections = [
    { key: "payments", label: "Payments", href: "/admin" },
    { key: "qa", label: "Q&A", href: "/admin/qa" },
  ];

  it("shows the current section as text and the others as links, then the title", () => {
    render(
      <AdminShell sections={sections} current="qa" label="Admin sections" title="Q&A review">
        <p>body</p>
      </AdminShell>,
    );
    expect(screen.getByRole("navigation", { name: "Admin sections" })).toBeTruthy();
    expect(screen.getByRole("link", { name: "Payments" }).getAttribute("href")).toBe("/admin");
    expect(screen.queryByRole("link", { name: "Q&A" })).toBeNull();
    expect(screen.getByText("Q&A").closest("[aria-current]")?.getAttribute("aria-current")).toBe("page");
    expect(screen.getByRole("heading", { level: 1, name: "Q&A review" })).toBeTruthy();
    expect(screen.getByText("body")).toBeTruthy();
  });

  it("adds extra links after the tabs and omits the title when none is given", () => {
    render(<AdminShell sections={sections.slice(0, 1)} extra={[{ label: "‹ Back", href: "/admin/qa" }]} />);
    expect(screen.getAllByRole("link").map((a) => a.textContent)).toEqual(["Payments", "‹ Back"]);
    expect(screen.queryByRole("heading")).toBeNull();
  });
});
