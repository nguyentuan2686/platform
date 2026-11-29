import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const m = vi.hoisted(() => ({ setSessionCookie: vi.fn(), mergeGuest: vi.fn() }));
vi.mock("server-only", () => ({}));
vi.mock("@/lib/session", () => ({ setSessionCookie: (t: string, e: string) => m.setSessionCookie(t, e) }));
vi.mock("@/lib/qa", () => ({ mergeGuest: (g: string, a: string) => m.mergeGuest(g, a) }));

import { completeLogin } from "@/lib/login";
import { UpstreamError, UpstreamProblem } from "@/lib/http";

const LOGIN = { session_token: "acc-session", account_id: "acc-1", expires_at: "2099-01-01T00:00:00.000Z", created: false };
const GUEST = { token: "guest-token", guestId: "guest-1" };

let out: ReturnType<typeof vi.spyOn>;
const logged = () => out.mock.calls.map((c: unknown[]) => String(c[0])).join("");
beforeEach(() => {
  m.setSessionCookie.mockReset();
  m.mergeGuest.mockReset();
  m.mergeGuest.mockResolvedValue({ moved: 1 });
  out = vi.spyOn(process.stdout, "write").mockReturnValue(true);
});
afterEach(() => out.mockRestore());

/** Every login path (password, recovery code, reset link, Google, Facebook) ends here. */
describe("completeLogin", () => {
  it("replaces the cookie with the account session, then moves the guest's questions", async () => {
    await completeLogin(LOGIN, GUEST);
    expect(m.setSessionCookie).toHaveBeenCalledWith("acc-session", LOGIN.expires_at);
    expect(m.mergeGuest).toHaveBeenCalledWith("guest-1", "acc-1");
  });

  it("merges nothing without a guest of this browser", async () => {
    await completeLogin(LOGIN, null);
    expect(m.setSessionCookie).toHaveBeenCalled();
    expect(m.mergeGuest).not.toHaveBeenCalled();
  });

  it("still logs in when the merge fails, logging the ids, upstream and status only", async () => {
    m.mergeGuest.mockRejectedValue(new UpstreamError());
    await completeLogin(LOGIN, GUEST);
    expect(m.setSessionCookie).toHaveBeenCalled();
    const line = out.mock.calls.map((c: unknown[]) => String(c[0])).find((s: string) => s.includes("qa merge failed"));
    expect(JSON.parse(line as string)).toMatchObject({
      guest_id: "guest-1",
      account_id: "acc-1",
      upstream: "reading-tuvi",
      status: "unavailable",
    });
    expect(logged()).not.toMatch(/acc-session|guest-token/);

    m.mergeGuest.mockRejectedValue(new UpstreamProblem(409, undefined, "reading-tuvi"));
    await completeLogin(LOGIN, GUEST);
    expect(logged()).toContain('"status":"409"');
  });

  it("a bug in the merge is not swallowed as a warning", async () => {
    m.mergeGuest.mockRejectedValue(new TypeError("boom"));
    await expect(completeLogin(LOGIN, GUEST)).rejects.toThrow("boom");
    expect(logged()).not.toContain("qa merge failed");
  });
});
