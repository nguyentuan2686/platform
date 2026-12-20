import { describe, expect, it } from "vitest";
import { impliedGender, isRelation, MAX_RELATIVES, RELATION_LABEL, RELATIONS, relativeSummary } from "@/lib/relatives";

describe("relations", () => {
  it("lists the twelve relations in form order with their Vietnamese labels", () => {
    expect(RELATIONS.map((r) => RELATION_LABEL[r])).toEqual([
      "Con trai",
      "Con gái",
      "Vợ",
      "Chồng",
      "Bố",
      "Mẹ",
      "Anh trai",
      "Chị gái",
      "Em trai",
      "Em gái",
      "Cháu",
      "Khác",
    ]);
    expect(MAX_RELATIVES).toBe(2);
  });

  it("implies the gender of every relation except Cháu and Khác", () => {
    for (const r of ["con_trai", "chong", "bo", "anh", "em_trai"] as const) expect(impliedGender(r)).toBe("male");
    for (const r of ["con_gai", "vo", "me", "chi", "em_gai"] as const) expect(impliedGender(r)).toBe("female");
    expect(impliedGender("chau")).toBeNull();
    expect(impliedGender("khac")).toBeNull();
  });

  it("accepts only the known wire values", () => {
    expect(isRelation("em_gai")).toBe(true);
    expect(isRelation("ong")).toBe(false);
    expect(isRelation(undefined)).toBe(false);
  });

  it("summarises a saved birth as dd/mm/yyyy and HH:mm (solar)", () => {
    expect(relativeSummary({ birth: "2015-03-09T07:05", zone: "Asia/Ho_Chi_Minh", gender: "female" })).toEqual({
      date: "09/03/2015",
      time: "07:05",
    });
  });
});

describe("relativeName / readOnLine", () => {
  it("names a relative by Tên gọi and relation, and says whose chart an answer is read on", async () => {
    const { readOnLine, relativeName } = await import("@/lib/relatives");
    expect(relativeName({ label: "Má Hai", relation: "me" })).toBe("Má Hai (Mẹ)");
    expect(readOnLine({ label: "Bin", relation: "con_trai" })).toBe("Luận theo lá số của Bin (Con trai)");
  });
});
