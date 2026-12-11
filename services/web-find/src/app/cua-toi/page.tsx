import type { Metadata } from "next";
import Link from "next/link";
import { readMine, readPost, readProvinceNames } from "@/lib/findServer";
import { domainInfo, formatDate, sideLabel, statusLabels } from "@/lib/posts";

export const metadata: Metadata = { title: "Tin của tôi" };

export default async function MyPosts() {
  const result = await readMine();
  if ("error" in result) {
    return <section className="panel">
      <h1>Tin của tôi</h1>
      {result.error === "session"
        ? <p>Bạn cần <Link href="/dang-nhap">đăng nhập</Link> để xem tin của mình.</p>
        : <p className="form-error" role="alert">Dịch vụ tạm thời gián đoạn. Bạn có thể thử lại.</p>}
    </section>;
  }
  const posts = result.data.items;
  // The list rows carry no expiry; the owner's own detail reads give it (a few posts per owner in M1).
  const [details, names] = await Promise.all([
    Promise.all(posts.map((p) => readPost(p.id))),
    readProvinceNames(posts.flatMap((p) => (p.province_new ? [p.province_new] : []))),
  ]);
  return <section className="panel">
    <h1>Tin của tôi</h1>
    {posts.length === 0 && <p className="muted">Bạn chưa đăng tin nào.</p>}
    {posts.length > 0 && <ul className="post-list mine">
      {posts.map((post, i) => {
        const detail = details[i];
        const expires = "data" in detail ? detail.data.expires_at : undefined;
        return <li key={post.id} className="post-card">
          <Link href={`/tin/${post.id}`}>
            <span className="post-card-body">
              <span className="post-card-title"><span className={`badge side-${post.side.toLowerCase()}`}>{sideLabel(post.domain, post.side)}</span> {post.title}</span>
              <span className="muted">
                {[domainInfo(post.domain).label, post.province_new && (names.get(post.province_new) ?? post.province_new)].filter(Boolean).join(" · ")}
              </span>
              <span className={`status status-${post.status.toLowerCase()}`}>
                {statusLabels[post.status]}{expires && post.status === "OPEN" ? ` · hết hạn ${formatDate(expires)}` : ""}
                {expires && post.status === "EXPIRED" ? ` từ ${formatDate(expires)}` : ""}
              </span>
            </span>
          </Link>
        </li>;
      })}
    </ul>}
  </section>;
}
