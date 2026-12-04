import type { Metadata } from "next";
import { NextIntlClientProvider } from "next-intl";
import { getTranslations, setRequestLocale } from "next-intl/server";
import { notFound } from "next/navigation";
import Link from "next/link";
import type { ReactNode } from "react";
import { enabledLocales, isLocale, url } from "@/i18n/locales";
import "@fontsource/great-vibes/latin-400.css";
import "@fontsource/great-vibes/vietnamese-400.css";
import "@fontsource/cormorant-garamond/latin-600.css";
import "@fontsource/cormorant-garamond/vietnamese-600.css";
import "@fontsource/spectral/latin-400.css";
import "@fontsource/spectral/vietnamese-400.css";
import "./site.css";

export const metadata: Metadata = {
  metadataBase: new URL(process.env.WEB_ASTRO_ORIGIN ?? "http://localhost:3002"),
  title: { default: "Người Giữ Sao", template: "%s · Người Giữ Sao" },
  description: "Lập bản đồ sao cá nhân và khám phá chiêm tinh cùng Người Giữ Sao.",
};

export default async function LocaleLayout({ children, params }: { children: ReactNode; params: Promise<{ locale: string }> }) {
  const { locale } = await params;
  if (!isLocale(locale)) notFound();
  setRequestLocale(locale);
  const t = await getTranslations("nav");
  return <html lang={locale}><body>
    <NextIntlClientProvider>
      <a className="skip" href="#main">Đến nội dung chính</a>
      <header className="header"><div className="container header-inner">
        <Link href={url(locale)} className="brand"><span aria-hidden="true">✧</span> Người Giữ Sao</Link>
        <nav aria-label="Điều hướng chính">
          <Link href={url(locale,"chart")}>{t("chart")}</Link>
          <Link href={url(locale,"today")}>{t("today")}</Link>
          <Link href={url(locale,"zodiac")}>{t("zodiac")}</Link>
          <Link href={url(locale,"qa")}>{t("qa")}</Link>
        </nav>
        <Link className="account-link" href={url(locale,"account")}>{t("account")}</Link>
      </div></header>
      <main id="main">{children}</main>
      <footer className="footer"><div className="container footer-inner">
        <Link className="brand" href={url(locale)}>Người Giữ Sao</Link><span>Chiêm tinh để tham khảo và tự suy ngẫm.</span>
        {enabledLocales().length > 1 && <nav aria-label="Ngôn ngữ">
          {enabledLocales().map((key) => <a key={key} href={url(key)} hrefLang={key} lang={key}
            aria-current={key === locale ? "page" : undefined}>{key === "vi" ? "Tiếng Việt" : key === "en" ? "English" : "繁體中文"}</a>)}
        </nav>}
      </div></footer>
    </NextIntlClientProvider>
  </body></html>;
}
