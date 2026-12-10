import "server-only";
import "./site";
import { log } from "@platform/web-core/log";
import { zodiac } from "./astro";

import { periods, periodDates, vietnamDate } from "./public-calendar";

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
    log("warn", "public astrology data unavailable", { upstream: "astro-chart-svc", status: String(response.status) });
  } catch (e) {
    log("warn", "public astrology engine unavailable", { upstream: "astro-chart-svc", status: e instanceof Error && e.name === "TimeoutError" ? "timeout" : "unreachable" });
  }
}

export async function publicMoon(period: keyof typeof periods, slug: string, day = vietnamDate()) {
  const index = zodiac.findIndex(([, , key]) => key === slug);
  const { start, dates } = periodDates(period, day);
  const readings = await Promise.all(dates.map(async (date) => {
    const moon = await moonAt(date);
    const sign = zodiac.findIndex(([name]) => name === moon?.sign);
    return { date, sign: sign < 0 ? undefined : zodiac[sign][1], signKey: moon?.sign,
      house: sign < 0 || index < 0 ? undefined : (sign - index + 12) % 12 + 1,
      phase: moon && phases[moon.phase], phaseKey: moon?.phase };
  }));
  return { start, readings };
}
