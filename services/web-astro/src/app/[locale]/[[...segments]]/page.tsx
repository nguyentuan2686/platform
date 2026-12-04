import type { Metadata } from "next";
import Link from "next/link";
import { notFound } from "next/navigation";
import { getTranslations } from "next-intl/server";
import { Wheel } from "@/components/wheel";
import { ChartWorkspace, TodayWorkspace } from "@/components/chart-workspace";
import { QaWorkspace } from "@/components/qa-workspace";
import { AccountWorkspace, VerifyWorkspace } from "@/components/account-workspace";
import { enabledLocales, isLocale, routes, url, type Locale, type Route } from "@/i18n/locales";
import { zodiac } from "@/lib/astro";
import { editorial } from "@/lib/editorial";
import { guides } from "@/lib/public-guides";
import { periods, publicMoon } from "@/lib/public-astrology";

type Input = {
  params: Promise<{ locale: string; segments?: string[] }>;
  searchParams: Promise<{ token?: string | string[] }>;
};
const descriptions = {
  chart: "Lưu dữ kiện sinh để xem vị trí hành tinh, các nhà và góc chiếu tại thời điểm bạn sinh ra.",
  today: "Theo dõi pha Trăng, cung và nhà của Mặt Trăng hôm nay theo múi giờ của bạn.",
  qa: "Hỏi về bản đồ sao và nhận câu trả lời dựa trên dữ kiện đã tính cùng kho tư liệu đã duyệt.",
  account: "Quản lý phiên đăng nhập và lượt hỏi của bạn.",
};
const titles = { chart: "Lập bản đồ sao", today: "Chiêm tinh hôm nay", qa: "Hỏi Người Giữ Sao", account: "Tài khoản" };
const signSlug = (locale: Locale, item: typeof zodiac[number]) => locale === "vi" ? item[2] : item[0].toLowerCase();
const label = (locale: Locale, item: typeof zodiac[number]) => locale === "vi" ? item[1] : item[0];
function indexed() { return process.env.ASTRO_PUBLIC_INDEX === "1"; }

function pageRoute(locale: Locale, segments: string[]) {
  if (!segments.length) return "home";
  if (locale === "vi" && segments[0] === "kien-thuc" && (segments.length === 1 ||
    segments.length === 2 && Object.hasOwn(guides, segments[1]))) return "guide";
  const key = segments.join("/");
  if (key === "login/verify") return "verify";
  if (key === "account/verify-email") return "verify-email";
  if (key === "login/reset-password") return "reset";
  if (segments[0] === routes[locale].zodiac) return "zodiac";
  if (locale === "vi" && Object.hasOwn(periods, segments[0])) return "period";
  if (segments.length !== 1) return undefined;
  return (["chart","today","qa","account"] as const).find((page) => routes[locale][page] === segments[0]);
}

export async function generateMetadata({ params }: Input): Promise<Metadata> {
  const { locale, segments = [] } = await params;
  if (!isLocale(locale)) return { robots: { index: false, follow: false } };
  const route = pageRoute(locale, segments);
  if (route !== "home" && route !== "zodiac" && route !== "period" && route !== "guide") {
    return { title: route && Object.hasOwn(titles, route) ? titles[route as keyof typeof titles] : undefined,
      robots: { index: false, follow: false }, referrer: "no-referrer" };
  }
  const item = zodiac.find((sign) => signSlug(locale, sign) === segments[1]);
  const canonical = "/" + [locale, ...segments].join("/");
  const title = route === "guide" ? (guides[segments[1] as keyof typeof guides]?.title ?? "Kiến thức chiêm tinh")
    : route === "period" ? (periods[segments[0] as keyof typeof periods]?.label ?? "") + (item ? " · " + item[1] : "")
    : item ? label(locale, item) : route === "zodiac" ? (locale === "vi" ? "12 cung hoàng đạo" : "The zodiac") : "Người Giữ Sao";
  const languages = route === "home"
    ? { ...Object.fromEntries(enabledLocales().map((key) => [key, url(key)])), "x-default": "/vi" }
    : locale === "vi" ? { vi: canonical, "x-default": canonical } : undefined;
  return { title: route === "home" ? { absolute: title } : title, alternates: { canonical, languages }, robots: { index: indexed() && (locale === "vi" || route === "home"), follow: true },
    openGraph: { title, url: canonical, type: "website", images: ["/sao.svg"] } };
}

export default async function Page({ params, searchParams }: Input) {
  const { locale, segments = [] } = await params;
  if (!isLocale(locale)) notFound();
  const route = pageRoute(locale, segments);
  if (route === "home") return <Home locale={locale} />;
  if (route === "guide") return <Guide slug={segments[1]} />;
  if (route === "zodiac") return <Knowledge locale={locale} segments={segments} />;
  if (route === "period") return <Period segments={segments} />;
  if (route === "verify" || route === "verify-email" || route === "reset") {
    const { token } = await searchParams;
    return <section className="container workspace"><h1>{route === "reset" ? "Đặt lại mật khẩu" : "Xác nhận tài khoản"}</h1>
      <p className="intro">Sử dụng liên kết được gửi qua email.</p>
      <VerifyWorkspace token={typeof token === "string" ? token : ""} mode={route} accountUrl={url(locale,"account")} /></section>;
  }
  if (!route) notFound();
  return <section className="container workspace">
    <h1>{titles[route]}</h1><p className="intro">{descriptions[route]}</p>
    {route === "chart" && <ChartWorkspace />}
    {route === "today" && <TodayWorkspace chartUrl={url(locale,"chart")} />}
    {route === "qa" && <QaWorkspace chartUrl={url(locale,"chart")} accountUrl={url(locale,"account")} />}
    {route === "account" && <AccountWorkspace turnstileSiteKey={process.env.TURNSTILE_SITE_KEY ?? ""} />}
  </section>;
}

async function Home({ locale }: { locale: Locale }) {
  const t = await getTranslations({ locale, namespace: "home" });
  const nav = await getTranslations({ locale, namespace: "nav" });
  const cards: { route: Route; symbol: string; copy: string }[] = [
    { route: "chart", symbol: "☉", copy: "Vị trí hành tinh và luận giải từ giờ sinh của bạn." },
    { route: "today", symbol: "☽", copy: "Pha Trăng, giờ chuyển cung và dữ kiện trong ngày." },
    { route: "qa", symbol: "✧", copy: "Đặt câu hỏi dựa trên bản đồ sao cá nhân." },
  ];
  return <>
    <section className="hero"><div className="container hero-inner">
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

function ZodiacLinks({ locale, base }: { locale: Locale; base: string }) {
  return <div className="signs">{zodiac.map((item) => <Link prefetch={false} key={item[0]} href={base + "/" + signSlug(locale,item)}>
    <span className="sigil" aria-hidden="true">{item[3] + "\uFE0E"}</span><span><strong>{label(locale,item)}</strong>
      {locale === "vi" && <small>{item[4]}</small>}</span></Link>)}</div>;
}

function Knowledge({ locale, segments }: { locale: Locale; segments: string[] }) {
  if (segments.length > 2) notFound();
  if (segments.length === 1) return <section className="container workspace"><h1>{locale === "vi" ? "12 cung hoàng đạo" : "The zodiac"}</h1>
    {locale === "vi" && <p className="intro">Tìm hiểu vai trò của Mặt Trời và Mặt Trăng trong từng cung.</p>}
    <ZodiacLinks locale={locale} base={url(locale,"zodiac")} />
    {locale === "vi" && <div className="action-row"><Link prefetch={false} href="/vi/kien-thuc">Kiến thức chiêm tinh</Link></div>}</section>;
  const sign = zodiac.find((item) => signSlug(locale,item) === segments[1]);
  if (!sign) notFound();
  return <section className="container workspace"><p>{locale === "vi" ? "Cung hoàng đạo" : "Zodiac sign"}</p>
    <h1>{label(locale,sign)} <span aria-hidden="true">{sign[3] + "\uFE0E"}</span></h1>
    {locale === "vi" && <div className="seo-copy">
      <h2>Mặt Trời ở {sign[1]}</h2><p>{editorial["astro:planet=Sun:sign=" + sign[0]]}</p>
      <h2>Mặt Trăng ở {sign[1]}</h2><p>{editorial["astro:planet=Moon:sign=" + sign[0]]}</p>
      <div className="actions">{Object.entries(periods).map(([key,{label}]) =>
        <Link prefetch={false} className="button secondary" key={key} href={"/vi/" + key + "/" + sign[2]}>{label}</Link>)}</div>
    </div>}<Link prefetch={false} className="button secondary" href={url(locale,"zodiac")}> {locale === "vi" ? "Tất cả các cung" : "All signs"}</Link>
  </section>;
}

function Guide({ slug }: { slug?: string }) {
  const guide = guides[slug as keyof typeof guides];
  if (!guide) return <section className="container workspace"><h1>Kiến thức chiêm tinh</h1>
    <div className="quick-links">{Object.entries(guides).map(([id, entry]) =>
      <Link prefetch={false} key={id} href={"/vi/kien-thuc/" + id}>{entry.title}</Link>)}
      <Link prefetch={false} href="/vi/cung-hoang-dao">12 cung hoàng đạo</Link></div></section>;

  const origin = process.env.WEB_ASTRO_ORIGIN ?? "http://localhost:3002";
  const mainEntityOfPage = new URL("/vi/kien-thuc/" + slug, origin).href;
  const data = JSON.stringify({ "@context": "https://schema.org", "@type": "Article", headline: guide.title,
    description: guide.intro, inLanguage: "vi", mainEntityOfPage,
    author: { "@type": "Organization", name: "Người Giữ Sao" },
  }).replace(/</g, "\\u003c");
  return <article className="container workspace">
    <script type="application/ld+json" dangerouslySetInnerHTML={{ __html: data }} />
    <h1>{guide.title}</h1><p className="intro">{guide.intro}</p>
    <div className="stack">{guide.entries.map(([title, copy]) =>
      <section className="panel" key={title}><h2>{title}</h2><p>{copy}</p></section>)}</div>
    <div className="action-row"><Link prefetch={false} href="/vi/kien-thuc">Kiến thức chiêm tinh</Link></div>
  </article>;
}

async function Period({ segments }: { segments: string[] }) {
  if (segments.length > 2) notFound();
  const period = segments[0] as keyof typeof periods;
  const config = periods[period];
  if (!config) notFound();
  if (!segments[1]) return <section className="container workspace"><h1>{config.label}</h1>
    <p className="intro">Chọn cung Mặt Trời để xem vị trí Mặt Trăng theo giờ Việt Nam.</p>
    <ZodiacLinks locale="vi" base={"/vi/" + period} /></section>;
  const sign = zodiac.find((item) => item[2] === segments[1]);
  if (!sign) notFound();
  const { start, readings } = await publicMoon(period, sign[2]);
  return <section className="container workspace"><p>{config.label}</p><h1>{sign[1]} <span aria-hidden="true">{sign[3] + "\uFE0E"}</span></h1>
    <p className="intro">Các mốc bắt đầu từ {start} theo giờ Việt Nam. Nhà được đếm từ cung Mặt Trời.</p>
    <div className="stack">{readings.map((entry) => <article className="panel" key={entry.date}><h2>{entry.date}</h2>
      {entry.sign ? <><p>{entry.phase} · Mặt Trăng ở {entry.sign} · Nhà {entry.house}</p>
        <p className="reading-copy">{editorial["astro:transit:moon:house=" + entry.house]}</p></>
        : <p>Tạm thời chưa có dữ kiện cho ngày này.</p>}</article>)}</div>
    <div className="action-row"><Link prefetch={false} className="button secondary" href="/vi/ban-do-sao">Xem bản đồ sao cá nhân</Link></div>
  </section>;
}
