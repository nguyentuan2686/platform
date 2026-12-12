import { describe, expect, it } from "vitest";
import {
  addDays, categoryGroups, emptyValues, errorKey, fieldMessage, fromPost, imageProblem, isDocument, toBody, todayVN, validate,
} from "./model";
import type { PostView } from "@/lib/posts";

const dictionary = {
  item_categories: [
    { code: "doc.national_id", label: "Căn cước công dân / CMND", group: "DOCUMENT", synonyms: ["cccd"] },
    { code: "wallet", label: "Ví / bóp", group: "WALLET_BAG", synonyms: ["bóp"] },
  ],
  species: [{ code: "dog", label: "Chó", breeds: [{ code: "dog.corgi", label: "Corgi" }] }],
  purpose_topics: [{ code: "travel.trip", label: "Du lịch / chuyến đi", kind: "TRAVEL", subtopics: [] }],
};
const today = "2026-12-12";

describe("validate", () => {
  it("step 1 of each domain lists its required fields in Vietnamese", () => {
    expect(validate("LOST_ITEM", emptyValues("LOST_ITEM"), { step: 1, today })).toEqual({
      side: "Chọn loại tin.", category: "Chọn loại đồ.", province: "Chọn tỉnh/thành.", eventDate: "Chọn ngày.",
    });
    expect(Object.keys(validate("PET", emptyValues("PET"), { step: 1, today }))).toEqual(["side", "species", "province", "eventDate"]);
    expect(validate("PURPOSE", emptyValues("PURPOSE"), { step: 1, today })).toEqual({
      topic: "Chọn chủ đề.", province: "Chọn tỉnh/thành.", dateFrom: "Chọn ngày bắt đầu.", dateTo: "Chọn ngày kết thúc.",
    });
    expect(validate("ROOMMATE", emptyValues("ROOMMATE"), { step: 1, today })).toEqual({
      province: "Chọn tỉnh/thành.", areas: "Nhập ít nhất một khu vực, hoặc dùng vị trí hiện tại.",
      wantGender: "Chọn giới tính mong muốn.", budgetMax: "Nhập ngân sách tối đa.", moveInDate: "Chọn ngày dọn vào.",
    });
  });

  it("mirrors the server's date and range rules", () => {
    const lost = { ...emptyValues("LOST_ITEM"), side: "LOST", category: "wallet", provinceNew: "ha-noi" };
    expect(validate("LOST_ITEM", { ...lost, eventDate: addDays(today, 1) }, { step: 1, today }).eventDate).toBe("Ngày không được ở tương lai.");
    expect(validate("LOST_ITEM", { ...lost, eventDate: "2025-12-01" }, { step: 1, today }).eventDate).toBe("Chỉ đăng tin trong vòng 1 năm.");
    const trip = { ...emptyValues("PURPOSE"), topic: "travel.trip", provinceNew: "ha-noi", dateFrom: "2026-12-20", dateTo: "2026-12-19" };
    expect(validate("PURPOSE", trip, { step: 1, today }).dateTo).toBe("Ngày kết thúc phải sau ngày bắt đầu.");
    expect(validate("PURPOSE", { ...trip, ageMin: "30", ageMax: "20", peopleNeeded: "51" }, { step: 2, today })).toMatchObject({
      ageMax: "Phải từ mức tối thiểu trở lên.", peopleNeeded: "Từ 1 đến 50 người.",
    });
    const room = { ...emptyValues("ROOMMATE"), provinceNew: "ha-noi", lat: "21.03", lng: "105.8", wantGender: "ANY", budgetMax: "3000000", moveInDate: today };
    expect(validate("ROOMMATE", room, { step: 1, today })).toEqual({ radiusKm: "Nhập bán kính 1–20 km." });
    expect(validate("LOST_ITEM", { ...lost, eventDate: today, title: "x".repeat(121) }, { step: 2, today }).title).toBe("Tối đa 120 ký tự.");
  });

  it("checks the document number only for a document category", () => {
    const doc = { ...emptyValues("LOST_ITEM"), side: "FOUND", category: "doc.national_id", provinceNew: "ha-noi", eventDate: today };
    expect(validate("LOST_ITEM", { ...doc, docHolder: "Nguyễn Văn A" }, { step: 2, today, document: true }).docNumber)
      .toBe("Nhập số giấy tờ khi đã nhập họ tên.");
    expect(validate("LOST_ITEM", { ...doc, docNumber: "--- ..." }, { step: 2, today, document: true }).docNumber)
      .toBe("Số giấy tờ cần có chữ hoặc số.");
    expect(validate("LOST_ITEM", { ...doc, docNumber: "001092001234" }, { step: 2, today, document: true })).toEqual({});
  });
});

describe("toBody", () => {
  it("builds the find-svc request; an old province sends province_new and province_old", () => {
    const values = {
      ...emptyValues("LOST_ITEM"), side: "FOUND", category: "doc.national_id", provinceNew: "phu-tho", provinceOld: "vinh-phuc",
      eventDate: "2026-12-10", title: " CCCD ", ward: "Phường Vĩnh Yên", landmarks: ["chợ", " "], docNumber: "001 092", docHolder: "",
    };
    expect(toBody("LOST_ITEM", values, { document: true })).toEqual({
      domain: "LOST_ITEM", side: "FOUND", title: "CCCD",
      location: { province_new: "phu-tho", province_old: "vinh-phuc", ward: "Phường Vĩnh Yên", landmarks: ["chợ"] },
      event_date: "2026-12-10", attributes: { category: "doc.national_id" }, doc_number: "001 092",
    });
    expect(toBody("LOST_ITEM", { ...values, category: "wallet" }, { document: false })).not.toHaveProperty("doc_number");
  });

  it("Bỏ qua (skipOptional) keeps only the step-1 fields", () => {
    const values = {
      ...emptyValues("PET"), side: "LOST", species: "dog", breed: "dog.corgi", provinceNew: "ha-noi", eventDate: "2026-12-10",
      title: "Lạc corgi", lat: "21.03", lng: "105.8", collar: "yes" as const,
    };
    expect(toBody("PET", values, { skipOptional: true })).toEqual({
      domain: "PET", side: "LOST", location: { province_new: "ha-noi", landmarks: [], lat: 21.03, lng: 105.8 },
      event_date: "2026-12-10", attributes: { species: "dog" },
    });
    expect(toBody("PET", values).attributes).toEqual({ species: "dog", breed: "dog.corgi", collar: true });
  });

  it("purpose and roommate attributes, SEEK side, numbers and areas", () => {
    const purpose = { ...emptyValues("PURPOSE"), topic: "travel.trip", provinceNew: "ha-noi", dateFrom: "2026-12-20", dateTo: "2026-12-22", peopleNeeded: "3", wantGender: "ANY" };
    expect(toBody("PURPOSE", purpose)).toMatchObject({
      side: "SEEK", date_from: "2026-12-20", date_to: "2026-12-22", attributes: { topic: "travel.trip", people_needed: 3, want_gender: "ANY" },
    });
    const room = { ...emptyValues("ROOMMATE"), provinceNew: "ha-noi", areas: "Cầu Giấy, Đống Đa ,", wantGender: "FEMALE", budgetMax: "3000000", moveInDate: "2026-12-20", hasRoom: true, hometown: "vinh-phuc" };
    expect(toBody("ROOMMATE", room).attributes).toEqual({
      areas: ["Cầu Giấy", "Đống Đa"], want_gender: "FEMALE", budget_max: 3000000, move_in_date: "2026-12-20", has_room: true, hometown_province: "vinh-phuc",
    });
  });
});

describe("fromPost", () => {
  it("fills the form from a stored post; doc fields stay empty", () => {
    const post = {
      id: "x", domain: "ROOMMATE", side: "SEEK", title: "Tìm phòng", location: { province_new: "phu-tho", province_old: "vinh-phuc", landmarks: ["chợ"] },
      status: "OPEN", expires_at: "", created_at: "", images: [], mine: true,
      attributes: { areas: ["Cầu Giấy"], want_gender: "ANY", budget_min: 0, budget_max: 3000000, move_in_date: "2026-12-20", has_room: false, cleanliness: 4 },
    } as unknown as PostView;
    expect(fromPost(post)).toMatchObject({
      side: "SEEK", title: "Tìm phòng", provinceNew: "phu-tho", provinceOld: "vinh-phuc", landmarks: ["chợ"],
      areas: "Cầu Giấy", wantGender: "ANY", budgetMin: "", budgetMax: "3000000", moveInDate: "2026-12-20", hasRoom: false, cleanliness: "4", docNumber: "",
    });
  });
});

describe("server errors and dictionary", () => {
  it("maps find-svc fields to form fields and reasons to Vietnamese", () => {
    expect(errorKey("attributes.breed")).toBe("breed");
    expect(errorKey("location.province_old")).toBe("province");
    expect(errorKey("attributes.hometown_province")).toBe("hometown");
    expect(errorKey("doc_number")).toBe("docNumber");
    expect(errorKey("attributes")).toBe("form");
    expect(fieldMessage("breed", "unknown_breed")).toBe("Giống này không thuộc loài đã chọn.");
    expect(fieldMessage("docNumber", "doc_number_not_allowed")).toBe("Chỉ nhập số giấy tờ khi loại đồ là giấy tờ.");
    expect(fieldMessage("landmarks", "too_many")).toBe("Tối đa 5 địa điểm.");
  });

  it("groups item categories, filters by label or synonym and knows documents", () => {
    expect(categoryGroups(dictionary, "").map((g) => g.label)).toEqual(["Giấy tờ", "Ví / túi"]);
    expect(categoryGroups(dictionary, "cccd").flatMap((g) => g.items.map((i) => i.code))).toEqual(["doc.national_id"]);
    expect(isDocument(dictionary, "doc.national_id")).toBe(true);
    expect(isDocument(dictionary, "wallet")).toBe(false);
  });

  it("checks images before upload and knows today's date in Vietnam", () => {
    expect(imageProblem({ size: 11 * 1024 * 1024, type: "image/jpeg" })).toBe("Ảnh quá lớn (tối đa 10 MB).");
    expect(imageProblem({ size: 100, type: "image/gif" })).toBe("Chỉ nhận ảnh JPEG, PNG hoặc WebP.");
    expect(imageProblem({ size: 100, type: "image/webp" })).toBeUndefined();
    expect(todayVN(Date.parse("2026-12-11T18:00:00Z"))).toBe("2026-12-12");
  });
});
