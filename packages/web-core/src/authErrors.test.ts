import { afterEach, describe, expect, it, vi } from "vitest";
import { authFormError, str, throttledMessage, turnstileToken } from "./authErrors";
import { UpstreamError, UpstreamProblem, UpstreamThrottled, UpstreamValidation } from "./http";

afterEach(() => vi.restoreAllMocks());

describe("authFormError (the site's messages)", () => {
  it("maps field refusals to the site's field messages and never shows identity's own text", () => {
    expect(authFormError(new UpstreamValidation({ username: "bad", new_password: "weak" }), "p")).toEqual({
      errors: { username: "username rule", new_password: "password rule" },
    });
    expect(authFormError(new UpstreamValidation({}, "identity-svc", "challenge_failed"), "p")).toEqual({ alert: "challenge failed" });
  });

  it("maps a throttle, a 401, a taken name; logs and softens anything unexpected; rethrows a bug", () => {
    const write = vi.spyOn(process.stdout, "write").mockReturnValue(true);
    expect(authFormError(new UpstreamThrottled("login_throttled", 90), "p")).toEqual({ alert: "wait 2 min" });
    expect(throttledMessage()).toBe("wait a moment");
    expect(authFormError(new UpstreamProblem(401), "p")).toEqual({ alert: "wrong login" });
    expect(authFormError(new UpstreamProblem(401), "p", "custom")).toEqual({ alert: "custom" });
    expect(authFormError(new UpstreamProblem(409, "username_taken"), "p")).toEqual({ errors: { username: "username taken" } });
    expect(write).not.toHaveBeenCalled();
    expect(authFormError(new UpstreamProblem(403, "forbidden", "identity-svc"), "p")).toEqual({ alert: "try later" });
    expect(authFormError(new UpstreamValidation({ unknown: "x" }, "identity-svc"), "p")).toEqual({ alert: "try later" });
    expect(write).toHaveBeenCalledTimes(2);
    expect(authFormError(new UpstreamError(), "p")).toEqual({ alert: "try later" });
    expect(() => authFormError(new TypeError("bug"), "p")).toThrow(TypeError);
  });

  it("reads form fields and a bounded Turnstile token", () => {
    const fd = new FormData();
    fd.set("a", "x");
    fd.set("cf-turnstile-response", "tok");
    expect(str(fd, "a")).toBe("x");
    expect(str(fd, "missing")).toBe("");
    expect(turnstileToken(fd)).toBe("tok");
    fd.set("cf-turnstile-response", "x".repeat(3000));
    expect(turnstileToken(fd)).toBeUndefined();
  });
});
