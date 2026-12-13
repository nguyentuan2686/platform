import type { Birth } from "@/lib/types";
import { ZONES } from "@/lib/labels";
import { parseDmy, type Dmy } from "@platform/web-core/dateInput";
import { lunarToSolar } from "@/lib/lunar";

export type FormErrors = Record<"date" | "time" | "gender" | "zone" | "consent", string>;
export type ParsedForm = { ok: true; birth: Birth } | { ok: false; errors: Partial<FormErrors> };
/** Which calendar the visitor typed the date in; chart-svc always receives the solar date. */
export type InputCalendar = "solar" | "lunar";

export const MIN_YEAR = 1900;
export const MAX_YEAR = 2100;

export const DATE_FORMAT_MSG = "Con nhập ngày sinh theo dạng ngày/tháng/năm, ví dụ 15/01/1990.";
export const LUNAR_MISSING_MSG = "Ngày âm lịch này không có (tháng thiếu, hoặc năm đó không có tháng nhuận này). Con xem lại nhé.";
export const SOLAR_MISSING_MSG = "Ngày này không có trên lịch (ví dụ 30/02). Con xem lại nhé.";
export const YEAR_RANGE_MSG = `Ta chỉ xem được các năm từ ${MIN_YEAR} đến ${MAX_YEAR}.`;

function solarExists({ y, m, d }: Dmy): boolean {
  const dt = new Date(Date.UTC(y, m - 1, d));
  return dt.getUTCFullYear() === y && dt.getUTCMonth() === m - 1 && dt.getUTCDate() === d;
}

/** The solar date of what was typed, or the error to show under the date field. */
export function resolveBirthDate(raw: string, cal: InputCalendar, leap: boolean): { ok: true; solar: Dmy } | { ok: false; error: string } {
  const iso = /^(\d{4})-(\d{1,2})-(\d{1,2})$/.exec(raw.trim()); // older clients and tests post ISO
  const typed = iso ? { y: Number(iso[1]), m: Number(iso[2]), d: Number(iso[3]) } : parseDmy(raw);
  if (!typed) return { ok: false, error: DATE_FORMAT_MSG };
  if (typed.y < MIN_YEAR - 1 || typed.y > MAX_YEAR) return { ok: false, error: YEAR_RANGE_MSG };
  let solar: Dmy | null;
  if (cal === "lunar") {
    solar = lunarToSolar({ ...typed, leap });
    if (!solar) return { ok: false, error: LUNAR_MISSING_MSG };
  } else {
    if (!solarExists(typed)) return { ok: false, error: SOLAR_MISSING_MSG };
    solar = typed;
  }
  if (solar.y < MIN_YEAR || solar.y > MAX_YEAR) return { ok: false, error: YEAR_RANGE_MSG };
  return { ok: true, solar };
}

const pad = (n: number, w = 2) => String(n).padStart(w, "0");

export function parseBirthForm(fd: FormData): ParsedForm {
  const errors: Partial<FormErrors> = {};
  const str = (k: string) => {
    const v = fd.get(k);
    return typeof v === "string" ? v.trim() : "";
  };

  const cal: InputCalendar = str("cal") === "lunar" ? "lunar" : "solar";
  const date = resolveBirthDate(str("date"), cal, str("leap") === "1");
  if (!date.ok) errors.date = date.error;

  const t = /^(\d{1,2}):(\d{2})$/.exec(str("time"));
  const hh = t ? Number(t[1]) : -1;
  const mm = t ? Number(t[2]) : -1;
  if (!t || hh > 23 || mm > 59) errors.time = "Con nhập giờ sinh hợp lệ (giờ:phút).";

  const gender = str("gender");
  if (gender !== "male" && gender !== "female") errors.gender = "Con hãy chọn Nam hoặc Nữ.";

  const zone = str("zone") || "Asia/Ho_Chi_Minh";
  if (!ZONES.some((z) => z.value === zone)) errors.zone = "Con hãy chọn nơi sinh trong danh sách.";

  const consent = str("consent");
  if (consent !== "1" && consent !== "on") errors.consent = "Con cần đồng ý để ta lưu ngày giờ sinh.";

  if (Object.keys(errors).length > 0 || !date.ok) return { ok: false, errors };
  const { y, m, d } = date.solar;
  return {
    ok: true,
    birth: {
      birth: `${pad(y, 4)}-${pad(m)}-${pad(d)}T${pad(hh)}:${pad(mm)}`,
      zone,
      gender: gender as Birth["gender"],
      calendar: "VN",
    },
  };
}
