import type { Metadata } from "next";
import Link from "next/link";
import { notFound } from "next/navigation";
import { ListFilters } from "@/components/ListFilters";
import { MorePosts } from "@/components/MorePosts";
import { PostCard } from "@/components/PostCard";
import { readPosts, readProvinceNames } from "@/lib/findServer";
import { domainBySlug, type Side } from "@/lib/posts";

type Props = { params: Promise<{ domainSlug: string }>; searchParams: Promise<Record<string, string | string[] | undefined>> };

const one = (v: string | string[] | undefined) => (typeof v === "string" && v ? v : undefined);

export async function generateMetadata({ params }: Props): Promise<Metadata> {
  const domain = domainBySlug((await params).domainSlug);
  return domain ? { title: domain.label } : {};
}

export default async function DomainList({ params, searchParams }: Props) {
  const domain = domainBySlug((await params).domainSlug);
  if (!domain) notFound();
  const search = await searchParams;
  const province = one(search.province)?.slice(0, 64);
  const sideParam = one(search.side);
  const side = domain.sides.length > 1 && domain.sides.includes(sideParam as Side) ? sideParam as Side : undefined;
  const query: Record<string, string> = { domain: domain.domain, ...(side ? { side } : {}), ...(province ? { province } : {}) };
  const result = await readPosts({ ...query, limit: 20 });
  const page = "data" in result ? result.data : undefined;
  const codes = [...(province ? [province] : []), ...(page?.items.flatMap((p) => (p.province_new ? [p.province_new] : [])) ?? [])];
  const names = await readProvinceNames(codes);

  return <section className="panel">
    <div className="list-head">
      <h1><span aria-hidden="true">{domain.emoji}</span> {domain.label}</h1>
      <Link className="button" href={`/dang-tin/${domain.slug}`}>Đăng tin</Link>
    </div>
    <ListFilters domain={domain} side={side} province={province ? { code: province, name: names.get(province) ?? province } : undefined} />
    {"error" in result && result.error === "down" && <p className="form-error" role="alert">Dịch vụ tạm thời gián đoạn. Bạn có thể thử lại.</p>}
    {(page ? page.items.length === 0 : "error" in result && result.error !== "down") && <p className="muted">Chưa có tin nào phù hợp.</p>}
    {page && page.items.length > 0 && <ul className="post-list">
      {page.items.map((p) => <PostCard key={p.id} post={p} provinceName={p.province_new && names.get(p.province_new)} />)}
    </ul>}
    {page?.next_cursor && <MorePosts query={query} cursor={page.next_cursor} />}
  </section>;
}
