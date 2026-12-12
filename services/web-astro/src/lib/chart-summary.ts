import { angleNames, aspectNames, planetSymbols, zodiac, type Chart, type ReadingItem } from "./astro";

export const elements = ["Lửa", "Đất", "Khí", "Nước"] as const;
export const modalities = ["Tiên phong", "Kiên định", "Linh hoạt"] as const;
/** The points counted in the element and modality balance: the personal and social planets plus the Ascendant. */
const BALANCE = ["Sun", "Moon", "Mercury", "Venus", "Mars", "Jupiter", "Saturn"];

export function signOf(key: string) {
  const index = zodiac.findIndex(([english]) => english === key);
  return index < 0 ? undefined : { index, english: zodiac[index][0], name: zodiac[index][1], glyph: zodiac[index][3],
    element: zodiac[index][4], modality: modalities[index % 3] };
}

export function signAt(lon: number) {
  return signOf(zodiac[Math.floor((((lon % 360) + 360) % 360) / 30)][0])!;
}

/** Degree within the sign, as "12°" (whole degrees, rounded down like an ephemeris). */
export function degree(deg: number) {
  return Math.floor(deg) + "°";
}

export type Placement = { glyph: string; title: string; sign?: ReturnType<typeof signOf>; deg?: number; note?: string };

/** Sun, Moon and Ascendant ("Bộ ba"). */
export function bigThree(chart: Chart): Placement[] {
  const body = (key: string) => chart.bodies.find((item) => item.key === key);
  const sun = body("Sun"), moon = body("Moon");
  const asc = chart.timeKnown && chart.angles ? chart.angles.asc.lon : undefined;
  return [
    { glyph: "☉", title: "Mặt Trời", sign: sun && signOf(sun.sign), deg: sun?.deg },
    { glyph: "☽", title: "Mặt Trăng", sign: moon && signOf(moon.sign), deg: chart.moonSignUncertain ? undefined : moon?.deg,
      note: chart.moonSignUncertain ? "chưa chắc chắn" : undefined },
    asc === undefined ? { glyph: "AC", title: "Cung Mọc", note: "Cần giờ sinh" }
      : { glyph: "AC", title: "Cung Mọc", sign: signAt(asc), deg: ((asc % 30) + 30) % 30 },
  ];
}

export type Balance = { label: string; count: number }[];

/** Counts of the four elements and three modalities over Sun–Saturn plus the Ascendant (when the birth time is known). */
export function balance(chart: Chart): { elements: Balance; modalities: Balance; total: number } {
  const signs = chart.bodies
    .filter((body) => BALANCE.includes(body.key) && !(body.key === "Moon" && chart.moonSignUncertain))
    .map((body) => signOf(body.sign))
    .filter((sign) => sign !== undefined);
  if (chart.timeKnown && chart.angles) signs.push(signAt(chart.angles.asc.lon));
  return {
    elements: elements.map((label) => ({ label, count: signs.filter((sign) => sign.element === label).length })),
    modalities: modalities.map((label) => ({ label, count: signs.filter((sign) => sign.modality === label).length })),
    total: signs.length,
  };
}

/** The label of the single highest count, or undefined on a tie or an empty balance. */
export function dominant(rows: Balance) {
  const top = Math.max(...rows.map((row) => row.count));
  const leaders = rows.filter((row) => row.count === top);
  return top > 0 && leaders.length === 1 ? leaders[0].label : undefined;
}

const pointName = (key: string) => planetSymbols[key]?.[1] ?? angleNames[key]?.[1] ?? key;
const pointGlyph = (key: string) => planetSymbols[key]?.[0] ?? angleNames[key]?.[0] ?? "·";

/** Heading of one passage, built from its subject and the chart's degrees; undefined for a frame (no heading). */
export function itemHeading(item: ReadingItem, chart?: Chart): { glyph: string; text: string } | undefined {
  const deg = (key: string) => {
    if (!chart || (key === "Moon" && chart.moonSignUncertain)) return undefined;
    if (key === "Asc" || key === "MC") {
      const angle = chart.angles?.[key === "Asc" ? "asc" : "mc"];
      return angle && chart.timeKnown ? ((angle.lon % 30) + 30) % 30 : undefined;
    }
    return chart.bodies.find((body) => body.key === key)?.deg;
  };
  const withDeg = (text: string, value?: number) => value === undefined ? text : text + " · " + degree(value);
  switch (item.kind) {
    case "planet-sign": {
      if (!item.body) return undefined;
      const sign = item.sign ? signOf(item.sign)?.name ?? item.sign : "";
      return { glyph: pointGlyph(item.body), text: withDeg(pointName(item.body) + " ở " + sign, deg(item.body)) };
    }
    case "planet-house":
      return item.body ? { glyph: pointGlyph(item.body), text: pointName(item.body) + " ở nhà " + item.house } : undefined;
    case "angle-sign": {
      if (!item.angle) return undefined;
      const sign = item.sign ? signOf(item.sign)?.name ?? item.sign : "";
      return { glyph: pointGlyph(item.angle), text: withDeg(pointName(item.angle) + " ở " + sign, deg(item.angle)) };
    }
    case "aspect": {
      if (!item.a || !item.b || !item.aspect) return undefined;
      const [symbol, name] = aspectNames[item.aspect] ?? ["·", item.aspect];
      return { glyph: pointGlyph(item.a) + " " + symbol + " " + pointGlyph(item.b),
        text: pointName(item.a) + " " + name + " " + pointName(item.b) };
    }
    default:
      return undefined;
  }
}

/** 23.97 -> "23°58′": the whole degree matches the cards and headings, the minutes add precision. */
export function degMin(deg: number) {
  const whole = Math.floor(deg);
  return whole + "°" + String(Math.floor((deg - whole) * 60)).padStart(2, "0") + "′";
}
