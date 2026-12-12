/**
 * The person a chart is for, as submitted with the birth form. It is kept in this browser's
 * localStorage only for the "Người xem" card of that chart (never to refill the form), and never
 * posted, logged or put in a URL.
 * The name input has no `name` attribute, so the server action never receives it.
 */
import { resolveBirthDate, type InputCalendar } from "@/lib/birthForm";
import { formatDmy } from "@platform/web-core/dateInput";
import { GENDER_LABELS, ZONES } from "@/lib/labels";
import { solarToLunar, yearCanChi } from "@/lib/lunar";
import type { Gender } from "@/lib/types";

export const SUBJECT_KEY = "ltc.subject.v1";
const NAME_MAX = 80;
const VN_ZONE = "Asia/Ho_Chi_Minh";

export type SubjectDraft = {
  name: string;
  cal: InputCalendar;
  date: string; // as typed, dd/MM/yyyy in `cal`
  leap: boolean;
  time: string; // HH:mm
  gender: Gender | "";
  zone: string;
};
export type BirthLike = { birth: string; gender: Gender; zone: string };

const str = (v: unknown, max = 40) => (typeof v === "string" ? v.slice(0, max) : "");

function browserStorage(): Storage | undefined {
  try {
    return typeof window === "undefined" ? undefined : window.localStorage;
  } catch {
    return undefined; // catch-ok: storage disabled (privacy mode, blocked site data); the form still works empty
  }
}

export function loadSubject(storage: Storage | undefined = browserStorage()): SubjectDraft | null {
  if (!storage) return null;
  try {
    const raw = storage.getItem(SUBJECT_KEY);
    if (!raw) return null;
    const o: unknown = JSON.parse(raw);
    if (typeof o !== "object" || o === null || typeof (o as { name?: unknown }).name !== "string") return null;
    const d = o as Record<string, unknown>;
    return {
      name: str(d.name, NAME_MAX),
      cal: d.cal === "lunar" ? "lunar" : "solar",
      date: str(d.date, 10),
      leap: d.leap === true,
      time: str(d.time, 5),
      gender: d.gender === "male" || d.gender === "female" ? d.gender : "",
      zone: ZONES.some((z) => z.value === d.zone) ? (d.zone as string) : VN_ZONE,
    };
  } catch {
    return null; // catch-ok: unreadable or corrupt browser storage; treated as nothing saved
  }
}

export function saveSubject(d: SubjectDraft, storage: Storage | undefined = browserStorage()): void {
  try {
    storage?.setItem(SUBJECT_KEY, JSON.stringify({ ...d, name: d.name.slice(0, NAME_MAX) }));
  } catch {
    // catch-ok: storage full or blocked; only the name on the "Người xem" card is lost
  }
}

export function clearSubject(storage: Storage | undefined = browserStorage()): void {
  try {
    storage?.removeItem(SUBJECT_KEY);
  } catch {
    // catch-ok: storage blocked; there is nothing to remove then
  }
}

/** True when the draft describes the saved profile (so its name may be shown with that chart). */
export function draftMatches(d: SubjectDraft, p: BirthLike): boolean {
  const date = resolveBirthDate(d.date, d.cal, d.leap);
  if (!date.ok || d.gender !== p.gender) return false;
  const [day, time] = p.birth.split("T");
  const { y, m, d: dd } = date.solar;
  const iso = `${String(y).padStart(4, "0")}-${String(m).padStart(2, "0")}-${String(dd).padStart(2, "0")}`;
  return iso === day && d.time === time?.slice(0, 5) && d.zone === p.zone;
}

/** The form filled from a saved profile (solar calendar, no name). */
export function draftFromProfile(p: BirthLike): SubjectDraft {
  const [day, time] = p.birth.split("T");
  const [y, m, d] = day.split("-").map(Number);
  return { name: "", cal: "solar", date: formatDmy({ y, m, d }), leap: false, time: (time ?? "").slice(0, 5), gender: p.gender, zone: p.zone };
}

export type SubjectSummary = {
  name: string;
  gender: string;
  solar: string;
  time: string;
  lunar: string;
  year: string;
  place: string | null; // only when born outside Việt Nam
};

/**
 * What identifies the person: both calendars of the civil birth date (the lunar date is the one the
 * family knows, before chart-svc's 23:00 roll to the next day), the hour and the lunar year.
 * `hour` is the chart's hour branch label ("giờ Thìn").
 */
export function subjectSummary(x: { name: string; birth: BirthLike; hour: string }): SubjectSummary {
  const [day, time] = x.birth.birth.split("T");
  const [y, m, d] = day.split("-").map(Number);
  const l = solarToLunar({ y, m, d });
  return {
    name: x.name.trim() || "Người xem",
    gender: GENDER_LABELS[x.birth.gender],
    solar: formatDmy({ y, m, d }),
    time: `${(time ?? "").slice(0, 5)} (${x.hour})`,
    lunar: `${formatDmy(l)} âm lịch${l.leap ? " (tháng nhuận)" : ""}`,
    year: `năm ${yearCanChi(l.y)}`,
    place: x.birth.zone === VN_ZONE ? null : (ZONES.find((z) => z.value === x.birth.zone)?.label ?? x.birth.zone),
  };
}
