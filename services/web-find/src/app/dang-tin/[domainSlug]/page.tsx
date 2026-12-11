import type { Metadata } from "next";
import { notFound } from "next/navigation";
import { PostForm } from "@/components/post-form/PostForm";
import { domainBySlug } from "@/lib/posts";

type Props = { params: Promise<{ domainSlug: string }>; searchParams: Promise<Record<string, string | string[] | undefined>> };

const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

export async function generateMetadata({ params, searchParams }: Props): Promise<Metadata> {
  const domain = domainBySlug((await params).domainSlug);
  if (!domain) return {};
  return { title: `${(await searchParams).sua ? "Sửa tin" : "Đăng tin"}: ${domain.label}`, robots: { index: false } };
}

/** /dang-tin/<slug> posts a new item; /dang-tin/<slug>?sua=<id> edits the owner's post. */
export default async function PostPage({ params, searchParams }: Props) {
  const domain = domainBySlug((await params).domainSlug);
  if (!domain) notFound();
  const edit = (await searchParams).sua;
  if (edit !== undefined && (typeof edit !== "string" || !uuid.test(edit))) notFound();
  // key: switching between create and edit remounts the form with fresh state.
  return <PostForm key={edit ?? "new"} slug={domain.slug} editId={edit} />;
}
