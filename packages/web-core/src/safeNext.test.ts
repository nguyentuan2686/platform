import { describe, expect, it } from "vitest";
import { makeSafeNext, siteSafeNext } from "./safeNext";

const DEFAULT_NEXT = "/vi/la-so";
const safeNext = makeSafeNext("/vi", DEFAULT_NEXT);

describe("safeNext", () => {
  it.each(["/vi/mua", "/vi/hoi", "/vi", "/vi/", "/vi/tai-khoan", "/vi/la-so/"])("accepts %s", (p) => {
    expect(safeNext(p)).toBe(p);
  });

  it.each([
    "//evil.com",
    "https://x",
    "/vi/../admin",
    "/vi\\x",
    "/vi/mua?x=1",
    "/vi/mua#x",
    "/vi//evil.com",
    "/vietnam",
    "/VI/mua",
    "/admin",
    "",
    " /vi",
  ])("rejects %j", (p) => {
    expect(safeNext(p)).toBe("/vi/la-so");
  });

  it("rejects null and undefined", () => {
    expect(safeNext(null)).toBe(DEFAULT_NEXT);
    expect(safeNext(undefined)).toBe(DEFAULT_NEXT);
  });

  it("follows the configured site's routes", () => {
    expect(siteSafeNext("/vi/mua")).toBe("/vi/mua");
    expect(siteSafeNext("//evil.com")).toBe("/vi/la-so");
  });

  it("refuses a prefix that would make the check itself unsafe", () => {
    expect(() => makeSafeNext("/vi.*", "/vi")).toThrow(/bad nextPrefix/);
    expect(() => makeSafeNext("", "/vi")).toThrow(/bad nextPrefix/);
  });
});
