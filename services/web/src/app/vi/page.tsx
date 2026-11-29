import type { Metadata } from "next";
import Link from "next/link";
import { BirthForm } from "@/components/BirthForm";
import { Guide } from "@/components/Guide";
import { HomeFaq } from "@/components/HomeFaq";
import { JsonLd } from "@/components/JsonLd";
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

/** The viewer's saved chart, if any. It is the only source the birth form may fill from (with a banner). Identity trouble hides it (logged); a bug rethrows. */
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

/**
 * Home: on desktop the introduction and the birth form on the left, the FAQ (SEO, collapsed, scrolls
 * in its own column) on the right, within one laptop screen. Sections are in the top menu. Phones stack.
 */
export default async function ViHome() {
  const profile = await savedProfile();
  const saved = profile !== null;
  return (
    <main className="wide home">
      {siteLd(cfg().webOrigin).map((d, i) => (
        <JsonLd key={i} data={d} />
      ))}
      <div className="home-split">
        <section className="tv-hero">
          <span className="vert" aria-hidden="true">
            紫微斗數
          </span>
          <h1 className="h-display">Xem tử vi online, lá số đọc theo sách xưa</h1>
          <p className="lead">
            Nhập ngày giờ sinh. Bàn 12 cung được an sao theo âm lịch Việt, luận giải dựa trên kinh sách cổ.
            {saved && (
              <>
                {" "}
                <Link href="/vi/la-so" className="saved-chart-link">
                  Xem lá số của con
                </Link>
              </>
            )}
          </p>
        </section>
        <div className="home-form">
          {/* viewerName: pass the account display name once GET /me returns display_name (auth PR). */}
          <BirthForm saved={profile ? profile.birth : null} />
        </div>
        <aside className="home-side">
          <HomeFaq />
        </aside>
      </div>
      <Guide page="home" />
    </main>
  );
}
