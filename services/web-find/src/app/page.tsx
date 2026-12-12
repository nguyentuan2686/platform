import Link from "next/link";
import { HomeFeed } from "@/components/HomeFeed";
import { domains } from "@/lib/posts";
import { appName } from "@/lib/site";

export default function Home() {
  return <>
    <section className="panel">
      <h1>{appName()}</h1>
      <p>Tìm lại đồ thất lạc, thú cưng đi lạc, bạn cùng mục đích và người ở ghép quanh bạn.</p>
      <nav aria-label="Chuyên mục" className="domain-grid">
        {domains.map((d) => <Link key={d.slug} className="domain-button" href={`/${d.slug}`}>
          <span aria-hidden="true">{d.emoji}</span> {d.label}
        </Link>)}
      </nav>
    </section>
    <HomeFeed />
  </>;
}
