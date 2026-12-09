import type { Metadata } from "next";
import Link from "next/link";
import { Breadcrumbs } from "@/components/Breadcrumbs";
import { JsonLd } from "@/components/JsonLd";
import { NumberCheckForm } from "@/components/NumberCheckForm";
import { XemSoTabs } from "@/components/XemSoTabs";
import { HUB_DESCRIPTION, HUB_INTRO, HUB_TITLE, KINDS, XEM_SO_PATH } from "@/content/xemSo";
import { cfg } from "@/lib/config";
import { breadcrumbLd, pageMeta } from "@/lib/seo";

export const dynamic = "force-static";

export const metadata: Metadata = pageMeta({ origin: cfg().webOrigin, path: XEM_SO_PATH, title: HUB_TITLE, description: HUB_DESCRIPTION });

const SIM = KINDS[0];

const CRUMBS = [
  { name: "Trang chủ", path: "/vi" },
  { name: "Xem số hợp mệnh", path: XEM_SO_PATH },
];

export default function XemSoHub() {
  return (
    <main className="legal knowledge xem-so">
      <JsonLd data={breadcrumbLd(cfg().webOrigin, CRUMBS)} />
      <Breadcrumbs crumbs={CRUMBS} />
      <h1>{HUB_TITLE}</h1>
      <p className="knowledge-voice">Lão Thiên Cơ xem số giúp con</p>
      <XemSoTabs current="sim" />
      <NumberCheckForm kind={SIM.kind} numberLabel={SIM.numberLabel} placeholder={SIM.placeholder} />
      {HUB_INTRO.map((p) => (
        <p key={p}>{p}</p>
      ))}
      <ul className="knowledge-list">
        {KINDS.map((k) => (
          <li key={k.slug}>
            <Link href={`${XEM_SO_PATH}/${k.slug}`}>{k.title}</Link>
          </li>
        ))}
      </ul>
      <p className="inline-cta">
        <Link href="/vi" className="btn btn-ghost">
          Xem lá số tử vi của con
        </Link>
      </p>
    </main>
  );
}
