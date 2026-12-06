import { getRequestConfig } from "next-intl/server";
import { isLocale } from "./locales";
import vi from "../../messages/vi.json";
import en from "../../messages/en.json";
import zh from "../../messages/zh-Hant.json";

const messages = { vi, en, "zh-Hant": zh };

export default getRequestConfig(async ({ requestLocale }) => {
  const requested = await requestLocale;
  const locale = isLocale(requested) ? requested : "vi";
  return { locale, messages: messages[locale] };
});
