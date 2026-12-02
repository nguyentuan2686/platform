import { describe, expect, it } from "vitest";
import { clearSubject, draftFromProfile, draftMatches, loadSubject, saveSubject, subjectSummary, SUBJECT_KEY, type SubjectDraft } from "@/lib/subject";

function memory(): Storage {
  const m = new Map<string, string>();
  return {
    get length() {
      return m.size;
    },
    clear: () => m.clear(),
    getItem: (k) => m.get(k) ?? null,
    key: (i) => [...m.keys()][i] ?? null,
    removeItem: (k) => void m.delete(k),
    setItem: (k, v) => void m.set(k, v),
  };
}
const broken = {
  getItem: () => {
    throw new Error("SecurityError");
  },
  setItem: () => {
    throw new Error("QuotaExceeded");
  },
  removeItem: () => {
    throw new Error("SecurityError");
  },
} as unknown as Storage;

const DRAFT: SubjectDraft = { name: "Nguyễn Thị Lan", cal: "lunar", date: "19/12/1989", leap: false, time: "08:30", gender: "female", zone: "Asia/Ho_Chi_Minh" };

describe("subject store", () => {
  it("saves and loads a draft", () => {
    const s = memory();
    saveSubject(DRAFT, s);
    expect(loadSubject(s)).toEqual(DRAFT);
  });

  it("returns null for nothing, junk or a wrong shape", () => {
    const s = memory();
    expect(loadSubject(s)).toBeNull();
    s.setItem(SUBJECT_KEY, "{not json");
    expect(loadSubject(s)).toBeNull();
    s.setItem(SUBJECT_KEY, JSON.stringify({ name: 5 }));
    expect(loadSubject(s)).toBeNull();
  });

  it("caps the name and drops unknown values", () => {
    const s = memory();
    s.setItem(SUBJECT_KEY, JSON.stringify({ ...DRAFT, name: "x".repeat(200), cal: "mars", gender: "other" }));
    const d = loadSubject(s)!;
    expect(d.name).toHaveLength(80);
    expect(d.cal).toBe("solar");
    expect(d.gender).toBe("");
  });

  it("never throws when storage is blocked", () => {
    expect(loadSubject(broken)).toBeNull();
    expect(() => saveSubject(DRAFT, broken)).not.toThrow();
    expect(() => clearSubject(broken)).not.toThrow();
    expect(loadSubject(undefined)).toBeNull();
  });

  it("clears the draft", () => {
    const s = memory();
    saveSubject(DRAFT, s);
    clearSubject(s);
    expect(loadSubject(s)).toBeNull();
  });
});

describe("draftMatches", () => {
  const profile = { birth: "1990-01-15T08:30", gender: "female" as const, zone: "Asia/Ho_Chi_Minh" };
  it("matches a lunar draft to the solar profile it was saved as", () => {
    expect(draftMatches(DRAFT, profile)).toBe(true);
  });
  it("does not match another person", () => {
    expect(draftMatches({ ...DRAFT, time: "09:30" }, profile)).toBe(false);
    expect(draftMatches({ ...DRAFT, gender: "male" }, profile)).toBe(false);
    expect(draftMatches({ ...DRAFT, date: "20/12/1989" }, profile)).toBe(false);
  });
});

describe("draftFromProfile", () => {
  it("fills the form in solar dd/MM/yyyy", () => {
    expect(draftFromProfile({ birth: "1990-01-15T08:30", gender: "male", zone: "Asia/Tokyo" })).toEqual({
      name: "",
      cal: "solar",
      date: "15/01/1990",
      leap: false,
      time: "08:30",
      gender: "male",
      zone: "Asia/Tokyo",
    });
  });
});

describe("subjectSummary", () => {
  it("names the person with both calendars, the hour and the year can chi", () => {
    const s = subjectSummary({
      name: "Nguyễn Thị Lan",
      birth: { birth: "1990-01-15T08:30", gender: "female", zone: "Asia/Ho_Chi_Minh" },
      hour: "giờ Thìn",
    });
    expect(s).toEqual({
      name: "Nguyễn Thị Lan",
      gender: "Nữ",
      solar: "15/01/1990",
      time: "08:30 (giờ Thìn)",
      lunar: "19/12/1989 âm lịch",
      year: "năm Kỷ Tỵ",
      place: null,
    });
  });

  it("marks a leap month, names a foreign birthplace and falls back without a name", () => {
    const s = subjectSummary({
      name: "",
      birth: { birth: "2020-05-23T23:10", gender: "male", zone: "Asia/Tokyo" },
      hour: "giờ Tý",
    });
    expect(s.name).toBe("Người xem");
    expect(s.lunar).toBe("01/04/2020 âm lịch (tháng nhuận)");
    expect(s.year).toBe("năm Canh Tý");
    expect(s.place).toBe("Nhật Bản (Tokyo)");
  });
});
