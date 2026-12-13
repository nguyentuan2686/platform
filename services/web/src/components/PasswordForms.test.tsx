import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { renderToString } from "react-dom/server";

const actions = vi.hoisted(() => ({ signupAction: vi.fn(), passwordLoginAction: vi.fn() }));
vi.mock("@/app/vi/dang-nhap/passwordActions", () => actions);
vi.mock("@platform/web-core/ui/Turnstile", () => ({ Turnstile: () => null }));

import { PasswordLoginForm, SignupForm } from "./PasswordForms";

afterEach(() => {
  cleanup();
  actions.signupAction.mockReset();
  actions.passwordLoginAction.mockReset();
});

const USERNAME_HINT = "3–30 ký tự: chữ thường không dấu, số, dấu chấm, gạch ngang, gạch dưới.";

describe("PasswordForms (FB9)", () => {
  it("the server HTML has the submit disabled: nothing posts before the form is hydrated", () => {
    const signup = renderToString(<SignupForm next="/vi" siteKey="" withEmail={false} />);
    const login = renderToString(<PasswordLoginForm next="/vi" siteKey="" />);
    expect(signup).toMatch(/<button type="submit" class="btn" disabled="">Tạo tài khoản<\/button>/);
    expect(login).toMatch(/<button type="submit" class="btn" disabled="">Đăng nhập<\/button>/);
  });

  it("once hydrated the submit is enabled", () => {
    render(<SignupForm next="/vi" siteKey="" withEmail={false} />);
    expect((screen.getByRole("button", { name: "Tạo tài khoản" }) as HTMLButtonElement).disabled).toBe(false);
  });

  it("an error under a field replaces its hint, so the hint is shown once", async () => {
    actions.signupAction.mockResolvedValue({ username: "A", errors: { username: "Tên đăng nhập chưa hợp lệ. " + USERNAME_HINT } });
    render(<SignupForm next="/vi" siteKey="" withEmail={false} />);
    expect(screen.getAllByText(USERNAME_HINT)).toHaveLength(1);
    fireEvent.submit(screen.getByRole("button", { name: "Tạo tài khoản" }).closest("form") as HTMLFormElement);
    await waitFor(() => expect(screen.getByRole("alert").textContent).toContain("chưa hợp lệ"));
    expect(screen.queryByText(USERNAME_HINT)).toBeNull();
  });

  it("says it is working while the sign-up is pending", async () => {
    let finish: (v: unknown) => void = () => {};
    actions.signupAction.mockImplementation(() => new Promise((r) => (finish = r)));
    render(<SignupForm next="/vi" siteKey="" withEmail={false} />);
    fireEvent.submit(screen.getByRole("button", { name: "Tạo tài khoản" }).closest("form") as HTMLFormElement);
    await waitFor(() => expect(screen.getByRole("button", { name: "Đang tạo tài khoản…" })).toBeTruthy());
    expect((screen.getByRole("button", { name: "Đang tạo tài khoản…" }) as HTMLButtonElement).disabled).toBe(true);
    finish(null);
    await waitFor(() => expect(screen.getByRole("button", { name: "Tạo tài khoản" })).toBeTruthy());
  });
});
