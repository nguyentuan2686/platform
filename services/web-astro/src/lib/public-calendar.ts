export const periods = {
  "chiem-tinh-2027": { label: "Chiêm tinh năm 2027", slots: [0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334] },
  "chiem-tinh-hom-nay": { label: "Chiêm tinh hôm nay", slots: [0] },
  "chiem-tinh-tuan": { label: "Chiêm tinh trong tuần", slots: [0, 1, 2, 3, 4, 5, 6] },
  "chiem-tinh-thang": { label: "Chiêm tinh trong tháng", slots: [0, 7, 14, 21] },
} as const;

export function vietnamDate(at = new Date()) {
  const parts = new Intl.DateTimeFormat("en", { year: "numeric", month: "2-digit", day: "2-digit", timeZone: "Asia/Ho_Chi_Minh" }).formatToParts(at);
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

export function periodDates(period: keyof typeof periods, day = vietnamDate()) {
  const start = periodStart(period, day);
  return { start, dates: periods[period].slots.map((offset) => plus(start, offset)) };
}
