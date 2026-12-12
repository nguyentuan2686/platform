import type { Metadata } from "next";
import Link from "next/link";
import { Breadcrumbs, StructuredData } from "@/components/public-metadata";
import { notFound } from "next/navigation";
import { ChartWorkspace, TodayWorkspace } from "@/components/chart-workspace";
import { QaWorkspace } from "@/components/qa-workspace";
import { AccountWorkspace, VerifyWorkspace } from "@/components/account-workspace";
import { Constellation } from "@/components/constellation";
import { isLocale, routes, url, type Locale } from "@/i18n/locales";
import { zodiac } from "@/lib/astro";
import { editorial } from "@/lib/editorial";
import { socialImage } from "@/lib/public-metadata";
import "@/lib/site";
import { enabledProviders } from "@platform/web-core/oauthLogin";
import { guides } from "@/lib/public-guides";
import { publicMoon } from "@/lib/public-astrology";
import { periods } from "@/lib/public-calendar";

type Input = {
  params: Promise<{ locale: string; segments: string[] }>;
  searchParams: Promise<{ token?: string | string[]; oauth?: string | string[] }>;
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
  if (locale === "vi" && segments[0] === "kien-thuc" && (segments.length === 1 ||
    segments.length === 2 && Object.hasOwn(guides, segments[1]))) return "guide";
  const key = segments.join("/");
  if (key === "login/verify") return "verify";
  if (key === "account/verify-email") return "verify-email";
  if (key === "login/reset-password") return "reset";
  const validSign = segments.length === 1 || segments.length === 2 && zodiac.some((item) => signSlug(locale, item) === segments[1]);
  if (validSign && segments[0] === routes[locale].zodiac) return "zodiac";
  if (locale === "vi" && validSign && Object.hasOwn(periods, segments[0])) return "period";
  if (segments.length !== 1) return undefined;
  return (["chart","today","qa","account"] as const).find((page) => routes[locale][page] === segments[0]);
}

export async function generateMetadata({ params }: Input): Promise<Metadata> {
  const { locale, segments } = await params;
  if (!isLocale(locale)) return { robots: { index: false, follow: false } };
  const route = pageRoute(locale, segments);
  if (route !== "zodiac" && route !== "period" && route !== "guide") {
    return { title: route && Object.hasOwn(titles, route) ? titles[route as keyof typeof titles] : undefined,
      robots: { index: false, follow: false }, referrer: "no-referrer" };
  }
  const item = zodiac.find((sign) => signSlug(locale, sign) === segments[1]);
  const canonical = "/" + [locale, ...segments].join("/");
  const title = route === "guide" ? (guides[segments[1] as keyof typeof guides]?.title ?? "Kiến thức chiêm tinh")
    : route === "period" ? (periods[segments[0] as keyof typeof periods]?.label ?? "") + (item ? " · " + item[1] : "")
    : item ? label(locale, item) : route === "zodiac" ? (locale === "vi" ? "12 cung hoàng đạo" : "The zodiac") : "Người Giữ Sao";
  const languages = locale === "vi" ? { vi: canonical, "x-default": canonical } : undefined;
  const article = segments.length === 2;
  const description = route === "guide" ? guides[segments[1] as keyof typeof guides]?.intro
    : route === "zodiac" && item && locale === "vi" ? "Tìm hiểu Mặt Trời và Mặt Trăng ở " + item[1] + "."
    : route === "period" && item ? "Xem vị trí Mặt Trăng theo giờ Việt Nam cho cung " + item[1] + "."
    : undefined;
  return { title, description, alternates: { canonical, languages }, robots: { index: indexed() && locale === "vi", follow: true },
    openGraph: { title, description, url: canonical, type: article ? "article" : "website", images: [socialImage] },
    twitter: { card: "summary_large_image", title, description, images: [socialImage.url] } };
}

export default async function Page({ params, searchParams }: Input) {
  const { locale, segments } = await params;
  if (!isLocale(locale)) notFound();
  const route = pageRoute(locale, segments);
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
  const oauthError = route === "account" && (await searchParams).oauth === "error";
  return <section className="container workspace">
    <h1>{titles[route]}</h1><p className="intro">{descriptions[route]}</p>
    {route === "chart" && <ChartWorkspace />}
    {route === "today" && <TodayWorkspace chartUrl={url(locale,"chart")} />}
    {route === "qa" && <QaWorkspace chartUrl={url(locale,"chart")} accountUrl={url(locale,"account")} />}
    {route === "account" && <AccountWorkspace turnstileSiteKey={process.env.TURNSTILE_SITE_KEY ?? ""} providers={enabledProviders()} oauthError={oauthError} />}
  </section>;
}

function ZodiacLinks({ locale, base }: { locale: Locale; base: string }) {
  return <div className="signs">{zodiac.map((item) => <Link prefetch={false} key={item[0]} href={base + "/" + signSlug(locale,item)}>
    <span className="sigil" aria-hidden="true">{item[3] + "\uFE0E"}</span><span><strong>{label(locale,item)}</strong>
      {locale === "vi" && <small>{item[4]}</small>}</span>
    <Constellation slug={item[2]} className="sign-card-sky" /></Link>)}</div>;
}

function Knowledge({ locale, segments }: { locale: Locale; segments: string[] }) {
  if (segments.length > 2) notFound();
  if (segments.length === 1) return <section className="container workspace"><h1>{locale === "vi" ? "12 cung hoàng đạo" : "The zodiac"}</h1>
    {locale === "vi" && <p className="intro">Tìm hiểu vai trò của Mặt Trời và Mặt Trăng trong từng cung.</p>}
    <ZodiacLinks locale={locale} base={url(locale,"zodiac")} />
    {locale === "vi" && <div className="action-row"><Link prefetch={false} href="/vi/kien-thuc">Kiến thức chiêm tinh</Link></div>}</section>;
  const sign = zodiac.find((item) => signSlug(locale,item) === segments[1]);
  if (!sign) notFound();
  return <section className="container workspace sign-page"><Breadcrumbs locale={locale} items={[
      { href: url(locale, "zodiac"), name: locale === "vi" ? "12 cung hoàng đạo" : "The zodiac" },
      { href: url(locale, "zodiac") + "/" + signSlug(locale, sign), name: label(locale, sign) },
    ]} />
    <h1>{label(locale,sign)} <span aria-hidden="true">{sign[3] + "\uFE0E"}</span></h1>
    <figure className="sign-figure"><Constellation slug={sign[2]} animated
      label={locale === "vi" ? "Chòm sao " + sign[1] : "The constellation " + sign[0]} /></figure>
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
  const schema = slug === "cau-hoi-thuong-gap" ? { "@type": "FAQPage",
    mainEntity: guide.entries.map(([question, text]) => ({
      "@type": "Question", name: question, acceptedAnswer: { "@type": "Answer", text },
    })),
  } : { "@type": "Article", headline: guide.title, description: guide.intro, inLanguage: "vi", mainEntityOfPage,
    author: { "@type": "Organization", name: "Người Giữ Sao" },
  };
  return <article className="container workspace">
    <Breadcrumbs locale="vi" items={[
      { href: "/vi/kien-thuc", name: "Kiến thức chiêm tinh" }, { href: "/vi/kien-thuc/" + slug, name: guide.title },
    ]} />
    <StructuredData value={schema} />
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
  return <section className="container workspace"><Breadcrumbs locale="vi" items={[
      { href: "/vi/" + period, name: config.label }, { href: "/vi/" + period + "/" + sign[2], name: sign[1] },
    ]} /><h1>{sign[1]} <span aria-hidden="true">{sign[3] + "\uFE0E"}</span></h1>
    <p className="intro">Các mốc bắt đầu từ {start} theo giờ Việt Nam. Nhà được đếm từ cung Mặt Trời.</p>
    <div className="stack">{readings.map((entry) => <article className="panel" key={entry.date}><h2>{entry.date}</h2>
      {entry.sign ? <><p>{entry.phase} · Mặt Trăng ở {entry.sign} · Nhà {entry.house}</p>
        <p className="reading-copy">{editorial["astro:transit:moon:house=" + entry.house]}</p></>
        : <p>Tạm thời chưa có dữ kiện cho ngày này.</p>}</article>)}</div>
    <div className="action-row"><Link prefetch={false} className="button secondary" href="/vi/ban-do-sao">Xem bản đồ sao cá nhân</Link></div>
  </section>;
}
