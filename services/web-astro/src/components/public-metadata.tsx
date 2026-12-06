export function StructuredData({ value }: { value: Record<string, unknown> }) {
  const json = JSON.stringify({ "@context": "https://schema.org", ...value }).replace(/</g, "\\u003c");
  return <script type="application/ld+json" dangerouslySetInnerHTML={{ __html: json }} />;
}

export function Breadcrumbs({ locale, items }: { locale: string; items: { href: string; name: string }[] }) {
  const origin = process.env.WEB_ASTRO_ORIGIN ?? "http://localhost:3002";
  const entries = [{ href: "/" + locale, name: "Người Giữ Sao" }, ...items];
  return <>
    <nav aria-label={locale === "vi" ? "Đường dẫn trang" : "Breadcrumb"}>
      <ol className="breadcrumbs">{entries.map(({ href, name }, index) => (
        <li key={href}>{index === entries.length - 1 ? <span aria-current="page">{name}</span> : <a href={href}>{name}</a>}</li>
      ))}</ol>
    </nav>
    <StructuredData value={{ "@type": "BreadcrumbList", itemListElement: entries.map(({ href, name }, index) => ({
      "@type": "ListItem", position: index + 1, name, item: new URL(href, origin).href,
    })) }} />
  </>;
}
