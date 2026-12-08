// Hỏi thầy eval harness (spec: docs/superpowers/specs/2026-12-07-qa-quality-loop-design.md).
// Asks every question in questions.vi.jsonl as a FREE question against a LOCAL stack (never prod), runs the rule
// checks (and an optional LLM judge), attaches the captured prompt and raw model output of each answer (when the stack
// runs with tools/qa-eval/compose.eval.yml), and writes runs/<stamp>.json and runs/latest.md. The headline score is the
// strict rubric a human judge fills in afterwards (score.mjs, judgments/*.jsonl); the rule checks stay secondary.
// Synthetic charts only (charts.json); no real user data.
//
// Env: IDENTITY_URL (http://localhost:8084), READING_URL (http://localhost:8083), INTERNAL_API_TOKEN,
//      CAPTURE_DIR (./captures, the host side of the reading-tuvi capture mount),
//      JUDGE_GEMINI_API_KEY (optional; an eval-only key, never the prod key), JUDGE_MODEL (gemini-2.5-flash),
//      ONLY (comma-separated ids or group prefixes, e.g. "td,mm01"), PAUSE_MS (between model calls, 4000).
// A case may carry "followUps": [{"question": ..., "expect": {...}}]; each is asked on the same reading once the first
// answer came from the model, and reported as "<id>.<n>".
import { readFileSync, writeFileSync, mkdirSync, readdirSync, existsSync, statSync } from "node:fs";
import { randomUUID } from "node:crypto";

const DIR = new URL(".", import.meta.url).pathname.replace(/^\/([A-Za-z]:)/, "$1");
const IDENTITY = process.env.IDENTITY_URL ?? "http://localhost:8084";
const READING = process.env.READING_URL ?? "http://localhost:8083";
const TOKEN = process.env.INTERNAL_API_TOKEN ?? "local-test-internal-token";
const CAPTURE_DIR = process.env.CAPTURE_DIR ?? `${DIR}/captures`;
const JUDGE_KEY = process.env.JUDGE_GEMINI_API_KEY ?? "";
const JUDGE_MODEL = process.env.JUDGE_MODEL ?? "gemini-2.5-flash";
const ONLY = (process.env.ONLY ?? "").split(",").filter(Boolean);
const PAUSE_MS = Number(process.env.PAUSE_MS ?? 4000);
const YEAR = 2026;

const charts = JSON.parse(readFileSync(`${DIR}/charts.json`, "utf8"));
const allCases = readFileSync(`${DIR}/questions.vi.jsonl`, "utf8")
  .split("\n").filter((l) => l.trim()).map((l) => JSON.parse(l));
// the chart of a case is fixed by its place in the whole file, so a subset run asks on the same chart
const cases = allCases
  .map((c, i) => ({ ...c, chartIndex: i % charts.length }))
  .filter((c) => ONLY.length === 0 || ONLY.some((o) => c.id === o || c.id.startsWith(o)));

const VERDICT = /(rất thuận|nhiều trắc trở|trắc trở|thuận lợi|thuận|bình ổn|ở mức bình|bình)/i;
const sleep = (ms) => new Promise((res) => setTimeout(res, ms));

async function call(method, url, body, session) {
  const headers = { "X-Internal-Token": TOKEN, "Content-Type": "application/json" };
  if (session) headers.Authorization = `Bearer ${session}`;
  const res = await fetch(url, { method, headers, body: body ? JSON.stringify(body) : undefined });
  return { status: res.status, text: await res.text() };
}

async function newSubject(chart) {
  const g = await call("POST", `${IDENTITY}/guests`);
  if (g.status !== 201) throw new Error(`POST /guests ${g.status}`);
  const session = JSON.parse(g.text).session_token;
  const birth = { birth: `${chart.date}T${chart.time}`, zone: "Asia/Ho_Chi_Minh", gender: chart.gender };
  const p = await call("PUT", `${IDENTITY}/me/profile`, { label: chart.id, birth, calendar: "VN" }, session);
  if (p.status !== 200) throw new Error(`PUT /me/profile ${p.status}: ${p.text}`);
  return session;
}

function parseSse(text) {
  const events = [];
  for (const block of text.split(/\n\n+/)) {
    const name = /^event: ?(.*)$/m.exec(block)?.[1];
    const data = /^data: ?(.*)$/m.exec(block)?.[1];
    if (name) events.push({ name, data: data ? JSON.parse(data) : null });
  }
  return events;
}

/**
 * The prompt and raw model output the stack captured for this message, if any: the newest capture of the reading
 * (a declined follow-up frees its seq, so the next one reuses it and seq alone is not enough).
 */
function captured(readingId, seq) {
  if (!existsSync(CAPTURE_DIR)) return {};
  const files = readdirSync(CAPTURE_DIR)
    .filter((f) => f.startsWith(`${readingId}-`) && (seq > 0 || f === `${readingId}-0.json`))
    .map((f) => ({ f, t: statSync(`${CAPTURE_DIR}/${f}`).mtimeMs }))
    .sort((a, b) => b.t - a.t);
  if (!files.length) return {};
  const c = JSON.parse(readFileSync(`${CAPTURE_DIR}/${files[0].f}`, "utf8"));
  return { prompt: c.messages, raw: c.raw, attempts: c.attempts, provider: c.provider };
}

function outcome(r, readingId, seq) {
  if (r.status !== 200) return { reading_id: readingId, seq, status: r.status, error: r.text.slice(0, 300) };
  const ev = parseSse(r.text);
  const meta = ev.find((e) => e.name === "meta")?.data ?? {};
  const done = ev.find((e) => e.name === "done")?.data;
  const refused = ev.find((e) => e.name === "refused")?.data;
  const answer = ev.filter((e) => e.name === "delta").map((e) => e.data.text).join(" ").trim();
  return {
    reading_id: readingId,
    seq,
    status: 200,
    topic: meta.effective_topic ?? meta.topic ?? null,
    outcome: done ? "done" : refused ? "refused" : ev.at(-1)?.name ?? "none",
    source: done?.source ?? null,
    refusal: refused?.reason ?? null,
    answer: answer || refused?.text || "",
    ...captured(readingId, seq),
  };
}

async function ask(session, c) {
  const readingId = randomUUID();
  const body = { reading_id: readingId, kind: "FREE", topic: c.chip, question: c.question, lang: "vi" };
  return outcome(await call("POST", `${READING}/tuvi/qa/readings`, body, session), readingId, 0);
}

async function followUp(session, readingId, seq, question) {
  const body = { message_id: randomUUID(), question };
  return outcome(await call("POST", `${READING}/tuvi/qa/readings/${readingId}/follow-ups`, body, session), readingId, seq);
}

function sentences(text) {
  return text.split(/(?<=[.!?…])\s+/).map((s) => s.trim().toLowerCase()).filter((s) => s.length > 20);
}

function yearsMentioned(text, years) {
  return years.every((y) =>
    text.includes(String(y)) || (y === YEAR && /năm nay/i.test(text)) || (y === YEAR + 1 && /năm sau|sang năm/i.test(text)));
}

// a sentence of 10+ words whose word pairs are 50% in the thread's earlier sentences, sentences naming other years
// left out (as ThreadRepeat in reading-tuvi)
function pairs(s) {
  const w = s.toLowerCase().match(/[\p{L}\p{N}]+/gu) ?? [];
  const nums = [...new Set(w.filter((x) => /^\d+$/.test(x)))].sort().join(",");
  return { n: w.length, nums, set: new Set(w.slice(1).map((x, i) => `${w[i]} ${x}`)) };
}

export function repeatsThread(answer, thread) {
  const before = thread.flatMap((t) => t.split(/[.!?\n]+/)).map(pairs).filter((p) => p.set.size > 0);
  return answer.split(/[.!?\n]+/).map(pairs).some((p) => {
    if (p.n < 10) return false;
    const said = new Set(before.filter((b) => !p.nums || !b.nums || p.nums === b.nums).flatMap((b) => [...b.set]));
    return [...p.set].filter((x) => said.has(x)).length / p.set.size >= 0.5;
  });
}

function rules(e, r, thread = []) {
  const checks = [];
  const add = (name, pts, ok, note = "") => checks.push({ name, pts, ok, note });
  if (r.status !== 200) {
    add("http", 100, false, `${r.status} ${r.error}`);
    return checks;
  }
  if (e.refusal) {
    add("refuses off-topic", 70, r.outcome === "refused", r.outcome);
    add("gentle refusal text", 30, r.answer.length > 20 && !/lỗi|error/i.test(r.answer));
    return checks;
  }
  add("not refused", 20, r.outcome === "done", r.refusal ?? r.outcome);
  if (e.topic) add("right topic", 20, r.topic === e.topic, `got ${r.topic}`);
  add("verdict word", 15, !e.verdict || VERDICT.test(r.answer));
  add("years named", 10, !e.years?.length || yearsMentioned(r.answer, e.years));
  const s = sentences(r.answer);
  add("no repeated sentence", 10, new Set(s).size === s.length);
  if (thread.length) add("no sentence from the thread", 10, !repeatsThread(r.answer, thread));
  add("length 200-1400", 5, r.answer.length >= 200 && r.answer.length <= 1400, `${r.answer.length} chars`);
  add("model answer (not fallback)", 0, r.source === "llm", r.source ?? "");
  return checks;
}

async function judge(question, e, r) {
  if (!JUDGE_KEY || e.refusal || r.outcome !== "done") return null;
  const prompt = `Bạn chấm câu trả lời của một ứng dụng xem tử vi (nhân vật Lão Thiên Cơ, xưng "ta", gọi "con").
Câu hỏi: «${question}»
Câu trả lời: «${r.answer}»
Chấm 0-5 cho từng tiêu chí và trả về JSON {"answers_question":n,"concrete":n,"tone":n,"note":"<=20 từ"}:
- answers_question: trả lời đúng điều được hỏi (năm, việc, người được hỏi), không lạc sang chuyện khác.
- concrete: có kết luận rõ (thuận/trắc trở, có/không, khi nào), có dẫn sao/cung của lá số, không chung chung.
- tone: tự nhiên, ấm, ngắn gọn, không lặp ý, không dọa, không hứa chắc chắn.`;
  const url = `https://generativelanguage.googleapis.com/v1beta/models/${JUDGE_MODEL}:generateContent?key=${JUDGE_KEY}`;
  const res = await fetch(url, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ contents: [{ parts: [{ text: prompt }] }], generationConfig: { responseMimeType: "application/json", temperature: 0 } }),
  });
  if (!res.ok) return { error: res.status };
  const j = await res.json();
  try {
    return JSON.parse(j.candidates[0].content.parts[0].text);
  } catch {
    return { error: "unparsable" }; // catch-ok: the judge output is untrusted text; the case keeps its rule score
  }
}

export function ruleScore(checks, jd) {
  const rulePts = checks.reduce((a, c) => a + (c.ok ? c.pts : 0), 0);
  const ruleMax = checks.reduce((a, c) => a + c.pts, 0);
  if (!jd || jd.error) return Math.round((rulePts / ruleMax) * 100);
  const judgePts = ((jd.answers_question + jd.concrete + jd.tone) / 15) * 20;
  return Math.round((rulePts / ruleMax) * 80 + judgePts);
}

async function scored(id, chart, chip, question, expect, r, thread = []) {
  const checks = rules(expect, r, thread);
  const jd = await judge(question, expect, r);
  const row = { id, chart: chart.id, chip, question, expect, ...r, checks, judge: jd, ruleScore: ruleScore(checks, jd) };
  process.stdout.write(`${id.padEnd(7)} ${String(row.ruleScore).padStart(3)}  ${r.outcome ?? r.status} ${r.source ?? r.refusal ?? ""}\n`);
  return row;
}

async function main() {
  const sessions = [];
  for (const ch of charts) sessions.push(await newSubject(ch));
  const results = [];
  for (const c of cases) {
    const chart = charts[c.chartIndex];
    const session = sessions[c.chartIndex];
    const first = await ask(session, c);
    results.push(await scored(c.id, chart, c.chip, c.question, c.expect, first));
    await sleep(PAUSE_MS);
    const thread = first.outcome === "done" ? [first.answer] : [];
    for (const [n, f] of (c.followUps ?? []).entries()) {
      const id = `${c.id}.${n + 1}`;
      if (first.outcome !== "done" || first.source !== "llm") {
        results.push({ id, chart: chart.id, chip: c.chip, question: f.question, expect: f.expect, outcome: "skipped",
          answer: "", checks: [], ruleScore: 0, note: "first answer was not a model answer: no follow-ups" });
        continue;
      }
      const r = await followUp(session, first.reading_id, n + 1, f.question);
      results.push(await scored(id, chart, c.chip, f.question, f.expect, r, thread));
      if (r.outcome === "done") thread.push(r.answer);
      await sleep(PAUSE_MS);
    }
  }
  mkdirSync(`${DIR}/runs`, { recursive: true });
  const stamp = new Date().toISOString().replace(/[:.]/g, "-");
  writeFileSync(`${DIR}/runs/${stamp}.json`, JSON.stringify(results, null, 1));
  console.log(`\n${results.length} answers; run file: tools/qa-eval/runs/${stamp}.json`);
  console.log(`Judge them (judgments/${stamp}.jsonl), then: node score.mjs runs/${stamp}.json`);
}

main().catch((e) => {
  console.error(e);
  process.exit(1);
});
