import type { Metadata } from "next";
import Link from "next/link";
import { BirthForm } from "@/components/BirthForm";
import { Guide } from "@/components/Guide";
import { HomeFaq } from "@/components/HomeFaq";
import { JsonLd } from "@/components/JsonLd";
import { Sage } from "@/components/Sage";
import { degradeOrThrow } from "@/lib/degrade";
import { getProfile, type Profile } from "@/lib/identity";
import { cfg } from "@/lib/config";
import { pageMeta, siteLd } from "@/lib/seo";
import { getViewer } from "@/lib/session";

export const metadata: Metadata = pageMeta({
  origin: cfg().webOrigin,
  path: "/vi",
  title: "Xem tử vi online miễn phí, lập lá số tử vi theo sách cổ",
  description:
    "Xem tử vi online miễn phí: nhập ngày giờ sinh để lập lá số tử vi 12 cung theo âm lịch Việt và đọc luận giải theo kinh sách cổ cùng Lão Thiên Cơ.",
});

/** The viewer's saved chart, if any. Identity trouble hides the link and the refill (logged); a bug rethrows. */
async function savedProfile(): Promise<Profile | null> {
  try {
    const viewer = await getViewer();
    if (viewer.kind === "anon") return null;
    return await getProfile(viewer.token);
  } catch (e) {
    degradeOrThrow(e, "saved-chart-link");
    return null;
  }
}

export default async function ViHome() {
  const profile = await savedProfile();
  const saved = profile !== null;
  return (
    <main className="home">
      {siteLd(cfg().webOrigin).map((d, i) => (
        <JsonLd key={i} data={d} />
      ))}
      <section className="tv-hero">
        <span className="vert" aria-hidden="true">
          紫微斗數
        </span>
        <h1 className="h-display">Xem tử vi online, lá số đọc theo sách xưa</h1>
        <p className="lead">
          Nhập ngày giờ sinh. Bàn 12 cung được an sao theo âm lịch Việt, luận giải dựa trên kinh sách cổ.
        </p>
        <Sage mood="greet" className="hero-sage" />
      </section>
      {saved && (
        <p className="saved-chart">
          <Link href="/vi/la-so" className="btn btn-ghost">
            Xem lá số của con
          </Link>
        </p>
      )}
      <BirthForm saved={profile ? profile.birth : null} />
      <Guide page="home" />
      <p className="home-year">
        <Link href="/vi/tu-vi-2027" className="btn btn-ghost">
          Tử vi 2027 cho 12 con giáp
        </Link>{" "}
        <Link href="/vi/xem-so" className="btn btn-ghost">
          Xem số hợp mệnh
        </Link>
      </p>
      <p className="home-knowledge">
        <Link href="/vi/kien-thuc">Kiến thức tử vi</Link>
      </p>
      <HomeFaq />
    </main>
  );
}
