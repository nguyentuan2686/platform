import type { Metadata } from "next";
import Link from "next/link";
import { notFound } from "next/navigation";
import { cache } from "react";
import { PostActions } from "@/components/PostActions";
import { PostAttributes } from "@/components/PostAttributes";
import { ScamWarning } from "@/components/ScamWarning";
import { postProvinceNames, readDictionary, readPost } from "@/lib/findServer";
import { findOrigin } from "@/lib/origin";
import { attributeRows, domainInfo, postDates, provinceText, sideLabel, statusLabels } from "@/lib/posts";

type Props = { params: Promise<{ id: string }> };

const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/** One find-svc read per request, shared by generateMetadata and the page. */
const load = cache(async (id: string) => {
  if (!uuid.test(id)) return undefined;
  const result = await readPost(id);
  if ("data" in result) return { post: result.data, names: await postProvinceNames(result.data) };
  return result.error === "down" ? "down" as const : undefined;
});

export async function generateMetadata({ params }: Props): Promise<Metadata> {
  const loaded = await load((await params).id);
  if (!loaded || loaded === "down") return { title: "Tin đăng" };
  const { post, names } = loaded;
  const where = provinceText({ province_new: post.location.province_new, province_old: post.location.province_old }, names);
  const description = (post.description?.trim() || `${sideLabel(post.domain, post.side)} · ${where}`).slice(0, 200);
  const url = `${findOrigin()}/tin/${post.id}`;
  const images = post.images.slice(0, 1).map((image) => ({ url: `${findOrigin()}/api/images/${image.id}`, alt: post.title }));
  return {
    title: post.title, description, alternates: { canonical: url },
    openGraph: { type: "article", title: post.title, description, url, images },
  };
}

export default async function PostDetail({ params }: Props) {
  const loaded = await load((await params).id);
  if (loaded === "down") {
    return <section className="panel"><h1>Tin đăng</h1><p className="form-error" role="alert">Dịch vụ tạm thời gián đoạn. Bạn có thể thử lại.</p></section>;
  }
  if (!loaded) notFound();
  const { post, names } = loaded;
  const domain = domainInfo(post.domain);
  const rows = attributeRows(post.domain, post.attributes, await readDictionary(), names);

  return <article className="panel post-detail">
    <p className="muted"><Link href={`/${domain.slug}`}>{domain.label}</Link></p>
    <h1><span className={`badge side-${post.side.toLowerCase()}`}>{sideLabel(post.domain, post.side)}</span> {post.title}</h1>
    {post.status !== "OPEN" && <p className="status-line">Trạng thái: {statusLabels[post.status]}</p>}
    <p className="location">{provinceText(post.location, names)}</p>
    <ScamWarning />
    {post.images.length > 0 && <div className="gallery">
      {post.images.map((image, i) =>
        // eslint-disable-next-line @next/next/no-img-element -- served by the BFF; already resized by find-svc
        <img key={image.id} src={`/api/images/${image.id}`} alt={`Ảnh ${i + 1} của tin: ${post.title}`} />)}
    </div>}
    {post.description && <p className="description">{post.description}</p>}
    <PostAttributes rows={[...rows, ...postDates(post)]} />
    <PostActions id={post.id} slug={domain.slug} domain={post.domain} status={post.status} mine={post.mine} title={post.title} />
  </article>;
}
