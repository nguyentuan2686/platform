import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";

const m = vi.hoisted(() => ({ displayNameAction: vi.fn() }));
vi.mock("@/app/vi/tai-khoan/actions", () => ({
  addCredentialAction: vi.fn(),
  changeEmailAction: vi.fn(),
  changePasswordAction: vi.fn(),
  regenerateCodeAction: vi.fn(),
  displayNameAction: (...a: unknown[]) => m.displayNameAction(...a),
}));

import { DisplayNameForm } from "./AccountSecurity";

afterEach(() => {
  cleanup();
  m.displayNameAction.mockReset();
});

function save(value: string) {
  fireEvent.change(screen.getByLabelText("Họ tên"), { target: { value } });
  fireEvent.submit(screen.getByRole("button", { name: "Lưu họ tên" }).closest("form")!);
}

describe("DisplayNameForm", () => {
  it("keeps the saved name in the field after the form resets (no reload needed)", async () => {
    m.displayNameAction.mockResolvedValue({ done: "Đã lưu họ tên.", value: "Nguyễn An" });
    render(<DisplayNameForm current="" />);

    save("  Nguyễn   An ");

    await waitFor(() => expect(document.body.textContent).toContain("Đã lưu họ tên."));
    expect((screen.getByLabelText("Họ tên") as HTMLInputElement).value).toBe("Nguyễn An");
  });

  it("keeps what was typed when the name is refused, and an empty field after clearing", async () => {
    m.displayNameAction.mockResolvedValueOnce({ errors: { display_name: "Họ tên tối đa 60 ký tự." }, value: "a".repeat(61) });
    render(<DisplayNameForm current="Cũ" />);

    save("a".repeat(61));
    await waitFor(() => expect(screen.getByRole("alert").textContent).toContain("tối đa 60"));
    expect((screen.getByLabelText("Họ tên") as HTMLInputElement).value).toBe("a".repeat(61));

    m.displayNameAction.mockResolvedValueOnce({ done: "Đã xóa họ tên.", value: "" });
    save("");
    await waitFor(() => expect(document.body.textContent).toContain("Đã xóa họ tên."));
    expect((screen.getByLabelText("Họ tên") as HTMLInputElement).value).toBe("");
  });
});
