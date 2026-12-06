export const locales = ["vi", "en", "zh-Hant"] as const;
export type Locale = typeof locales[number];

export const routes = {
  vi: { chart: "ban-do-sao", today: "hom-nay", qa: "hoi-dap", account: "tai-khoan", zodiac: "cung-hoang-dao", confirm: "xac-nhan", reset: "dat-lai-mat-khau" },
  en: { chart: "birth-chart", today: "today", qa: "questions", account: "account", zodiac: "zodiac", confirm: "verify", reset: "reset-password" },
  "zh-Hant": { chart: "birth-chart", today: "today", qa: "questions", account: "account", zodiac: "zodiac", confirm: "verify", reset: "reset-password" },
} as const;
export type Route = keyof typeof routes.vi;

export function enabledLocales(value = process.env.ENABLED_LOCALES): Locale[] {
  const requested = value?.split(",").map((part) => part.trim()) ?? ["vi"];
  return locales.filter((locale) => locale === "vi" || requested.includes(locale));
}

export function isLocale(value?: string): value is Locale {
  return enabledLocales().some((locale) => locale === value);
}

export function url(locale: Locale, route?: Route) {
  return route ? `/${locale}/${routes[locale][route]}` : `/${locale}`;
}

export function preferredLocale({ cookie, country, accept, crawler }: {
  cookie?: string; country?: string | null; accept?: string | null; crawler?: boolean;
}, available = enabledLocales()): Locale {
  if (crawler) return "vi";
  if (available.some((locale) => locale === cookie)) return cookie as Locale;
  if (country === "VN") return "vi";
  if (country && /^[A-Z]{2}$/.test(country) && !["XX", "T1"].includes(country) && available.includes("en")) return "en";
  const ordered = (accept ?? "").split(",").map((entry) => {
    const [language, weight] = entry.trim().split(";");
    const quality = weight ? Number(weight.trim().replace(/^q=/, "")) : 1;
    return { language: language.toLowerCase(), quality };
  }).filter(({ quality }) => quality > 0 && quality <= 1).sort((a, b) => b.quality - a.quality);
  for (const { language } of ordered) {
    const matched = available.find((locale) => language === locale.toLowerCase() ||
      language.startsWith(locale.toLowerCase() + "-") || (locale === "zh-Hant" && /^zh-(tw|hk|mo)$/.test(language)));
    if (matched) return matched;
  }
  return "vi";
}
