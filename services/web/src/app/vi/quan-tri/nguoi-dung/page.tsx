import type { Metadata } from "next";
import Link from "next/link";
import { formatCount } from "@platform/web-core/adminFormat";
import { BarList } from "@platform/web-core/ui/BarList";
import { DataTable } from "@platform/web-core/ui/DataTable";
import { StatCard } from "@platform/web-core/ui/StatCard";
import { identityStats, listAccounts, settle } from "@/lib/adminStats";
import { formatDateTimeVn } from "@/lib/format";
import { AdminFrame } from "../AdminFrame";
import { d30, parts } from "../ConsoleParts";
import { requireAdmin } from "../admin";
import { methodLabel, who } from "../consoleLabels";

export const dynamic = "force-dynamic";
export const metadata: Metadata = { title: "Người dùng · Quản trị", robots: { index: false, follow: false } };

const PAGE = "/vi/quan-tri/nguoi-dung";
type Search = Promise<Record<string, string | string[] | undefined>>;
const one = (v: string | string[] | undefined) => (typeof v === "string" ? v : "");

function hrefOf(q: string, page: number): string {
  const qs = new URLSearchParams();
  if (q) qs.set("q", q);
  if (page > 1) qs.set("page", String(page));
  const s = qs.toString();
  return s ? `${PAGE}?${s}` : PAGE;
}

/** Account numbers and a read-only lookup by email, login name, display name or account id. */
export default async function AdminUsersPage({ searchParams }: { searchParams: Search }) {
  await requireAdmin();
  const sp = await searchParams;
  const q = one(sp.q).trim().slice(0, 100);
  const n = Number(one(sp.page));
  const page = Number.isInteger(n) && n > 1 && n < 10_000 ? n : 1;
  const [stats, list] = await Promise.all([settle(identityStats(), "admin-identity-stats"), settle(listAccounts(q, page), "admin-accounts")]);

  return (
    <AdminFrame current="users" title="Người dùng">
      {stats.ok ? (
        <>
          <section className="kpis" aria-label="Chỉ số người dùng">
            <StatCard
              label="Tài khoản"
              value={formatCount(stats.data.accounts.total)}
              caption="tổng"
              delta={d30(stats.data.accounts, "tài khoản mới so với 30 ngày trước")}
              parts={parts(stats.data.accounts, (v) => `+${formatCount(v)}`)}
            />
            <StatCard
              label="Khách chưa đăng ký"
              value={formatCount(stats.data.guests.d30)}
              caption="mới 30 ngày"
              delta={d30(stats.data.guests)}
              parts={parts(stats.data.guests, formatCount, true)}
            />
            <StatCard
              label="Lượt đăng nhập"
              value={formatCount(stats.data.sign_ins.d30)}
              caption="30 ngày"
              delta={d30(stats.data.sign_ins)}
              parts={parts(stats.data.sign_ins)}
            />
            <StatCard
              label="Lượt hỏi còn lại"
              value={formatCount(stats.data.credits.outstanding)}
              caption="của mọi tài khoản"
              parts={[
                { label: "Thẻ đang chạy", value: formatCount(stats.data.credits.active_passes) },
                { label: "Dùng 30 ngày", value: formatCount(stats.data.credits.consumed.d30) },
              ]}
            />
            <StatCard
              label="Lá số đã lưu"
              value={formatCount(stats.data.saved_profiles)}
              parts={[{ label: "Link chia sẻ 30 ngày", value: formatCount(stats.data.shares.d30) }]}
            />
          </section>
          <div className="adm-grid">
            <section className="adm-card" aria-labelledby="methods-h">
              <h2 id="methods-h" className="adm-h2">
                Cách đăng nhập <span className="adm-note">một tài khoản có thể có nhiều cách</span>
              </h2>
              <BarList
                label="Cách đăng nhập"
                rows={(["google", "facebook", "password", "email_only"] as const).map((k) => ({
                  label: methodLabel(k),
                  value: stats.data.accounts_by_method[k],
                }))}
              />
            </section>
            <section className="adm-card" aria-labelledby="credits-h">
              <h2 id="credits-h" className="adm-h2">
                Lượt hỏi <span className="adm-note">tặng và mua so với đã dùng</span>
              </h2>
              <BarList
                label="Lượt hỏi"
                tone="jade"
                rows={[
                  { label: "Cấp 30 ngày", value: stats.data.credits.granted.d30 },
                  { label: "Dùng 30 ngày", value: stats.data.credits.consumed.d30 },
                  { label: "Cấp từ trước tới nay", value: stats.data.credits.granted.total ?? 0 },
                  { label: "Dùng từ trước tới nay", value: stats.data.credits.consumed.total ?? 0 },
                ]}
              />
            </section>
          </div>
        </>
      ) : (
        <p className="adm-error">Số liệu người dùng: {stats.error}</p>
      )}

      <section className="adm-card" aria-labelledby="accounts-h">
        <h2 id="accounts-h" className="adm-h2">
          Tìm tài khoản
        </h2>
        <form method="get" action={PAGE} className="adm-search" role="search">
          <div className="field">
            <label htmlFor="u-q">Email, tên đăng nhập, tên hiển thị hoặc mã tài khoản</label>
            <input id="u-q" name="q" type="search" className="in" maxLength={100} defaultValue={q} autoComplete="off" />
          </div>
          <button type="submit" className="tag">
            Tìm
          </button>
        </form>
        {!list.ok ? (
          <p className="adm-error">{list.error}</p>
        ) : (
          <>
            <DataTable
              caption={q ? `Tài khoản khớp “${q}”` : "Tài khoản mới nhất"}
              rowKey={(a) => a.id}
              rows={list.data.items}
              empty={q ? "Không có tài khoản nào khớp." : "Chưa có tài khoản nào."}
              columns={[
                { key: "who", label: "Tài khoản", render: (a) => <Link href={`${PAGE}/${a.id}`}>{who(a)}</Link> },
                { key: "email", label: "Email", render: (a) => a.email ?? "—" },
                { key: "methods", label: "Đăng nhập bằng", render: (a) => (a.methods.length ? a.methods.map(methodLabel).join(", ") : "—") },
                { key: "balance", label: "Lượt", align: "end", render: (a) => formatCount(a.balance) },
                { key: "created", label: "Tạo lúc", render: (a) => formatDateTimeVn(a.created_at) },
                { key: "last", label: "Đăng nhập gần nhất", render: (a) => (a.last_sign_in_at ? formatDateTimeVn(a.last_sign_in_at) : "—") },
              ]}
            />
            <p className="adm-pager">
              {page > 1 ? <Link href={hrefOf(q, page - 1)}>‹ Trang trước</Link> : <span />}
              {list.data.has_more && <Link href={hrefOf(q, page + 1)}>Trang sau ›</Link>}
            </p>
          </>
        )}
      </section>
    </AdminFrame>
  );
}
