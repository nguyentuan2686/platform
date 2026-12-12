import { describe, expect, it } from "vitest";
import { attributeRows, domainBySlug, domains, formatDate, pickProvince, provinceQuery, provinceText, sideLabel, type Dictionary } from "./posts";

const names = new Map([["phu-tho", "Phú Thọ"], ["vinh-phuc", "Vĩnh Phúc"], ["ha-noi", "Hà Nội"]]);
const dictionary: Dictionary = {
  item_categories: [{ code: "wallet", label: "Ví / bóp" }, { code: "doc.national_id", label: "Căn cước công dân / CMND" }],
  colors: [{ code: "color.black", label: "Đen" }],
  materials: [{ code: "material.leather", label: "Da" }],
  species: [{ code: "dog", label: "Chó", breeds: [{ code: "dog.corgi", label: "Corgi" }] }],
  purpose_topics: [{ code: "travel.trip", label: "Du lịch / chuyến đi", subtopics: [{ code: "travel.motorbike_tour", label: "Phượt xe máy" }] }],
};

describe("domains and sides", () => {
  it("maps the four slugs to their domains", () => {
    expect(domains.map((d) => [d.slug, d.domain])).toEqual([
      ["do-that-lac", "LOST_ITEM"], ["vat-nuoi", "PET"], ["cung-muc-dich", "PURPOSE"], ["o-ghep", "ROOMMATE"],
    ]);
    expect(domainBySlug("vat-nuoi")?.label).toBe("Vật nuôi");
    expect(domainBySlug("nope")).toBeUndefined();
  });

  it("labels the side badge per domain", () => {
    expect(sideLabel("LOST_ITEM", "LOST")).toBe("Mất");
    expect(sideLabel("LOST_ITEM", "FOUND")).toBe("Nhặt được");
    expect(sideLabel("PET", "FOUND")).toBe("Thấy");
    expect(sideLabel("PURPOSE", "SEEK")).toBe("Tìm");
  });
});

describe("province display", () => {
  it("shows the pre-merger name with its new province", () => {
    expect(provinceText({ province_new: "phu-tho", province_old: "vinh-phuc" }, names)).toBe("Vĩnh Phúc (nay thuộc Phú Thọ)");
  });
  it("shows the new name alone without an old code, or when both are the same", () => {
    expect(provinceText({ province_new: "phu-tho" }, names)).toBe("Phú Thọ");
    expect(provinceText({ province_new: "ha-noi", province_old: "ha-noi" }, names)).toBe("Hà Nội");
  });
  it("adds ward and landmarks, and falls back to the code for an unknown province", () => {
    expect(provinceText({ province_new: "x-y", ward: "Phường Láng", landmarks: ["đường Láng"] }, names)).toBe("Phường Láng, x-y · gần đường Láng");
  });
  it("finds a code's name through the catalog search", () => {
    expect(provinceQuery("vinh-phuc")).toBe("vinh phuc");
    const hits = [
      { code: "phu-tho", name: "Phú Thọ", old: false },
      { code: "vinh-phuc", name: "Vĩnh Phúc", new_code: "phu-tho", new_name: "Phú Thọ", old: true },
    ];
    expect(pickProvince("vinh-phuc", hits)).toBe("Vĩnh Phúc");
    expect(pickProvince("lai-chau", hits)).toBeUndefined();
  });
});

describe("attribute rows", () => {
  const show = (domain: Parameters<typeof attributeRows>[0], attributes: Record<string, unknown>) =>
    attributeRows(domain, attributes, dictionary, names).map((r) => `${r.label}: ${r.value}`);

  it("uses dictionary labels for a lost item and keeps free text", () => {
    expect(show("LOST_ITEM", { category: "wallet", color: "color.black", material: "material.leather", brand: "Gucci" }))
      .toEqual(["Loại đồ: Ví / bóp", "Màu: Đen", "Chất liệu: Da", "Hiệu: Gucci"]);
    expect(show("LOST_ITEM", { category: "unknown.code", color: "xanh lá" })).toEqual(["Loại đồ: unknown.code", "Màu: xanh lá"]);
  });

  it("labels species, breed and yes/no fields of a pet", () => {
    expect(show("PET", { species: "dog", breed: "dog.corgi", collar: true, pet_name: "Vàng", marks: "đốm trắng" }))
      .toEqual(["Loài: Chó", "Giống: Corgi", "Đặc điểm: đốm trắng", "Vòng cổ: Có", "Tên: Vàng"]);
  });

  it("labels topic, subtopic, gender, ages and budget of a purpose post", () => {
    expect(show("PURPOSE", { topic: "travel.trip", subtopic: "travel.motorbike_tour", people_needed: 3, want_gender: "FEMALE", age_min: 18, age_max: 30, budget_min: 1000000, budget_max: 2500000 }))
      .toEqual(["Chủ đề: Du lịch / chuyến đi", "Chủ đề con: Phượt xe máy", "Số người cần: 3", "Giới tính mong muốn: Nữ",
        "Độ tuổi: 18–30", "Ngân sách: 1.000.000 ₫ – 2.500.000 ₫"]);
  });

  it("labels a roommate post and skips zero budgets and unknown keys", () => {
    expect(show("ROOMMATE", { areas: ["Cầu Giấy", "Đống Đa"], want_gender: "ANY", budget_min: 0, budget_max: 3000000, move_in_date: "2027-01-05",
      has_room: false, hometown_province: "vinh-phuc", cleanliness: 4, schedule: "EARLY", smoking: "INTOLERANT", pets: "NO", added_later: "x" }))
      .toEqual(["Khu vực: Cầu Giấy, Đống Đa", "Giới tính mong muốn: Không yêu cầu", "Ngân sách: đến 3.000.000 ₫", "Ngày dọn vào: 05/01/2027",
        "Đã có phòng: Chưa", "Quê quán: Vĩnh Phúc", "Mức gọn gàng: 4/5", "Giờ giấc: Ngủ sớm, dậy sớm",
        "Hút thuốc: Không chấp nhận khói thuốc", "Vật nuôi: Không nuôi"]);
  });

  it("formats dates day/month/year", () => {
    expect(formatDate("2026-12-12")).toBe("12/12/2026");
    expect(formatDate("2027-01-11T03:00:00Z")).toBe("11/01/2027");
  });
});
