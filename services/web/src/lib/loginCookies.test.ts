import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

type SetCall = { name: string; value: string; opts: Record<string, unknown> };
const jar = vi.hoisted(() => ({ values: new Map<string, string>(), sets: [] as SetCall[], deletes: [] as unknown[] }));

vi.mock("next/headers", () => ({
  cookies: async () => ({
    get: (name: string) => (jar.values.has(name) ? { name, value: jar.values.get(name) } : undefined),
    set: (name: string, value: string, opts: Record<string, unknown>) => {
      jar.sets.push({ name, value, opts });
      jar.values.set(name, value);
    },
    delete: (arg: unknown) => {
      jar.deletes.push(arg);
      jar.values.delete(typeof arg === "string" ? arg : (arg as { name: string }).name);
    },
  }),
}));

import {
  bindLoginToSession,
  clearLoginBinding,
  peekLoginBinding,
  rememberNext,
  setOidcState,
  setPendingLogin,
  takeLoginBinding,
  takeNext,
  takeOidcState,
  takePendingLogin,
  clearShownRecoveryCode,
  readShownRecoveryCode,
  setShownRecoveryCode,
} from "@/lib/loginCookies";

beforeEach(() => {
  jar.values.clear();
  jar.sets.length = 0;
  jar.deletes.length = 0;
});
afterEach(() => {
  delete process.env.COOKIE_SECURE;
});

describe("tv_next", () => {
  it("stores only a safe path, HttpOnly, Lax, 15 minutes", async () => {
    await rememberNext("/vi/tai-khoan");
    expect(jar.sets[0]).toEqual({
      name: "tv_next",
      value: "/vi/tai-khoan",
      opts: { httpOnly: true, sameSite: "lax", path: "/", secure: false, maxAge: 900 },
    });
    await rememberNext("//evil.com");
    expect(jar.sets[1].value).toBe("/vi/la-so");
  });

  it("is Secure when COOKIE_SECURE=1", async () => {
    process.env.COOKIE_SECURE = "1";
    await rememberNext("/vi/mua");
    expect(jar.sets[0].opts.secure).toBe(true);
  });

  it("is taken once and re-validated", async () => {
    jar.values.set("tv_next", "/vi/mua");
    expect(await takeNext()).toBe("/vi/mua");
    expect(jar.values.has("tv_next")).toBe(false);
    expect(await takeNext()).toBe("/vi/la-so");
    jar.values.set("tv_next", "https://evil.com");
    expect(await takeNext()).toBe("/vi/la-so");
  });
});

describe("tv_oidc", () => {
  it("stores the state for 10 minutes on the callback path only", async () => {
    await setOidcState("st-1");
    expect(jar.sets[0]).toEqual({
      name: "tv_oidc",
      value: "st-1",
      opts: { httpOnly: true, sameSite: "lax", path: "/vi/dang-nhap/google", secure: false, maxAge: 600 },
    });
  });

  it("is taken once", async () => {
    expect(await takeOidcState()).toBeUndefined();
    jar.values.set("tv_oidc", "st-2");
    expect(await takeOidcState()).toBe("st-2");
    expect(jar.values.has("tv_oidc")).toBe(false);
    expect(jar.deletes[0]).toMatchObject({ name: "tv_oidc", path: "/vi/dang-nhap/google" });
  });
});

describe("login binding (tv_login)", () => {
  it("is HttpOnly, Lax, Path=/, 15 minutes, holding a random nonce and a session-bound tag", async () => {
    await bindLoginToSession("guest-token");
    const { name, value, opts } = jar.sets[0];
    expect(name).toBe("tv_login");
    expect(opts).toEqual({ httpOnly: true, sameSite: "lax", path: "/", secure: false, maxAge: 900 });
    expect(value).toMatch(/^[A-Za-z0-9_-]{43}\.[A-Za-z0-9_-]{43}$/);
    expect(value).not.toContain("guest-token");
    await bindLoginToSession("guest-token");
    expect(jar.sets[1].value).not.toBe(value); // a fresh nonce each time
  });

  it("is __Host-tv_login with Secure when COOKIE_SECURE=1", async () => {
    process.env.COOKIE_SECURE = "1";
    await bindLoginToSession("guest-token");
    expect(jar.sets[0].name).toBe("__Host-tv_login");
    expect(jar.sets[0].opts.secure).toBe(true);
    expect(await takeLoginBinding("guest-token")).toBe(true);
  });

  it("matches only the session it was bound to", async () => {
    await bindLoginToSession("guest-token");
    expect(await takeLoginBinding("guest-token")).toBe(true);
    await bindLoginToSession("guest-token");
    expect(await takeLoginBinding("other-session")).toBe(false);
    await bindLoginToSession("guest-token");
    expect(await takeLoginBinding(undefined)).toBe(false);
  });

  it("is single use", async () => {
    await bindLoginToSession("guest-token");
    expect(await takeLoginBinding("guest-token")).toBe(true);
    expect(jar.values.has("tv_login")).toBe(false);
    expect(await takeLoginBinding("guest-token")).toBe(false);
  });

  it("peek does not consume the binding; clear does", async () => {
    await bindLoginToSession("guest-token");
    expect(await peekLoginBinding("guest-token")).toBe(true);
    expect(await peekLoginBinding("guest-token")).toBe(true);
    expect(await peekLoginBinding("other-session")).toBe(false);
    expect(jar.values.has("tv_login")).toBe(true);
    await clearLoginBinding();
    expect(jar.values.has("tv_login")).toBe(false);
    expect(await peekLoginBinding("guest-token")).toBe(false);
    await clearLoginBinding(); // nothing to clear: no-op
    expect(jar.deletes).toHaveLength(1);
  });

  it("rejects a missing, malformed or forged cookie", async () => {
    expect(await takeLoginBinding("guest-token")).toBe(false);
    jar.values.set("tv_login", "no-dot");
    expect(await takeLoginBinding("guest-token")).toBe(false);
    jar.values.set("tv_login", `${"a".repeat(43)}.${"b".repeat(43)}`);
    expect(await takeLoginBinding("guest-token")).toBe(false);
    jar.values.set("tv_login", `${"a".repeat(43)}.short`);
    expect(await takeLoginBinding("guest-token")).toBe(false);
  });
});

describe("pending login (tv_pending)", () => {
  it("holds the session for 10 minutes, HttpOnly, and is taken once", async () => {
    await setPendingLogin("acc-session", "2099-01-01T00:00:00.000Z");
    expect(jar.sets[0].name).toBe("tv_pending");
    expect(jar.sets[0].opts).toEqual({ httpOnly: true, sameSite: "lax", path: "/", secure: false, maxAge: 600 });
    expect(await takePendingLogin()).toEqual({ token: "acc-session", expiresAt: "2099-01-01T00:00:00.000Z" });
    expect(await takePendingLogin()).toBeNull();
  });

  it("is __Host- prefixed in prod and ignores a malformed value", async () => {
    process.env.COOKIE_SECURE = "1";
    await setPendingLogin("acc-session", "2099-01-01T00:00:00.000Z");
    expect(jar.sets[0].name).toBe("__Host-tv_pending");
    jar.values.set("__Host-tv_pending", "garbage");
    expect(await takePendingLogin()).toBeNull();
  });
});

describe("tv_rc (the recovery code shown once)", () => {
  it("is stored for 10 minutes on the code page only, and only in the code's shape", async () => {
    await setShownRecoveryCode("ABCDE-FGHJK-MNPQR-STVWX");
    expect(jar.sets[0]).toEqual({
      name: "tv_rc",
      value: "ABCDE-FGHJK-MNPQR-STVWX",
      opts: { httpOnly: true, sameSite: "lax", path: "/vi/dang-nhap/ma-khoi-phuc", secure: false, maxAge: 600 },
    });
    await setShownRecoveryCode("<script>");
    expect(jar.sets).toHaveLength(1);
  });

  it("is read without clearing, then cleared by the acknowledgement", async () => {
    expect(await readShownRecoveryCode()).toBeUndefined();
    jar.values.set("tv_rc", "ABCDE-FGHJK-MNPQR-STVWX");
    expect(await readShownRecoveryCode()).toBe("ABCDE-FGHJK-MNPQR-STVWX");
    expect(jar.values.has("tv_rc")).toBe(true);
    await clearShownRecoveryCode();
    expect(jar.values.has("tv_rc")).toBe(false);
    expect(jar.deletes[0]).toMatchObject({ name: "tv_rc", path: "/vi/dang-nhap/ma-khoi-phuc" });
    jar.values.set("tv_rc", "garbage");
    expect(await readShownRecoveryCode()).toBeUndefined();
  });

  it("scopes the OIDC state cookie to another provider's callback when asked", async () => {
    await setOidcState("st-fb", "/vi/dang-nhap/facebook");
    expect(jar.sets[0].opts.path).toBe("/vi/dang-nhap/facebook");
    expect(await takeOidcState("/vi/dang-nhap/facebook")).toBe("st-fb");
    expect(jar.deletes[0]).toMatchObject({ path: "/vi/dang-nhap/facebook" });
  });
});
