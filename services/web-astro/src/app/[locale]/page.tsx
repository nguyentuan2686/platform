import type { Metadata } from "next";
import Link from "next/link";
import { notFound } from "next/navigation";
import { getTranslations } from "next-intl/server";
import { HeroSky } from "@/components/sky";
import { Wheel } from "@/components/wheel";
import { enabledLocales, isLocale, url, type Route } from "@/i18n/locales";
import { socialImage } from "@/lib/public-metadata";

type Input = { params: Promise<{ locale: string }> };

// Cache by URL on the first request so the running environment selects the host and enabled locales.
export function generateStaticParams() {
  return [];
}

export const revalidate = 3600;

export async function generateMetadata({ params }: Input): Promise<Metadata> {
  const { locale } = await params;
  if (!isLocale(locale)) return { robots: { index: false, follow: false } };
  const title = "Người Giữ Sao";
  const canonical = url(locale);
  const t = await getTranslations({ locale, namespace: "home" });
  const description = t("description");
  return {
    title: { absolute: title }, description,
    alternates: {
      canonical,
      languages: { ...Object.fromEntries(enabledLocales().map((key) => [key, url(key)])), "x-default": "/vi" },
    },
    robots: { index: process.env.ASTRO_PUBLIC_INDEX === "1", follow: true },
    openGraph: { title, description, url: canonical, type: "website", images: [socialImage] },
    twitter: { card: "summary_large_image", title, description, images: [socialImage.url] },
  };
}

export default async function Home({ params }: Input) {
  const { locale } = await params;
  if (!isLocale(locale)) notFound();
  const t = await getTranslations({ locale, namespace: "home" });
  const nav = await getTranslations({ locale, namespace: "nav" });
  const cards: { route: Route; symbol: string; copy: string }[] = [
    { route: "chart", symbol: "☉", copy: "Vị trí hành tinh và luận giải từ giờ sinh của bạn." },
    { route: "today", symbol: "☽", copy: "Pha Trăng, giờ chuyển cung và dữ kiện trong ngày." },
    { route: "qa", symbol: "✧", copy: "Đặt câu hỏi dựa trên bản đồ sao cá nhân." },
  ];
  return <>
    <section className="hero"><HeroSky /><div className="container hero-inner">
      <div className="hero-copy"><h1>{t("headline")}</h1><p>{t("description")}</p>
        <div className="actions"><Link prefetch={false} className="button" href={url(locale,"chart")}>{t("start")}</Link>
          <Link prefetch={false} className="button secondary" href={url(locale,"zodiac")}>{t("explore")}</Link></div></div>
      <figure className="hero-art"><Wheel /><figcaption>{locale === "vi" ? "Bản đồ sao minh họa" : locale === "en" ? "Example birth chart" : "星盤示意圖"}</figcaption></figure>
    </div></section>
    <section className="container explore"><div className="section-head"><h2>{t("what")}</h2></div>
      <div className="quick-links">{cards.map(({ route, symbol, copy }) => <Link prefetch={false} key={route} href={url(locale,route)}>
        <span className="sigil" aria-hidden="true">{symbol}</span><span><strong>{nav(route)}</strong>{locale === "vi" && <small>{copy}</small>}</span>
      </Link>)}</div>
    </section>
  </>;
}
