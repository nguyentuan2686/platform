import { formatDmy, parseDmy } from "@platform/web-core/dateInput";

/**
 * The birth form types the date as dd/mm/yyyy and the time as hh:mm (segmented fields, never the
 * browser's native date input, which shows mm/dd/yyyy in a US-locale browser). The profile API keeps
 * yyyy-mm-dd and HH:mm; these helpers convert at that boundary and validate before a request.
 */
export const MIN_YEAR = 1900;
export const MAX_YEAR = 2100;

export const DATE_FORMAT_MSG = "Nhập đủ ngày/tháng/năm, ví dụ 12/03/1994.";
export const DATE_MISSING_MSG = "Ngày này không có trên lịch (ví dụ 31/02). Bạn xem lại nhé.";
export const YEAR_RANGE_MSG = `Năm sinh cần trong khoảng ${MIN_YEAR}–${MAX_YEAR}.`;
export const TIME_FORMAT_MSG = "Nhập giờ sinh theo 24 giờ (giờ:phút), ví dụ 08:30.";

const pad = (n: number, w = 2) => String(n).padStart(w, "0");

/** "1994-03-12" from the API -> "12/03/1994" for the form; anything else -> "". */
export function isoToDmy(iso: string): string {
  const r = /^(\d{4})-(\d{2})-(\d{2})$/.exec(iso.trim());
  return r ? formatDmy({ y: Number(r[1]), m: Number(r[2]), d: Number(r[3]) }) : "";
}

/** "08:30" or "08:30:00" from the API -> "08:30" for the form; anything else -> "". */
export function apiTimeToHm(time: string | undefined): string {
  const r = /^(\d{2}):(\d{2})/.exec((time ?? "").trim());
  return r ? `${r[1]}:${r[2]}` : "";
}

/** The typed dd/mm/yyyy as the API's yyyy-mm-dd, or the Vietnamese error to show under the field. */
export function dmyToIso(dmy: string): { ok: true; value: string } | { ok: false; error: string } {
  const typed = parseDmy(dmy);
  if (!typed) return { ok: false, error: DATE_FORMAT_MSG };
  const { y, m, d } = typed;
  if (y < MIN_YEAR || y > MAX_YEAR) return { ok: false, error: YEAR_RANGE_MSG };
  const dt = new Date(Date.UTC(y, m - 1, d));
  if (dt.getUTCMonth() !== m - 1 || dt.getUTCDate() !== d) return { ok: false, error: DATE_MISSING_MSG };
  return { ok: true, value: `${pad(y, 4)}-${pad(m)}-${pad(d)}` };
}

/** The typed h:mm or hh:mm as the API's HH:mm (00:00–23:59), or the error to show. */
export function hmToApi(hm: string): { ok: true; value: string } | { ok: false; error: string } {
  const r = /^(\d{1,2}):(\d{2})$/.exec(hm.trim());
  if (!r || Number(r[1]) > 23 || Number(r[2]) > 59) return { ok: false, error: TIME_FORMAT_MSG };
  return { ok: true, value: `${pad(Number(r[1]))}:${r[2]}` };
}
