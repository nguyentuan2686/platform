import type { Metadata } from "next";
import { getTranslations, setRequestLocale } from "next-intl/server";
import { notFound } from "next/navigation";
import Link from "next/link";
import type { ReactNode } from "react";
import { Sky } from "@/components/sky";
import { enabledLocales, isLocale, url } from "@/i18n/locales";
import "./fonts.css";
import "./site.css";

export const metadata: Metadata = {
  metadataBase: new URL(process.env.WEB_ASTRO_ORIGIN ?? "http://localhost:3002"),
  title: { default: "Người Giữ Sao", template: "%s · Người Giữ Sao" },
  description: "Lập bản đồ sao cá nhân và khám phá chiêm tinh cùng Người Giữ Sao.",
  icons: { icon: "/sao.svg" },
};

export default async function LocaleLayout({ children, params }: { children: ReactNode; params: Promise<{ locale: string }> }) {
  const { locale } = await params;
  if (!isLocale(locale)) notFound();
  setRequestLocale(locale);
  const t = await getTranslations("nav");
  return <html lang={locale}><body>
    <Sky />
    <a className="skip" href="#main">Đến nội dung chính</a>
    <header className="header"><div className="container header-inner">
      <Link prefetch={false} href={url(locale)} className="brand"><span aria-hidden="true">✧</span> Người Giữ Sao</Link>
      <nav aria-label="Điều hướng chính">
        <Link prefetch={false} href={url(locale,"chart")}>{t("chart")}</Link>
        <Link prefetch={false} href={url(locale,"today")}>{t("today")}</Link>
        <Link prefetch={false} href={url(locale,"zodiac")}>{t("zodiac")}</Link>
        <Link prefetch={false} href={url(locale,"qa")}>{t("qa")}</Link>
      </nav>
      <Link prefetch={false} className="account-link" href={url(locale,"account")}>{t("account")}</Link>
    </div></header>
    <main id="main" tabIndex={-1}>{children}</main>
    <footer className="footer"><div className="container footer-inner">
      <Link prefetch={false} className="brand" href={url(locale)}>Người Giữ Sao</Link><span>Chiêm tinh để tham khảo và tự suy ngẫm.</span>
      {enabledLocales().length > 1 && <nav aria-label="Ngôn ngữ">
        {enabledLocales().map((key) => <form key={key} method="post" action={"/api/locale/" + key}>
          <button type="submit" lang={key} aria-current={key === locale ? "page" : undefined}>
            {key === "vi" ? "Tiếng Việt" : key === "en" ? "English" : "繁體中文"}
          </button>
        </form>)}
      </nav>}
    </div></footer>
  </body></html>;
}
