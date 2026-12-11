import { describe, expect, it } from "vitest";
import { safeNext } from "./profile-form";

describe("safeNext", () => {
  it("keeps a same-site path and drops anything that could leave the site", () => {
    expect(safeNext("?next=%2Fdang-tin%2Fo-ghep%3Fsua%3Dabc")).toBe("/dang-tin/o-ghep?sua=abc");
    expect(safeNext("?next=%2F%2Fevil.example")).toBeUndefined();
    expect(safeNext("?next=%2F%5Cevil.example")).toBeUndefined();
    expect(safeNext("?next=https%3A%2F%2Fevil.example")).toBeUndefined();
    expect(safeNext("")).toBeUndefined();
  });
});
