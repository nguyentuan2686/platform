import type { Metadata } from "next";
import Link from "next/link";
import { logRefusalOrThrow } from "@/lib/degrade";
import { formatDateTimeVn } from "@/lib/format";
import { UpstreamProblem, UpstreamValidation } from "@/lib/http";
import {
  ADMIN_KINDS,
  ADMIN_SOURCES,
  adminQaStats,
  listAdminQa,
  type AdminQaFilter,
  type AdminQaList,
  type AdminQaStats,
  type AdminQaWindow,
} from "@/lib/qaAdmin";
import { TOPICS, topicLabel } from "@/lib/topics";
import { requireAdmin } from "../admin";
import { KIND_LABEL, RATING_LABEL, SOURCE_LABEL, percent, seconds } from "./labels";

export const dynamic = "force-dynamic";
export const metadata: Metadata = { title: "Hỏi đáp · Quản trị", robots: { index: false, follow: false } };

type Search = Promise<Record<string, string | string[] | undefined>>;
const PAGE = "/vi/quan-tri/hoi-dap";

const one = (v: string | string[] | undefined): string => (typeof v === "string" ? v.trim() : "");

/** The filters of the URL; anything malformed is left for reading-tuvi to refuse (400 → a message). */
function filterOf(sp: Record<string, string | string[] | undefined>): AdminQaFilter {
  const page = Number(one(sp.page));
  return {
    from: one(sp.from),
    to: one(sp.to),
    topic: one(sp.topic),
    source: one(sp.source),
    kind: one(sp.kind),
    q: one(sp.q).slice(0, 200),
    page: Number.isInteger(page) && page > 1 ? page : 1,
  };
}

function hrefOf(f: AdminQaFilter, page: number): string {
  const qs = new URLSearchParams();
  for (const k of ["from", "to", "topic", "source", "kind", "q"] as const) if (f[k]) qs.set(k, f[k] as string);
  if (page > 1) qs.set("page", String(page));
  const s = qs.toString();
  return s ? `${PAGE}?${s}` : PAGE;
}

type Loaded = { list: AdminQaList; stats: AdminQaStats } | { error: string };

async function load(accountId: string, f: AdminQaFilter): Promise<Loaded> {
  try {
    const [list, stats] = await Promise.all([listAdminQa(accountId, f), adminQaStats(accountId)]);
    return { list, stats };
  } catch (e) {
    if (e instanceof UpstreamValidation) return { error: "Bộ lọc không hợp lệ (khoảng ngày tối đa 92 ngày)." };
    logRefusalOrThrow(e, "admin-qa-list");
    if (e instanceof UpstreamProblem && e.status === 401) return { error: "reading-tuvi từ chối admin token." };
    return { error: "reading-tuvi chưa trả lời, thử lại sau." };
  }
}

function Window({ title, w }: { title: string; w: AdminQaWindow }) {
  return (
    <div className="qa-stat">
      <p className="t">
        <b>{title}</b>: {w.total} câu · từ chối {percent(w.refusal_rate)}
      </p>
      <p className="s">
        {ADMIN_SOURCES.filter((s) => w.by_source[s] > 0)
          .map((s) => `${SOURCE_LABEL[s]} ${w.by_source[s]}`)
          .join(" · ") || "Chưa có câu hỏi"}
      </p>
      <p className="s">
        Thời gian trả lời: trung bình {seconds(w.avg_latency_ms)}, p95 {seconds(w.p95_latency_ms)}
      </p>
    </div>
  );
}

/** The owner's review of Hỏi thầy: stats, filters with a text search, the list; each entry opens its thread. */
export default async function AdminQaPage({ searchParams }: { searchParams: Search }) {
  const { accountId } = await requireAdmin();
  const f = filterOf(await searchParams);
  const data = await load(accountId, f);

  return (
    <main className="admin">
      <nav className="admin-tabs" aria-label="Mục quản trị">
        <Link href="/vi/quan-tri">Thanh toán</Link>
        <span aria-current="page">Hỏi đáp</span>
      </nav>
      <h1 className="h-display">Hỏi đáp</h1>

      {"error" in data ? (
        <p className="field-error" role="alert">
          {data.error}
        </p>
      ) : (
        <section className="qa-stats" aria-label="Thống kê">
          <Window title="Hôm nay" w={data.stats.today} />
          <Window title="7 ngày qua" w={data.stats.week} />
        </section>
      )}

      <form method="get" action={PAGE} className="qa-filter">
        <div className="field qa-filter-q">
          <label htmlFor="qa-q">Tìm trong câu hỏi và trả lời</label>
          <input id="qa-q" name="q" type="search" className="in" maxLength={200} defaultValue={f.q} />
        </div>
        <div className="field">
          <label htmlFor="qa-from">Từ ngày</label>
          <input id="qa-from" name="from" type="date" className="in" defaultValue={f.from || ("list" in data ? data.list.from : "")} />
        </div>
        <div className="field">
          <label htmlFor="qa-to">Đến ngày</label>
          <input id="qa-to" name="to" type="date" className="in" defaultValue={f.to || ("list" in data ? data.list.to : "")} />
        </div>
        <div className="field">
          <label htmlFor="qa-topic">Chủ đề</label>
          <select id="qa-topic" name="topic" className="in" defaultValue={f.topic}>
            <option value="">Tất cả</option>
            {TOPICS.map((t) => (
              <option key={t.code} value={t.code}>
                {t.label}
              </option>
            ))}
          </select>
        </div>
        <div className="field">
          <label htmlFor="qa-source">Nguồn trả lời</label>
          <select id="qa-source" name="source" className="in" defaultValue={f.source}>
            <option value="">Tất cả</option>
            {ADMIN_SOURCES.map((s) => (
              <option key={s} value={s}>
                {SOURCE_LABEL[s]}
              </option>
            ))}
          </select>
        </div>
        <div className="field">
          <label htmlFor="qa-kind">Loại câu hỏi</label>
          <select id="qa-kind" name="kind" className="in" defaultValue={f.kind}>
            <option value="">Tất cả</option>
            {ADMIN_KINDS.map((k) => (
              <option key={k} value={k}>
                {KIND_LABEL[k]}
              </option>
            ))}
          </select>
        </div>
        <button type="submit" className="tag">
          Lọc
        </button>
      </form>

      {"list" in data && (
        <>
          <p className="fine">
            {data.list.total} cuộc hỏi đáp
            {data.list.search &&
              ` khớp trong ${data.list.search.scanned} cuộc gần nhất đã quét` +
                (data.list.search.truncated ? ` (chỉ quét tối đa ${data.list.search.limit}; thu hẹp khoảng ngày để tìm thêm)` : "")}
            .
          </p>
          {data.list.items.length === 0 ? (
            <p className="fine">Không có cuộc hỏi đáp nào.</p>
          ) : (
            <ul className="admin-list">
              {data.list.items.map((it) => (
                <li key={it.reading_id} className="admin-item">
                  <Link href={`${PAGE}/${it.reading_id}`} className="qa-item-link">
                    <span className="t">
                      <b>{topicLabel(it.topic) || it.topic}</b> · {KIND_LABEL[it.kind]} · {SOURCE_LABEL[it.source]}
                      {it.provider && it.source === "llm" ? ` (${it.provider})` : ""} · {it.turns} lượt
                      {it.rating && <span className={`qa-rating qa-rating-${it.rating}`}> · {RATING_LABEL[it.rating]}</span>}
                    </span>
                    <span className="s">{formatDateTimeVn(it.created_at)}</span>
                    <span className="s qa-first">{it.first_question ?? "(không đọc được)"}</span>
                  </Link>
                </li>
              ))}
            </ul>
          )}
          <p className="qa-pager">
            {data.list.page > 1 && <Link href={hrefOf(f, data.list.page - 1)}>‹ Trang trước</Link>}
            {data.list.has_more && <Link href={hrefOf(f, data.list.page + 1)}>Trang sau ›</Link>}
          </p>
        </>
      )}
    </main>
  );
}
