import "server-only";
import { readFile } from "node:fs/promises";
import { join } from "node:path";
import { gunzipSync } from "node:zlib";
import type { Place } from "./astro";
import type { Locale } from "@/i18n/locales";

type RecordCity = [id: string, name: string, ascii: string, aliases: string, lat: number,
  lon: number, country: string, region: string, population: number, zone: string, translations: Partial<Record<Locale, string>>];

export function fold(value: string) {
  return value.normalize("NFD").replace(/\p{M}/gu, "").replace(/đ/gi, "d").trim().toLowerCase().replace(/\s+/g, " ");
}

let database: Promise<{ city: RecordCity; names: string[] }[]> | undefined;

export async function findPlaces(query: string, locale: Locale): Promise<Place[]> {
  const search = fold(query).slice(0, 80);
  if (search.length < 2) return [];
  database ??= readFile(join(process.cwd(), "data", "cities.json.gz")).then((bytes) =>
    (JSON.parse(gunzipSync(bytes).toString("utf8")) as RecordCity[]).map((city) => ({
      city, names: [city[1], city[2], ...Object.values(city[10]), ...city[3].split(",")].map(fold),
    }))).catch((error) => {
      database = undefined;
      throw error;
    });
  const regions = new Intl.DisplayNames([locale], { type: "region" });
  return (await database).flatMap(({ city, names }) => {
    const level = names.includes(search) ? 0
      : names.some((name) => name.startsWith(search)) ? 1
      : names.some((name) => name.includes(search)) ? 2 : -1;
    return level < 0 ? [] : [{ city, level }];
  }).sort((a, b) => a.level - b.level || b.city[8] - a.city[8]).slice(0, 10).map(({ city }) => ({
    id: city[0], name: city[10][locale] ?? city[1], country: regions.of(city[6]) ?? city[6],
    region: city[7], lat: city[4], lon: city[5], zone: city[9],
  }));
}
