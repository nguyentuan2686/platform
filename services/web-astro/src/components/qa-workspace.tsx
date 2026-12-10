"use client";
import { useEffect, useRef, useState, type FormEvent } from "react";
import Link from "next/link";
import { api, message, requestProblem } from "@/lib/client";
import { readSseStream } from "@platform/web-core/sse";

const topics = [
  ["TinhCach","Tính cách"], ["TinhDuyen","Tình duyên"], ["SuNghiep","Sự nghiệp"], ["TaiLoc","Tài lộc"],
  ["SucKhoe","Sức khỏe"], ["GiaDao","Gia đạo"], ["VanNam","Vận trình"],
] as const;
type Entry = { reading_id: string; topic: string; status: string; kind: "FREE" | "PAID"; follow_ups_left: number; created_at: string };
type Detail = Entry & { messages: { seq: number; question: string; answer: string | null }[]; disclaimer: string; notice?: string };
type Quota = { limit: number; used: number; remaining: number };
type Sent = { path: string; body: object; question: string; follow: boolean };
const statuses: Record<string, string> = { ANSWERED: "Đã trả lời", RETRYING: "Đang thử lại", PENDING: "Đang chờ",
  REFUNDED: "Đã hoàn lượt", REFUSED: "Từ chối", FAILED: "Gián đoạn", REFUND_PENDING: "Đang hoàn lượt" };

export function QaWorkspace({ chartUrl, accountUrl }: { chartUrl: string; accountUrl: string }) {
  const [topic, setTopic] = useState("TinhCach"), [kind, setKind] = useState<"FREE" | "PAID">("FREE");
  const [question, setQuestion] = useState(""), [answer, setAnswer] = useState(""), [notice, setNotice] = useState("");
  const [disclaimer, setDisclaimer] = useState(""), [error, setError] = useState(""), [busy, setBusy] = useState(false);
  const [history, setHistory] = useState<Entry[]>([]), [quota, setQuota] = useState<Quota>();
  const [current, setCurrent] = useState<Detail>(), [retry, setRetry] = useState<Sent>();
  const active = useRef<AbortController | undefined>(undefined);

  function refresh(signal?: AbortSignal) {
    return Promise.allSettled([api<{ readings: Entry[] }>("qa/readings", "GET", undefined, signal), api<Quota>("qa/free-quota", "GET", undefined, signal)])
      .then(([items, cap]) => {
        if (signal?.aborted) return;
        if (items.status === "fulfilled") setHistory(items.value.readings);
        if (cap.status === "fulfilled") setQuota(cap.value);
      });
  }
  useEffect(() => {
    const controller = new AbortController();
    void refresh(controller.signal);
    return () => { controller.abort(); active.current?.abort(); };
  }, []);

  async function send(payload: Sent) {
    const controller = new AbortController();
    active.current = controller;
    setBusy(true); setError(""); setAnswer(""); setNotice(""); setRetry(undefined);
    if (!payload.follow) { setCurrent(undefined); setDisclaimer(""); }
    let id = "", complete = false;
    try {
      const response = await fetch("/api/" + payload.path, {
        method: "POST", headers: { "Content-Type": "application/json", Accept: "text/event-stream, application/problem+json" },
        body: JSON.stringify(payload.body), signal: controller.signal,
      });
      if (!response.ok) throw await requestProblem(response);
      if (!response.body) throw new Error("Missing Q&A body");
      await readSseStream(response.body, (event) => {
        const data = event.data as { reading_id?: string; text?: string; disclaimer?: string; note?: string };
        if (event.event === "meta") id = data.reading_id ?? "";
        else if (event.event === "delta" && typeof data.text === "string") setAnswer((previous) => previous + data.text);
        else if (["done","refused","queued","busy"].includes(event.event)) {
          complete = true;
          setDisclaimer(data.disclaimer ?? "");
          setNotice(data.note ?? data.text ?? "");
        }
      });
      if (!complete) throw new Error("Incomplete Q&A stream");
      setQuestion("");
      if (id) {
        const result = await api<Detail>("qa/readings/" + id, "GET", undefined, controller.signal).catch(() => undefined);
        if (result) { setCurrent(result); setAnswer(""); }
      }
      await refresh(controller.signal);
    } catch (error) {
      // catch-ok: browser code; the error is shown with a retry
      if (controller.signal.aborted) return;
      setError(message(error));
      setRetry(payload);
    } finally {
      if (!controller.signal.aborted) setBusy(false);
    }
  }

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (busy) return;
    const follow = Boolean(current?.follow_ups_left);
    const path = follow && current ? "qa/readings/" + current.reading_id + "/follow-ups" : "qa/readings";
    const body = follow ? { message_id: crypto.randomUUID(), question }
      : { reading_id: crypto.randomUUID(), kind, topic, question, lang: "vi" };
    void send({ path, body, question, follow });
  }
  async function load(entry: Entry) {
    setError(""); setNotice(""); setAnswer(""); setRetry(undefined);
    try {
      const detail = await api<Detail>("qa/readings/" + entry.reading_id);
      setCurrent(detail); setDisclaimer(detail.disclaimer); setNotice(detail.notice ?? "");
    } catch (error) { setError(message(error)); /* catch-ok: browser code; the error is shown to the user */ }
  }
  function reset() { setCurrent(undefined); setAnswer(""); setQuestion(""); setNotice(""); setDisclaimer(""); setRetry(undefined); setError(""); }
  return <div className="workspace-grid">
    <section className="panel stack">
      <h2>{current?.follow_ups_left ? "Hỏi tiếp" : "Đặt câu hỏi"}</h2>
      {quota && <p>Còn {quota.remaining}/{quota.limit} lượt hỏi miễn phí hôm nay.</p>}
      <form onSubmit={submit} className="form-stack">
        {!current?.follow_ups_left && <><label>Chủ đề<select value={topic} onChange={(event) => setTopic(event.target.value)}>
          {topics.map(([key, title]) => <option value={key} key={key}>{title}</option>)}</select></label>
          <label>Loại câu hỏi<select value={kind} onChange={(event) => setKind(event.target.value as "FREE" | "PAID")}>
            <option value="FREE">Hỏi miễn phí</option><option value="PAID">Dùng một lượt hỏi</option></select></label></>}
        <label>Câu hỏi<textarea required minLength={5} maxLength={500} value={question} onChange={(event) => setQuestion(event.target.value)} /></label>
        <button className="button" disabled={busy}>{busy ? "Đang trả lời…" : "Gửi câu hỏi"}</button>
      </form>
      <div className="action-row"><Link href={chartUrl} className="button secondary">Hồ sơ sinh</Link>
        <Link href={accountUrl} className="button secondary">Tài khoản và lượt hỏi</Link></div>
      <details><summary>Lịch sử hỏi đáp</summary>{history.length ? <ul className="history">{history.map((entry) => <li key={entry.reading_id}>
        <button disabled={busy} onClick={() => void load(entry)}>{topics.find(([key]) => key === entry.topic)?.[1] ?? entry.topic} · {statuses[entry.status] ?? entry.status}
          <span className="hint"> · {new Date(entry.created_at).toLocaleDateString("vi")}</span></button>
      </li>)}</ul> : <p>Bạn chưa có câu hỏi nào.</p>}</details>
    </section>
    <section className="panel stack" aria-live="polite"><h2>Người Giữ Sao</h2>
      {!answer && !notice && !current && !error && <p>Ta có thể cùng bạn xem lại các dữ kiện trong bản đồ sao của mình.</p>}
      {current?.messages.map(({ seq, question, answer }) => <div key={seq}><h3>{question}</h3>{answer && <p className="answer reading-copy">{answer}</p>}</div>)}
      {answer && <p className="answer reading-copy">{answer}</p>}
      {notice && <p className="notice">{notice}</p>}
      {error && <p className="form-error" role="alert">{error}</p>}
      {disclaimer && <p className="disclaimer">{disclaimer}</p>}
      <div className="action-row">{retry && <button className="button secondary" type="button" disabled={busy} onClick={() => void send(retry)}>Thử lại yêu cầu này</button>}
        {(current || notice) && <button className="button secondary" type="button" disabled={busy} onClick={reset}>Câu hỏi mới</button>}</div>
    </section>
  </div>;
}
