import { describe, expect, it } from "vitest";
import { safeNext } from "./profile-form";

const ORIGIN = "http://localhost:3003";
const next = (raw: string) => safeNext("?" + new URLSearchParams({ next: raw }), ORIGIN);

describe("safeNext", () => {
  it("keeps a same-site path", () => {
    expect(next("/dang-tin/vat-nuoi?sua=x")).toBe("/dang-tin/vat-nuoi?sua=x");
    expect(safeNext("?next=%2Fdang-tin%2Fo-ghep", ORIGIN)).toBe("/dang-tin/o-ghep");
  });

  it("sends anything that could leave the site to the home page", () => {
    for (const raw of ["/\t/evil.com", "/\n/evil.com", "/\r/evil.com", "//evil.com", "/\\evil.com", "https://evil.com", "javascript:alert(1)", "evil.com", ""]) {
      expect(next(raw), JSON.stringify(raw)).toBe("/");
    }
    for (const raw of ["/.//evil.com", "/..//evil.com", "/./\\evil.com", "/a/..//evil.com"]) {
      expect(next(raw), JSON.stringify(raw)).toBe("/");
    }
    expect(next("/a/../dang-tin")).toBe("/dang-tin");
    expect(safeNext("?next=%2F%09%2Fevil.com", ORIGIN)).toBe("/");
    expect(safeNext("?next=%2F%0a%2Fevil.com", ORIGIN)).toBe("/");
  });

  it("does nothing without a next parameter", () => {
    expect(safeNext("", ORIGIN)).toBeUndefined();
  });
});
