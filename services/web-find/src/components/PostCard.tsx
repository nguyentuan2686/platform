import Link from "next/link";
import { formatDate, sideLabel, statusLabels, type PostSummary } from "@/lib/posts";

/** One row of a post list: thumbnail, side badge, title, province and date (links to the detail page). */
export function PostCard({ post, provinceName }: { post: PostSummary; provinceName?: string }) {
  return <li className="post-card">
    <Link href={`/tin/${post.id}`}>
      {post.thumbnail_image_id
        // eslint-disable-next-line @next/next/no-img-element -- served by the BFF; already resized by find-svc
        ? <img className="thumb" src={`/api/images/${post.thumbnail_image_id}`} alt={`Ảnh: ${post.title}`} loading="lazy" width={72} height={72} />
        : <span className="thumb" aria-hidden="true" />}
      <span className="post-card-body">
        <span className="post-card-title"><span className={`badge side-${post.side.toLowerCase()}`}>{sideLabel(post.domain, post.side)}</span> {post.title}</span>
        <span className="muted">
          {[provinceName ?? post.province_new, formatDate(post.created_at)].filter(Boolean).join(" · ")}
          {post.status !== "OPEN" ? ` · ${statusLabels[post.status]}` : ""}
        </span>
      </span>
    </Link>
  </li>;
}
