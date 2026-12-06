import type { MetadataRoute } from "next";
import { enabledLocales, url } from "@/i18n/locales";
import { guides } from "@/lib/public-guides";
import { zodiac } from "@/lib/astro";
import { periods, periodStart, vietnamDate } from "@/lib/public-calendar";

export const dynamic = "force-dynamic";

export default function sitemap(): MetadataRoute.Sitemap {
  if (process.env.ASTRO_PUBLIC_INDEX !== "1") return [];
  const origin = process.env.WEB_ASTRO_ORIGIN ?? "http://localhost:3002";
  const day = vietnamDate();
  return enabledLocales().flatMap((locale) => {
    if (locale !== "vi") return [{ url: new URL(url(locale), origin).href }];
    const base = [url(locale), url(locale,"zodiac")].map((path) => ({ url: new URL(path, origin).href }));
    const signs = zodiac.map((sign) => ({ url: new URL(url(locale,"zodiac") + "/" + sign[2], origin).href }));
    const forecasts = (Object.keys(periods) as (keyof typeof periods)[]).flatMap((period) =>
      ["", ...zodiac.map((item) => "/" + item[2])].map((slug) => ({
        url: new URL("/vi/" + period + slug, origin).href,
        lastModified: period === "chiem-tinh-2027" ? undefined : periodStart(period, day),
      })));
    const knowledge = ["", ...Object.keys(guides).map((key) => "/" + key)]
      .map((suffix) => ({ url: new URL("/vi/kien-thuc" + suffix, origin).href }));
    return [...base, ...signs, ...forecasts, ...knowledge];
  });
}
