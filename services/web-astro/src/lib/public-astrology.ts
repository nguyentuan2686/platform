import "server-only";
import { zodiac } from "./astro";

export const periods = {
  "chiem-tinh-2027": { label: "Chiêm tinh năm 2027", slots: [0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334] },
  "chiem-tinh-hom-nay": { label: "Chiêm tinh hôm nay", slots: [0] },
  "chiem-tinh-tuan": { label: "Chiêm tinh trong tuần", slots: [0, 1, 2, 3, 4, 5, 6] },
  "chiem-tinh-thang": { label: "Chiêm tinh trong tháng", slots: [0, 7, 14, 21] },
} as const;

export function vietnamDate() {
  const parts = new Intl.DateTimeFormat("en", { year: "numeric", month: "2-digit", day: "2-digit", timeZone: "Asia/Ho_Chi_Minh" }).formatToParts();
  return ["year", "month", "day"].map((key) => parts.find(({ type }) => type === key)?.value).join("-");
}

export function periodStart(period: keyof typeof periods, day = vietnamDate()) {
  if (period === "chiem-tinh-2027") return "2027-01-01";
  if (period === "chiem-tinh-thang") return day.slice(0, 8) + "01";
  if (period === "chiem-tinh-tuan") {
    const current = new Date(day + "T00:00:00Z");
    return plus(day, -((current.getUTCDay() + 6) % 7));
  }
  return day;
}

function plus(date: string, days: number) {
  const result = new Date(date + "T00:00:00Z");
  result.setUTCDate(result.getUTCDate() + days);
  return result.toISOString().slice(0, 10);
}

type PublicMoon = { sign: string; house: number; phase: string };
const phases: Record<string, string> = { new: "Trăng non", "waxing-crescent": "Trăng lưỡi liềm đầu kỳ",
  "first-quarter": "Thượng huyền", "waxing-gibbous": "Trăng khuyết đầu kỳ", full: "Trăng tròn",
  "waning-gibbous": "Trăng khuyết cuối kỳ", "last-quarter": "Hạ huyền", "waning-crescent": "Trăng lưỡi liềm cuối kỳ" };

async function moonAt(date: string): Promise<PublicMoon | undefined> {
  // A fixed synthetic natal is only needed by the transits endpoint. Public solar houses are
  // computed below from the transit sign and the selected solar sign.
  const origin = process.env.ASTRO_CHART_SVC_URL ?? "http://127.0.0.1:8086";
  try {
    const response = await fetch(new URL("/astro/transits", origin), {
      method: "POST", next: { revalidate: 3600 }, signal: AbortSignal.timeout(3500),
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ date, viewerZone: "Asia/Ho_Chi_Minh", natal: {
        birth: "2000-04-01T12:00", zone: "UTC", lat: 0, lon: 0, houseSystem: "whole-sign", timeKnown: false,
      } }),
    });
    if (response.ok) return (await response.json()).moon;
    console.warn("Public astrology data unavailable", response.status);
  } catch {
    console.warn("Public astrology engine unavailable");
  }
}

export async function publicMoon(period: keyof typeof periods, slug: string, day = vietnamDate()) {
  const index = zodiac.findIndex(([, , key]) => key === slug);
  const start = periodStart(period, day);
  const readings = await Promise.all(periods[period].slots.map(async (offset) => {
    const date = plus(start, offset);
    const moon = await moonAt(date);
    const sign = zodiac.findIndex(([name]) => name === moon?.sign);
    return { date, sign: sign < 0 ? undefined : zodiac[sign][1], signKey: moon?.sign,
      house: sign < 0 || index < 0 ? undefined : (sign - index + 12) % 12 + 1,
      phase: moon && phases[moon.phase], phaseKey: moon?.phase };
  }));
  return { start, readings };
}
