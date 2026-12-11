import type { Metadata } from "next";
import Link from "next/link";
import { formatCount, formatMicroUsd } from "@platform/web-core/adminFormat";
import { BarList } from "@platform/web-core/ui/BarList";
import { DataTable } from "@platform/web-core/ui/DataTable";
import { StatCard } from "@platform/web-core/ui/StatCard";
import { readingDashboard, settle, type ReadingDashboard } from "@/lib/adminStats";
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
import { AdminFrame } from "../AdminFrame";
import { d30, parts } from "../ConsoleParts";
import { requireAdmin } from "../admin";
import { unansweredTotal } from "../consoleLabels";
import { KIND_LABEL, RATING_LABEL, SOURCE_LABEL, percent, seconds } from "./labels";

export const dynamic = "force-dynamic";
export const metadata: Metadata = { title: "Hỏi đáp · Quản trị", robots: { index: false, follow: false } };

type Search = Promise<Record<string, string | string[] | undefined>>;
const PAGE = "/vi/quan-tri/hoi-dap";
const KEYS = ["from", "to", "topic", "source", "kind", "status", "q"] as const;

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
    status: one(sp.status) === "unanswered" ? "unanswered" : "",
    q: one(sp.q).slice(0, 200),
    page: Number.isInteger(page) && page > 1 ? page : 1,
  };
}

function hrefOf(f: AdminQaFilter, page: number): string {
  const qs = new URLSearchParams();
  for (const k of KEYS) if (f[k]) qs.set(k, f[k] as string);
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

/** Q&A numbers of the last 30 days from the dashboard API: KPIs, topics, kinds and the LLM providers. */
function Overview({ d }: { d: ReadingDashboard }) {
  const waiting = unansweredTotal(d.unanswered);
  return (
    <>
      <section className="kpis" aria-label="Chỉ số hỏi đáp">
        <StatCard label="Câu hỏi" value={formatCount(d.questions.d30)} caption="30 ngày" delta={d30(d.questions)} parts={parts(d.questions, formatCount, true)} />
        <StatCard label="Hỏi thêm" value={formatCount(d.follow_ups.d30)} caption="30 ngày" delta={d30(d.follow_ups)} parts={parts(d.follow_ups)} />
        <StatCard label="Đã trả lời" value={formatCount(d.answered.d30)} caption="30 ngày" delta={d30(d.answered)} parts={parts(d.answered)} />
        <StatCard
          label="Chưa trả lời"
          href={`${PAGE}?status=unanswered`}
          value={formatCount(waiting)}
          caption="câu đang chờ"
          tone={waiting ? "alert" : undefined}
          parts={[
            { label: "Lỗi", value: formatCount(d.unanswered.failed) },
            { label: "Từ chối 30 ngày", value: formatCount(d.unanswered.refused_d30) },
          ]}
        />
        <StatCard
          label="Thời gian trả lời"
          value={seconds(d.latency_ms_d7.p95)}
          caption="p95, 7 ngày"
          parts={[{ label: "Trung bình", value: seconds(d.latency_ms_d7.avg) }]}
        />
        <StatCard
          label="Chi phí LLM"
          value={formatMicroUsd(d.llm.cost_micro_usd.d30)}
          caption="30 ngày"
          delta={{ ...d30(d.llm.cost_micro_usd), goodWhen: "down" }}
          parts={[
            { label: "Hôm nay", value: formatMicroUsd(d.llm.cost_micro_usd.today) },
            { label: "Lượt gọi", value: formatCount(d.llm.requests.d30) },
          ]}
        />
      </section>
      <div className="adm-grid">
        <section className="adm-card" aria-labelledby="topics-h">
          <h2 id="topics-h" className="adm-h2">
            Theo chủ đề <span className="adm-note">30 ngày</span>
          </h2>
          <BarList label="Theo chủ đề, 30 ngày" empty="Chưa có câu hỏi." rows={d.by_topic_d30.map((t) => ({ label: topicLabel(t.topic) || t.topic, value: t.count }))} />
        </section>
        <section className="adm-card" aria-labelledby="kinds-h">
          <h2 id="kinds-h" className="adm-h2">
            Theo loại <span className="adm-note">30 ngày</span>
          </h2>
          <BarList
            label="Theo loại, 30 ngày"
            tone="jade"
            rows={ADMIN_KINDS.map((k) => ({ label: KIND_LABEL[k], value: d.by_kind_d30[k] }))}
          />
        </section>
        <section className="adm-card adm-span" aria-labelledby="llm-h">
          <h2 id="llm-h" className="adm-h2">
            Nhà cung cấp LLM <span className="adm-note">30 ngày, ngày theo UTC</span>
          </h2>
          <DataTable
            caption="Nhà cung cấp LLM, 30 ngày"
            hideCaption
            rowKey={(p) => p.provider}
            rows={d.llm.by_provider_d30}
            empty="Chưa gọi LLM lần nào."
            columns={[
              { key: "p", label: "Nhà cung cấp", render: (p) => p.provider },
              { key: "r", label: "Lượt gọi", align: "end", render: (p) => formatCount(p.requests) },
              { key: "i", label: "Token vào", align: "end", render: (p) => formatCount(p.prompt_tokens) },
              { key: "o", label: "Token ra", align: "end", render: (p) => formatCount(p.completion_tokens) },
              { key: "c", label: "Chi phí", align: "end", render: (p) => formatMicroUsd(p.cost_micro_usd) },
              { key: "x", label: "Hết hạn mức tới", render: (p) => (p.exhausted_until ? formatDateTimeVn(p.exhausted_until) : "—") },
            ]}
          />
        </section>
      </div>
    </>
  );
}

/** The owner's review of Hỏi thầy: numbers, filters with a text search, the list; each entry opens its thread. */
export default async function AdminQaPage({ searchParams }: { searchParams: Search }) {
  const { accountId } = await requireAdmin();
  const f = filterOf(await searchParams);
  const [data, dash] = await Promise.all([load(accountId, f), settle(readingDashboard(accountId), "admin-reading-dashboard")]);
  const waiting = dash.ok ? unansweredTotal(dash.data.unanswered) : undefined;
  const all = { ...f, status: "" };

  return (
    <AdminFrame current="qa" title="Hỏi đáp" badges={{ qa: waiting }}>
      {dash.ok ? <Overview d={dash.data} /> : <p className="adm-error">Số liệu 30 ngày: {dash.error}</p>}

      <h2 className="adm-h2">Các cuộc trò chuyện</h2>
      <nav className="adm-tabs-filter" aria-label="Lọc theo trạng thái">
        {f.status ? <Link href={hrefOf(all, 1)}>Tất cả</Link> : <span aria-current="page">Tất cả</span>}
        {f.status ? (
          <span aria-current="page">Chưa trả lời{waiting !== undefined ? ` (${formatCount(waiting)})` : ""}</span>
        ) : (
          <Link href={hrefOf({ ...f, status: "unanswered" }, 1)}>Chưa trả lời{waiting !== undefined ? ` (${formatCount(waiting)})` : ""}</Link>
        )}
      </nav>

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
        {f.status && <input type="hidden" name="status" value={f.status} />}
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
    </AdminFrame>
  );
}
