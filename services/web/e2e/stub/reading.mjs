// reading-tuvi stub: basic and today readings answer the captured fixtures; the Q&A API (asks and
// follow-ups as SSE, history list/get/delete, free quota, guest merge) behaves like the service, in
// memory (server.mjs records every call, see GET /__calls). Questions are scripted by their text:
// "bệnh" is refused (never charged), "lỗi" is queued (PAID) or busy (FREE), a relative named as the
// asker's own ("con trai em", "bố mẹ tôi") with relative_mode auto gets a `choice` or is read on that
// relative's chart (family pass), anything else streams three sentences and is done.
import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { bump, series, wave, windowOf } from "./adminData.mjs";
import * as identity from "./identity.mjs";

export const NAME = "reading-tuvi";
const fx = (n) => readFileSync(fileURLToPath(new URL(`../fixtures/${n}.json`, import.meta.url)), "utf8");
const routes = { "/tuvi/readings/basic": fx("basic"), "/tuvi/readings/today": fx("today") };

const TOPICS = ["TinhDuyen", "SuNghiep", "TaiLoc", "SucKhoe", "GiaDao", "VanNam"];
const FREE_LIMIT = 3;
const SENTENCE_DELAY_MS = 150;
const DISCLAIMER = "Lời luận chỉ để tham khảo, con tự cân nhắc quyết định của mình.";
const ANSWER = [
  "Cung Quan Lộc của con có Tử Vi tọa thủ, là thế đứng vững vàng và hợp với việc quản lý người khác. ",
  "Năm nay sao Thiên Cơ chiếu vào, con nên cẩn trọng giấy tờ và đừng vội đổi việc trước mùa thu. ",
  "Cứ kiên nhẫn tích lũy, thời vận sẽ mở ra khi con đã chuẩn bị đủ chín chắn. ",
];
const FOLLOW_UP = [
  "Về chuyện con hỏi thêm, ta thấy mọi việc đều cần thời gian để chín, đừng nóng vội mà hỏng chuyện. ",
  "Giữ lòng bình tĩnh và nghe lời người đi trước, con sẽ thấy đường đi sáng dần. ",
];
const QUEUED_TEXT = "Thầy đang bận, bài luận sẽ có trong Lịch sử khi xong.";
const BUSY_TEXT = "Thầy đang bận, con thử lại sau một lát nhé.";

/** GET /tuvi/year/{year}: six areas in the contract's order, fixed levels. */
const YEAR_AREAS = [
  ["VanNam", "binh", "bình", "Vận năm của con ở mức bình, năm êm đềm."],
  ["TinhDuyen", "thuan", "thuận", "Tình duyên của con thuận, dễ gặp người hợp ý."],
  ["SuNghiep", "trac_tro", "trắc trở", "Sự nghiệp của con có phần trắc trở, con nên kiên trì."],
  ["TaiLoc", "binh", "bình", "Tài lộc của con ở mức bình, thu chi cân bằng."],
  ["SucKhoe", "binh", "bình", "Sức khỏe của con ở mức bình, con nên ngủ đủ."],
  ["GiaDao", "thuan", "thuận", "Gia đạo của con thuận, trong nhà êm ấm."],
];
const yearOverview = (year) => ({
  year,
  can_chi: "Đinh Mùi",
  lunar_year: year,
  lunar_can_chi: "Đinh Mùi",
  thai_tue: [
    { star: "ThaiTue", name_vi: "lưu Thái Tuế", palace: "Tài Bạch", text: "Năm này chuyện tiền bạc dễ có đổi thay, con nên tính kỹ." },
    { star: "TangMon", name_vi: "lưu Tang Môn", palace: "Phu Thê", text: "Con dành thêm thời gian cho người bạn đời." },
    { star: "BachHo", name_vi: "lưu Bạch Hổ", palace: "Quan Lộc", text: "Việc làm cần cẩn trọng giấy tờ." },
    { star: "DieuKhach", name_vi: "lưu Điếu Khách", palace: "Thiên Di", text: null },
  ],
  folk: {
    intro: "Những điều dưới đây là cách xem tuổi dân gian, con nghe để biết mà cẩn trọng.",
    items: [
      { kind: "thai_tue", label: "Phạm Thái Tuế: hình, phá", text: "Con giữ lời nói chừng mực." },
      { kind: "sao", label: "Sao chiếu mệnh: Kế Đô", text: "Con giữ hòa khí trong nhà." },
      { kind: "han", label: "Hạn: Địa Võng", text: "Con chọn bạn mà chơi." },
    ],
  },
  flow_palace: "Thiên Di",
  areas: YEAR_AREAS.map(([topic, level, level_vi, summary]) => ({
    topic,
    level,
    level_vi,
    summary,
    reasons: topic === "VanNam" ? ["Hóa Lộc năm (Thái Âm) vào lưu niên (cung Thiên Di) – hóa Lộc vào lưu niên làm cả năm của con dễ chịu hơn."] : [],
  })),
});
const REFUSED_TEXT = "Chuyện bệnh tật ta không luận, con hãy hỏi thầy thuốc.";

/** reading_id -> { id, subject, kind, topic, status, created_at, follow_ups_left, notice, retry_until, messages } */
const readings = new Map();
/** subject id -> free chats used today */
const freeUsed = new Map();

/** Number check (xem số): subject id -> Set of "kind|digits" checked (2 distinct allowed). */
const numberChecks = new Map();
const NUMBER_LIMIT = 2;
const NUMBER_RESULT = {
  score: 7,
  band: "kha_hop",
  bandLabel: "Khá hợp",
  menh: { canChi: "Canh Ngọ", napAm: "Lộ Bàng Thổ", element: "Thổ" },
  cungPhi: { name: "Khảm", group: "Đông tứ mệnh" },
  criteria: [
    { key: "element", label: "Ngũ hành", detail: "Thổ hòa Thổ", points: 2.5, max: 3 },
    { key: "hexagram", label: "Quẻ Kinh Dịch", detail: "Sơn Thủy Mông", points: 1.25, max: 2.5 },
    { key: "yinyang", label: "Âm dương", detail: "5 chẵn / 5 lẻ", points: 1.5, max: 1.5 },
    { key: "cungphi", label: "Cung phi", detail: "Hợp 1 quái", points: 0.75, max: 1.5 },
    { key: "nut", label: "Số nút", detail: "5 nút", points: 0, max: 0.5 },
    { key: "pairs", label: "Cặp số dân gian", detail: "78", points: 0.75, max: 1 },
  ],
  reading: ["Mệnh con thuộc hành Thổ, vững vàng và bao dung như đất mẹ.", "Dãy số khá hợp với con."],
};

export function reset() {
  readings.clear();
  freeUsed.clear();
  numberChecks.clear();
  reviews.clear();
}

const problem = (status, reason) => ({ type: "urn:problem:stub", title: "stub", status, trace_id: "", ...(reason ? { reason } : {}) });
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const bearer = (req) => {
  const h = req.headers.authorization ?? "";
  return h.startsWith("Bearer ") ? h.slice(7) : undefined;
};
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const ev = (event, data) => `event: ${event}\ndata: ${JSON.stringify(data)}\n\n`;

/** The contract's question_preview: the question cut to 60 characters on a word, with "…". */
function preview(q) {
  const s = String(q).replace(/\s+/g, " ").trim();
  if (s.length <= 60) return s;
  const cut = s.slice(0, 60);
  const space = cut.lastIndexOf(" ");
  return `${(space > 20 ? cut.slice(0, space) : cut).trimEnd()}…`;
}

function summary(r) {
  return {
    reading_id: r.id,
    kind: r.kind,
    topic: r.topic,
    status: r.status,
    created_at: r.created_at,
    follow_ups_left: r.follow_ups_left,
    question_preview: preview(r.messages[0].question),
    refused: r.status === "REFUSED",
    relative: r.relative ?? null,
  };
}

/** Writes SSE frames, pausing between sentences; stops quietly when the client went away. */
async function stream(res, frames, delay) {
  res.writeHead(200, { "content-type": "text/event-stream", "cache-control": "no-cache" });
  for (const f of frames) {
    if (res.destroyed || res.writableEnded) return;
    res.write(f);
    if (delay && f.startsWith("event: delta")) await sleep(SENTENCE_DELAY_MS);
  }
  res.end();
}

function outcomeFrames(r) {
  const meta = ev("meta", { reading_id: r.id, kind: r.kind, topic: r.topic, follow_ups_left: r.follow_ups_left });
  const first = r.messages[0];
  if (r.status === "ANSWERED") {
    return [meta, ...ANSWER.map((t) => ev("delta", { text: t })), ev("done", { reading_id: r.id, seq: first.seq, disclaimer: DISCLAIMER })];
  }
  if (r.status === "REFUSED") return [meta, ev("refused", { reading_id: r.id, reason: "medical", text: REFUSED_TEXT, disclaimer: DISCLAIMER })];
  return [meta, ev("queued", { reading_id: r.id, retry_until: r.retry_until, text: QUEUED_TEXT })];
}

// --- Relatives (contract askQuestion "Whose chart"): by id, auto-detected, or the asker's own. ---
const CHOICE_TEXT = {
  need_relative: "Câu này con hỏi về người thân của con. Mỗi người có lá số riêng, con nhập ngày giờ sinh của người ấy, hoặc hỏi theo lá số của chính con.",
  choose_relative: "Con muốn hỏi về người nào của con? Con chọn đúng người, hoặc hỏi theo lá số của chính con nhé.",
  need_family_pass: (label) => `Muốn ta luận theo lá số riêng của ${label}, con cần có gói Gia đình. Con cũng có thể hỏi theo lá số của chính con.`,
};
/** Relations the stub detects when named as the asker's own ("con trai em", "mẹ tôi"); a group names several. */
const GROUPS = [[/bố mẹ (tôi|em|mình)/i, ["bo", "me"]]];
const MENTIONS = [
  [/con trai (tôi|em|mình)/i, "con_trai"],
  [/con gái (tôi|em|mình)/i, "con_gai"],
  [/vợ (tôi|em|mình)/i, "vo"],
  [/chồng (tôi|em|mình)/i, "chong"],
  [/mẹ (tôi|em|mình)/i, "me"],
  [/bố (tôi|em|mình)/i, "bo"],
];
const option = (r) => ({ id: r.id, label: r.label });

/** { relative } | { choice } | { problem: [status, reason] } | {} (the asker's own chart). */
function whose(body, token, q) {
  const saved = identity.relativesOf(token);
  if (body.relative_id !== undefined) {
    if (body.kind === "FREE") return { problem: [409, "free_self_only"] };
    const r = saved.find((x) => x.id === body.relative_id);
    if (!r) return { problem: [404, "not_found"] };
    if (!identity.hasFamily(token)) {
      return { choice: { kind: "need_family_pass", relation: r.relation, options: [option(r)], text: CHOICE_TEXT.need_family_pass(r.label) } };
    }
    return { relative: r };
  }
  if (body.relative_mode !== "auto" || body.as_self === true) return {};
  const group = GROUPS.find(([re]) => re.test(q))?.[1];
  const named = group ? null : (MENTIONS.find(([re]) => re.test(q))?.[1] ?? null);
  if (!group && !named) return {};
  const fits = saved.filter((r) => (group ?? [named]).includes(r.relation));
  if (fits.length === 0) return { choice: { kind: "need_relative", relation: named, options: [], text: CHOICE_TEXT.need_relative } };
  if (fits.length > 1 || group) return { choice: { kind: "choose_relative", relation: named, options: fits.map(option), text: CHOICE_TEXT.choose_relative } };
  const r = fits[0];
  if (!identity.hasFamily(token) || body.kind === "FREE") {
    return { choice: { kind: "need_family_pass", relation: r.relation, options: [option(r)], text: CHOICE_TEXT.need_family_pass(r.label) } };
  }
  return { relative: r };
}

/** A PAID question read on a saved relative's chart: the family pass pays (else 409 family_pass_required). */
async function askRelative(res, send, body, who, token, q, r) {
  if (!identity.consumeFamily(token, r.id)) {
    send(res, 409, problem(409, "family_pass_required"), "application/problem+json");
    return;
  }
  const at = new Date().toISOString();
  const reading = {
    id: body.reading_id,
    subject: who.id,
    kind: "PAID",
    topic: body.topic,
    created_at: at,
    follow_ups_left: 2,
    notice: null,
    retry_until: null,
    status: "ANSWERED",
    relative: { label: r.label, relation: r.relation },
    messages: [{ seq: 0, question: q, answer: ANSWER.join(""), created_at: at }],
  };
  readings.set(reading.id, reading);
  await stream(res, outcomeFrames(reading), true);
}

async function ask(req, res, body, send, who, token) {
  const q = body?.question;
  if (
    !UUID.test(body?.reading_id ?? "") ||
    (body.kind !== "PAID" && body.kind !== "FREE") ||
    !TOPICS.includes(body.topic) ||
    body.lang !== "vi" ||
    typeof q !== "string" ||
    q.length < 5 ||
    q.length > 500
  ) {
    send(res, 400, problem(400), "application/problem+json");
    return;
  }
  const existing = readings.get(body.reading_id);
  if (existing) {
    if (existing.subject !== who.id) send(res, 409, problem(409, "reading_conflict"), "application/problem+json");
    else await stream(res, outcomeFrames(existing), false);
    return;
  }
  if (body.kind === "PAID" && who.kind !== "account") {
    send(res, 403, problem(403, "account_required"), "application/problem+json");
    return;
  }
  if (
    (body.relative_id !== undefined && !UUID.test(String(body.relative_id))) ||
    (body.relative_mode !== undefined && body.relative_mode !== "auto") ||
    (body.as_self !== undefined && typeof body.as_self !== "boolean")
  ) {
    send(res, 400, problem(400), "application/problem+json");
    return;
  }
  const chosen = whose(body, token, q);
  if (chosen.problem) {
    send(res, chosen.problem[0], problem(...chosen.problem), "application/problem+json");
    return;
  }
  if (chosen.choice) {
    // not answered: nothing stored, charged or counted
    const meta = ev("meta", { reading_id: body.reading_id, kind: body.kind, topic: body.topic, follow_ups_left: 0 });
    await stream(res, [meta, ev("choice", chosen.choice)], false);
    return;
  }
  if (chosen.relative) {
    await askRelative(res, send, body, who, token, q, chosen.relative);
    return;
  }
  if (!identity.hasProfile(who.id)) {
    send(res, 409, problem(409, "no_profile"), "application/problem+json");
    return;
  }
  const refused = q.includes("bệnh");
  if (body.kind === "FREE" && !refused && (freeUsed.get(who.id) ?? 0) >= FREE_LIMIT) {
    send(res, 409, problem(409, "free_quota"), "application/problem+json");
    return;
  }
  if (body.kind === "PAID" && !refused && !identity.consume(token)) {
    send(res, 409, problem(409, "no_credits"), "application/problem+json");
    return;
  }
  const queued = q.includes("lỗi");
  const r = {
    id: body.reading_id,
    subject: who.id,
    kind: body.kind,
    // like the service: a question that clearly names another area is answered under its topic
    topic: /tình duyên/i.test(q) ? "TinhDuyen" : body.topic,
    created_at: new Date().toISOString(),
    follow_ups_left: 2,
    notice: null,
    retry_until: null,
    status: refused ? "REFUSED" : queued && body.kind === "PAID" ? "RETRYING" : "ANSWERED",
    messages: [{ seq: 0, question: q, answer: ANSWER.join(""), created_at: new Date().toISOString() }],
  };
  if (refused) {
    r.follow_ups_left = 0;
    r.messages[0].answer = REFUSED_TEXT;
  }
  if (r.status === "RETRYING") {
    r.follow_ups_left = 0;
    r.messages[0].answer = null;
    r.notice = QUEUED_TEXT;
    r.retry_until = new Date(Date.now() + 3600_000).toISOString();
  }
  if (body.kind === "FREE" && queued) {
    // A free chat that no provider can answer: busy, nothing stored, not counted.
    await stream(res, [ev("meta", { reading_id: r.id, kind: r.kind, topic: r.topic, follow_ups_left: 0 }), ev("busy", { text: BUSY_TEXT, reason: "retry" })], false);
    return;
  }
  readings.set(r.id, r);
  if (body.kind === "FREE" && !refused) freeUsed.set(who.id, (freeUsed.get(who.id) ?? 0) + 1);
  await stream(res, outcomeFrames(r), true);
}

async function followUp(res, id, body, send, who) {
  const r = readings.get(id);
  if (!r || r.subject !== who.id) {
    send(res, 404, problem(404), "application/problem+json");
    return;
  }
  if (!UUID.test(body?.message_id ?? "") || typeof body?.question !== "string" || body.question.length < 5 || body.question.length > 500) {
    send(res, 400, problem(400), "application/problem+json");
    return;
  }
  if (r.status !== "ANSWERED") {
    send(res, 409, problem(409, "reading_not_answered"), "application/problem+json");
    return;
  }
  if (r.follow_ups_left < 1) {
    send(res, 409, problem(409, "follow_ups_exhausted"), "application/problem+json");
    return;
  }
  // a follow-up on a free chat is one of the day's free chats
  if (r.kind === "FREE" && (freeUsed.get(who.id) ?? 0) >= FREE_LIMIT) {
    send(res, 409, problem(409, "free_quota"), "application/problem+json");
    return;
  }
  const seq = r.messages.length;
  if (body.question.includes("bệnh") || body.question.includes("lỗi")) {
    const text = body.question.includes("bệnh") ? REFUSED_TEXT : BUSY_TEXT;
    // a model failure reports the count with this question reserved (as the real service), then drops it
    const left = body.question.includes("lỗi") ? r.follow_ups_left - 1 : r.follow_ups_left;
    const meta = ev("meta", { reading_id: r.id, kind: r.kind, topic: r.topic, follow_ups_left: left });
    await stream(res, [meta, ev(body.question.includes("bệnh") ? "refused" : "busy", body.question.includes("bệnh") ? { reading_id: r.id, reason: "medical", text, disclaimer: DISCLAIMER } : { text, reason: "retry" })], false);
    return;
  }
  r.follow_ups_left -= 1;
  if (r.kind === "FREE") freeUsed.set(who.id, (freeUsed.get(who.id) ?? 0) + 1);
  // like the service: a follow-up that clearly names another area is answered under that topic, on its own item
  const topic = /tình duyên|người yêu/i.test(body.question) ? "TinhDuyen" : r.topic;
  r.messages.push({ seq, question: body.question, answer: FOLLOW_UP.join(""), created_at: new Date().toISOString(), topic });
  const frames = [
    ev("meta", { reading_id: r.id, kind: r.kind, topic, follow_ups_left: r.follow_ups_left }),
    ...FOLLOW_UP.map((t) => ev("delta", { text: t })),
    ev("done", { reading_id: r.id, seq, disclaimer: DISCLAIMER }),
  ];
  await stream(res, frames, true);
}

/** reading_id -> { rating, note, reviewed_at } (the owner's admin review). */
const reviews = new Map();
const fold = (s) => String(s ?? "").toLowerCase().replace(/đ/g, "d").normalize("NFD").replace(/\p{M}+/gu, "");
const adminKind = (r) => (r.admin ? "admin" : r.kind === "FREE" ? "free" : "paid");
const adminSource = (r) => (r.status === "REFUSED" ? "refused" : r.status === "ANSWERED" ? "llm" : r.status === "FAILED" ? "failed" : "pending");
const adminReview = (id) => reviews.get(id) ?? null;
const UNANSWERED = ["PENDING", "RETRYING", "FAILED", "REFUND_PENDING"];

/** GET /tuvi/admin/dashboard: a seeded month plus the readings the test created today (no question text). */
function dashboard(all) {
  const questions = series(wave(38, 0.6, 11, 2));
  const answered = series(wave(36, 0.6, 10, 2));
  const unansweredSeries = series((i) => (i % 9 === 4 ? 2 : i % 5 === 1 ? 1 : 0));
  const cost = series(wave(410_000, 5_000, 120_000, 4));
  const count = (s) => all.filter((r) => s.includes(r.status)).length;
  const live = all.length;
  const liveAnswered = count(["ANSWERED"]);
  questions[29].value += live;
  answered[29].value += liveAnswered;
  unansweredSeries[29].value += count(UNANSWERED);
  const w = (s, total, prev_d7, prev_d30) => windowOf(s, { total, prev_d7, prev_d30 });
  const topics = new Map([
    ["TinhDuyen", 402],
    ["SuNghiep", 355],
    ["TaiLoc", 318],
    ["GiaDao", 141],
    ["SucKhoe", 66],
    ["VanNam", 59],
  ]);
  for (const r of all) topics.set(r.topic, (topics.get(r.topic) ?? 0) + 1);
  return {
    questions: w(questions, 9_870 + live, 240, 1_020),
    follow_ups: bump(w(series(wave(12, 0.2, 4, 6)), 2_904, 70, 310), 0),
    answered: w(answered, 9_640 + liveAnswered, 236, 1_001),
    unanswered: {
      pending: count(["PENDING"]),
      retrying: count(["RETRYING"]),
      failed: count(["FAILED"]),
      refund_pending: count(["REFUND_PENDING"]),
      refused_d30: 14,
    },
    by_kind_d30: { paid: 702 + all.filter((r) => r.kind === "PAID").length, free: 588, admin: 6 },
    by_topic_d30: [...topics.entries()].sort((a, b) => b[1] - a[1]).map(([topic, n]) => ({ topic, count: n })),
    latency_ms_d7: { avg: 6_400, p95: 14_800 },
    llm: {
      requests: w(series(wave(52, 0.8, 14, 2)), 13_220, 330, 1_390),
      cost_micro_usd: w(cost, 41_260_000, 2_600_000, 10_900_000),
      by_provider_d30: [
        { provider: "cerebras", requests: 1_120, prompt_tokens: 3_904_000, completion_tokens: 702_000, cost_micro_usd: 0, exhausted_until: null },
        { provider: "groq", requests: 402, prompt_tokens: 1_388_000, completion_tokens: 251_000, cost_micro_usd: 0, exhausted_until: null },
        { provider: "gemini", requests: 96, prompt_tokens: 330_000, completion_tokens: 61_000, cost_micro_usd: 12_840_000, exhausted_until: null },
      ],
    },
    features: {
      chart: w(series(wave(70, 1.2, 20, 1)), 1_904, 430, 1_610),
      number_check: w(series(wave(18, 0.3, 6, 3)), 512, 110, 420),
      year: w(series(wave(9, 0.2, 4, 5)), 260, 55, 214),
      today: w(series(wave(25, 0.4, 8, 7)), 701, 150, 600),
    },
    series: { questions, answered, unanswered: unansweredSeries, llm_cost_micro_usd: cost },
    recent: all.slice(0, 10).map((r) => ({
      id: r.id,
      kind: r.admin ? "admin" : r.kind === "FREE" ? "free" : "paid",
      topic: r.topic,
      status: r.status,
      created_at: r.created_at,
      answered_at: r.status === "ANSWERED" ? r.created_at : null,
    })),
  };
}

/**
 * The owner's /tuvi/admin/qa API over the in-memory readings (internal + admin token, X-Admin-Account required).
 * Test control POST /__admin-qa-seed {question, answer, topic} stores one answered PAID reading of nobody.
 */
function adminQa(req, res, body, send, path, query) {
  const want = process.env.STUB_INTERNAL_TOKEN;
  const admin = process.env.STUB_ADMIN_TOKEN;
  if ((want && req.headers["x-internal-token"] !== want) || (admin && req.headers["x-admin-token"] !== admin)) {
    send(res, 401, problem(401), "application/problem+json");
    return true;
  }
  if (!/^[A-Za-z0-9-]{1,64}$/.test(req.headers["x-admin-account"] ?? "")) {
    send(res, 400, { ...problem(400), errors: [{ field: "admin_account", message: "admin_account is invalid" }] }, "application/problem+json");
    return true;
  }
  const all = [...readings.values()].sort((a, b) => b.created_at.localeCompare(a.created_at));
  if (req.method === "GET" && path === "/tuvi/admin/dashboard") {
    send(res, 200, dashboard(all));
    return true;
  }
  if (req.method === "GET" && path === "/tuvi/admin/qa/stats") {
    const by = { llm: 0, extractive: 0, facts: 0, refused: 0, failed: 0, pending: 0 };
    for (const r of all) by[adminSource(r)] += 1;
    const w = { total: all.length, by_source: by, refusal_rate: all.length ? by.refused / all.length : 0, avg_latency_ms: 1200, p95_latency_ms: 2400 };
    send(res, 200, { today: w, week: w });
    return true;
  }
  if (req.method === "GET" && path === "/tuvi/admin/qa") {
    const q = fold(query.get("q") ?? "").trim();
    const items = all
      .filter((r) => !query.get("topic") || r.topic === query.get("topic"))
      .filter((r) => !query.get("source") || adminSource(r) === query.get("source"))
      .filter((r) => !query.get("kind") || adminKind(r) === query.get("kind"))
      .filter((r) => query.get("status") !== "unanswered" || UNANSWERED.includes(r.status))
      .filter((r) => !q || r.messages.some((m) => fold(m.question).includes(q) || fold(m.answer).includes(q)));
    const today = new Date().toISOString().slice(0, 10);
    send(res, 200, {
      from: query.get("from") || today,
      to: query.get("to") || today,
      page: 1,
      size: 20,
      total: items.length,
      has_more: false,
      search: q ? { scanned: all.length, limit: 2000, truncated: false } : null,
      items: items.map((r) => ({
        reading_id: r.id,
        created_at: r.created_at,
        topic: r.topic,
        kind: adminKind(r),
        source: adminSource(r),
        provider: r.status === "ANSWERED" ? "fake" : null,
        turns: r.messages.length,
        first_question: r.messages[0].question.slice(0, 160),
        rating: adminReview(r.id)?.rating ?? null,
      })),
    });
    return true;
  }
  const m = /^\/tuvi\/admin\/qa\/([^/]+)(\/review)?$/.exec(path);
  const r = m ? readings.get(m[1]) : undefined;
  if (!r) {
    send(res, 404, problem(404), "application/problem+json");
    return true;
  }
  if (req.method === "GET" && !m[2]) {
    send(res, 200, {
      reading_id: r.id,
      created_at: r.created_at,
      topic: r.topic,
      kind: adminKind(r),
      source: adminSource(r),
      status: r.status,
      refusal_reason: r.status === "REFUSED" ? "MEDICAL" : null,
      prompt_version: 10,
      turns: r.messages.map((x) => ({
        seq: x.seq,
        question: x.question,
        answer: x.answer,
        source: x.answer === null ? null : adminSource(r),
        provider: x.answer === null ? null : "fake",
        created_at: x.created_at,
        answered_at: x.answer === null ? null : x.created_at,
      })),
      review: adminReview(r.id),
    });
    return true;
  }
  if (req.method === "PUT" && m[2]) {
    const note = typeof body?.note === "string" && body.note.trim() ? body.note.trim() : null;
    if ((body?.rating !== "good" && body?.rating !== "bad") || (note && note.length > 1000)) {
      send(res, 400, { ...problem(400), errors: [{ field: "rating", message: "rating is invalid" }] }, "application/problem+json");
      return true;
    }
    reviews.set(r.id, { rating: body.rating, note, reviewed_at: new Date().toISOString() });
    send(res, 200, reviews.get(r.id));
    return true;
  }
  return false;
}

export async function handle(req, res, body, send) {
  const url = new URL(req.url ?? "/", "http://stub");
  const path = url.pathname;
  if (req.method === "POST" && path === "/__admin-qa-seed") {
    const id = crypto.randomUUID();
    const at = new Date().toISOString();
    readings.set(id, {
      id,
      subject: "nobody",
      kind: "PAID",
      admin: false,
      topic: body?.topic ?? "TaiLoc",
      status: UNANSWERED.includes(body?.status) ? body.status : "ANSWERED",
      created_at: at,
      follow_ups_left: 2,
      notice: null,
      retry_until: null,
      messages: [{ seq: 0, question: String(body?.question ?? "Câu hỏi?"), answer: UNANSWERED.includes(body?.status) ? null : String(body?.answer ?? "Câu trả lời."), created_at: at }],
    });
    send(res, 200, { reading_id: id });
    return true;
  }
  if (path === "/tuvi/admin/qa" || path.startsWith("/tuvi/admin/qa/") || path === "/tuvi/admin/dashboard") return adminQa(req, res, body, send, path, url.searchParams);
  if (req.method === "POST" && path === "/internal/qa/merge") {
    // Internal token only, never a bearer (contract).
    const want = process.env.STUB_INTERNAL_TOKEN;
    if ((want && req.headers["x-internal-token"] !== want) || req.headers.authorization) {
      send(res, 401, { status: 401 }, "application/problem+json");
      return true;
    }
    if (typeof body?.guest_id !== "string" || typeof body?.account_id !== "string") {
      send(res, 400, { status: 400 }, "application/problem+json");
      return true;
    }
    let moved = 0;
    for (const r of readings.values()) {
      if (r.subject === body.guest_id) {
        r.subject = body.account_id;
        moved += 1;
      }
    }
    send(res, 200, { moved });
    return true;
  }

  if (path === "/tuvi/qa/readings" || path.startsWith("/tuvi/qa/")) {
    const want = process.env.STUB_INTERNAL_TOKEN;
    const token = bearer(req);
    const who = identity.subjectOf(token);
    if ((want && req.headers["x-internal-token"] !== want) || !who) {
      send(res, 401, problem(401), "application/problem+json");
      return true;
    }
    const m = /^\/tuvi\/qa\/readings\/([^/]+)(\/follow-ups)?$/.exec(path);
    if (req.method === "POST" && path === "/tuvi/qa/readings") {
      await ask(req, res, body, send, who, token);
      return true;
    }
    if (req.method === "POST" && m?.[2]) {
      await followUp(res, m[1], body, send, who);
      return true;
    }
    if (req.method === "GET" && path === "/tuvi/qa/readings") {
      const mine = [...readings.values()].filter((r) => r.subject === who.id).sort((a, b) => b.created_at.localeCompare(a.created_at));
      send(res, 200, { readings: mine.map(summary) });
      return true;
    }
    if (req.method === "GET" && path === "/tuvi/qa/free-quota") {
      const used = freeUsed.get(who.id) ?? 0;
      send(res, 200, { limit: FREE_LIMIT, used, remaining: Math.max(0, FREE_LIMIT - used) });
      return true;
    }
    if (req.method === "GET" && m && !m[2]) {
      const r = readings.get(m[1]);
      if (!r || r.subject !== who.id) send(res, 404, problem(404), "application/problem+json");
      else send(res, 200, { ...summary(r), retry_until: r.retry_until, notice: r.notice, disclaimer: DISCLAIMER, messages: r.messages });
      return true;
    }
    if (req.method === "DELETE" && path === "/tuvi/qa/readings") {
      const mine = [...readings.values()].filter((r) => r.subject === who.id);
      if (mine.some((r) => ["PENDING", "RETRYING", "REFUND_PENDING"].includes(r.status))) {
        send(res, 409, problem(409, "reading_in_progress"), "application/problem+json");
        return true;
      }
      for (const r of mine) readings.delete(r.id);
      send(res, 204);
      return true;
    }
    return false;
  }

  const year = /^\/tuvi\/year\/(\d{4})$/.exec(path);
  if (req.method === "GET" && year) {
    // the caller's own year: 409 no_profile without a saved chart, as reading-tuvi
    const want = process.env.STUB_INTERNAL_TOKEN;
    const who = identity.subjectOf(bearer(req));
    if ((want && req.headers["x-internal-token"] !== want) || !who) {
      send(res, 401, problem(401), "application/problem+json");
      return true;
    }
    if (!identity.hasProfile(who.id)) {
      send(res, 409, problem(409, "no_profile"), "application/problem+json");
      return true;
    }
    send(res, 200, yearOverview(Number(year[1])));
    return true;
  }

  if (path === "/tuvi/number-check" || path === "/tuvi/number-check/quota") {
    const want = process.env.STUB_INTERNAL_TOKEN;
    const who = identity.subjectOf(bearer(req));
    if ((want && req.headers["x-internal-token"] !== want) || !who) {
      send(res, 401, problem(401), "application/problem+json");
      return true;
    }
    const seen = numberChecks.get(who.id) ?? new Set();
    const quota = () => ({ limit: NUMBER_LIMIT, used: seen.size, remaining: Math.max(0, NUMBER_LIMIT - seen.size) });
    if (req.method === "GET" && path === "/tuvi/number-check/quota") {
      send(res, 200, quota());
      return true;
    }
    if (req.method !== "POST") return false;
    const digits = typeof body?.number === "string" ? body.number.replace(/[^0-9]/g, "") : "";
    if (digits.length < 4 || !["sim", "bank", "plate"].includes(body?.kind)) {
      send(res, 400, { ...problem(400), reason: "invalid_number", errors: [{ field: "number", message: "number is invalid" }] }, "application/problem+json");
      return true;
    }
    const key = `${body.kind}|${digits}`;
    if (!seen.has(key) && seen.size >= NUMBER_LIMIT) {
      send(res, 409, { ...problem(409, "number_quota"), quota: quota() }, "application/problem+json");
      return true;
    }
    seen.add(key);
    numberChecks.set(who.id, seen);
    send(res, 200, { ...NUMBER_RESULT, quota: quota() });
    return true;
  }

  const fixture = req.method === "POST" ? routes[path] : undefined;
  if (!fixture) return false;
  send(res, 200, fixture);
  return true;
}
