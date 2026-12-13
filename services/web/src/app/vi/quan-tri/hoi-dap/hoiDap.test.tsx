import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";

const m = vi.hoisted(() => ({
  getViewer: vi.fn(),
  notFound: vi.fn(() => {
    throw new Error("NOT_FOUND");
  }),
  revalidatePath: vi.fn(),
}));
vi.mock("next/navigation", () => ({ notFound: () => m.notFound(), usePathname: () => "/vi/quan-tri/hoi-dap" }));
vi.mock("next/cache", () => ({ revalidatePath: (p: string) => m.revalidatePath(p) }));
vi.mock("@platform/web-core/session", () => ({ getViewer: () => m.getViewer() }));

import AdminQaPage from "@/app/vi/quan-tri/hoi-dap/page";
import AdminQaThreadPage from "@/app/vi/quan-tri/hoi-dap/[id]/page";
import { reviewAction, type ReviewState } from "@/app/vi/quan-tri/hoi-dap/actions";

const TOKEN = "local-test-admin-token";
const ACC = "11111111-1111-1111-1111-111111111111";
const RID = "33333333-3333-4333-8333-333333333333";
const viewer = (isAdmin: boolean) => ({
  kind: "account",
  accountId: ACC,
  emailMasked: "",
  token: "acc-token",
  isAdmin,
  entitlements: { credits: 1, pass: null, features: [] },
});

const WINDOW = {
  total: 4,
  by_source: { llm: 3, extractive: 0, facts: 0, refused: 1, failed: 0, pending: 0 },
  refusal_rate: 0.25,
  avg_latency_ms: 1500,
  p95_latency_ms: 4200,
};
const LIST = {
  from: "2026-12-04",
  to: "2026-12-10",
  page: 1,
  size: 20,
  total: 1,
  has_more: false,
  search: null,
  items: [
    {
      reading_id: RID,
      created_at: "2026-12-10T03:00:00Z",
      topic: "TinhDuyen",
      kind: "paid",
      source: "llm",
      provider: "groq",
      turns: 2,
      first_question: "Năm nay tình duyên của tôi thế nào?",
      rating: "bad",
    },
  ],
};
const THREAD = {
  reading_id: RID,
  created_at: "2026-12-10T03:00:00Z",
  topic: "TinhDuyen",
  kind: "paid",
  source: "llm",
  status: "ANSWERED",
  refusal_reason: null,
  prompt_version: 10,
  turns: [
    { seq: 0, question: "Năm nay tình duyên?", answer: "Con à, ...", source: "llm", provider: "groq", created_at: "2026-12-10T03:00:00Z", answered_at: "2026-12-10T03:00:02Z" },
    { seq: 1, question: "Khi nào?", answer: null, source: null, provider: null, created_at: "2026-12-10T03:01:00Z", answered_at: null },
  ],
  review: { rating: "bad", note: "Thiếu thời điểm", reviewed_at: "2026-12-10T04:00:00Z" },
};

const W = (n: number) => ({ total: n * 10, today: n, d7: n * 2, d30: n * 3, prev_d30: n * 2, prev_d7: n });
const series = Array.from({ length: 30 }, (_, i) => ({ day: `2026-11-${String(i + 1).padStart(2, "0")}`, value: i % 3 }));
const DASH = {
  questions: W(4),
  follow_ups: W(1),
  answered: W(3),
  unanswered: { pending: 1, retrying: 0, failed: 2, refund_pending: 0, refused_d30: 1 },
  by_kind_d30: { paid: 5, free: 6, admin: 1 },
  by_topic_d30: [{ topic: "SuNghiep", count: 7 }],
  latency_ms_d7: { avg: 1500, p95: 4200 },
  llm: { requests: W(5), cost_micro_usd: W(120000), by_provider_d30: [{ provider: "cerebras", requests: 9, prompt_tokens: 1000, completion_tokens: 500, cost_micro_usd: 3000, exhausted_until: null }] },
  features: { chart: W(1), number_check: W(1), year: W(1), today: W(1) },
  series: { questions: series, answered: series, unanswered: series, llm_cost_micro_usd: series },
  recent: [],
};
type Call = { url: string; method: string; headers: Headers; raw?: string };
let calls: Call[];
let next: (url: string) => Response;
const json = (status: number, body: unknown) =>
  new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
const route = (url: string) => url.includes("/dashboard") ? json(200, DASH) : (url.includes("/stats") ? json(200, { today: WINDOW, week: WINDOW }) : url.includes(RID) ? json(200, THREAD) : json(200, LIST));
const sp = (o: Record<string, string> = {}) => ({ searchParams: Promise.resolve(o) });
function form(fields: Record<string, string>): FormData {
  const f = new FormData();
  for (const [k, v] of Object.entries(fields)) f.set(k, v);
  return f;
}
const START: ReviewState = { rating: null, note: "", n: 0 };

let out: ReturnType<typeof vi.spyOn>;
beforeEach(() => {
  calls = [];
  next = route;
  process.env.ADMIN_API_TOKEN = TOKEN;
  for (const f of Object.values(m)) f.mockClear();
  m.getViewer.mockResolvedValue(viewer(true));
  vi.stubGlobal(
    "fetch",
    vi.fn(async (url: string, init: RequestInit) => {
      calls.push({ url, method: String(init.method), headers: new Headers(init.headers), raw: init.body ? String(init.body) : undefined });
      return next(url);
    }),
  );
  out = vi.spyOn(process.stdout, "write").mockReturnValue(true);
});
afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
  out.mockRestore();
  delete process.env.ADMIN_API_TOKEN;
});

describe("/vi/quan-tri/hoi-dap", () => {
  it.each([
    ["a non-admin account", viewer(false)],
    ["a guest", { kind: "guest", guestId: "g", token: "t" }],
    ["an anonymous viewer", { kind: "anon" }],
  ])("is not found for %s, and nothing is called", async (_n, v) => {
    m.getViewer.mockResolvedValue(v);
    await expect(AdminQaPage(sp())).rejects.toThrow("NOT_FOUND");
    await expect(AdminQaThreadPage({ params: Promise.resolve({ id: RID }) })).rejects.toThrow("NOT_FOUND");
    await expect(reviewAction(START, form({ id: RID, rating: "good" }))).rejects.toThrow("NOT_FOUND");
    expect(calls).toEqual([]);
  });

  it("is not found for an admin when ADMIN_API_TOKEN is empty", async () => {
    delete process.env.ADMIN_API_TOKEN;
    await expect(AdminQaPage(sp())).rejects.toThrow("NOT_FOUND");
    expect(calls).toEqual([]);
  });

  it("lists with the URL filters, the admin token and the admin's account id, and shows the stats", async () => {
    next = (url) => (url.includes("/stats") || url.includes("/dashboard") ? route(url) : json(200, { ...LIST, page: 2 }));
    render(await AdminQaPage(sp({ q: " tình duyên ", topic: "TinhDuyen", source: "llm", kind: "", page: "2" })));

    const list = calls.find((c) => c.url.includes("/tuvi/admin/qa?"));
    expect(list?.url).toBe("http://localhost:8083/tuvi/admin/qa?topic=TinhDuyen&source=llm&q=t%C3%ACnh+duy%C3%AAn&page=2");
    for (const c of calls) {
      expect(c.headers.get("x-admin-token")).toBe(TOKEN);
      expect(c.headers.get("x-admin-account")).toBe(ACC);
    }
    expect(screen.getByText(/Năm nay tình duyên của tôi/)).toBeTruthy();
    expect(screen.getByRole("link", { name: /Tình duyên · Trả phí · Mô hình AI \(groq\) · 2 câu/ }).getAttribute("href")).toBe(
      `/vi/quan-tri/hoi-dap/${RID}`,
    );
    expect(screen.getAllByText(/từ chối 25%/)).toHaveLength(2);
    expect(screen.getAllByText(/trung bình 1,5 giây, p95 4,2 giây/)).toHaveLength(2);
    expect((screen.getByLabelText("Tìm trong câu hỏi và trả lời") as HTMLInputElement).value).toBe("tình duyên");
    expect(screen.getByRole("link", { name: "Thanh toán" }).getAttribute("href")).toBe("/vi/quan-tri/thanh-toan");
    expect(screen.getByRole("link", { name: /Trang trước/ }).getAttribute("href")).toBe(
      "/vi/quan-tri/hoi-dap?topic=TinhDuyen&source=llm&q=t%C3%ACnh+duy%C3%AAn",
    );
  });

  it("says how far a text search scanned", async () => {
    next = (url) => (url.includes("/stats") || url.includes("/dashboard") ? route(url) : json(200, { ...LIST, search: { scanned: 2000, limit: 2000, truncated: true } }));
    render(await AdminQaPage(sp({ q: "x" })));
    expect(screen.getByText(/khớp trong 2000 cuộc gần nhất đã quét \(chỉ quét tối đa 2000/)).toBeTruthy();
  });

  it("filters to unanswered readings and shows the 30-day numbers with the waiting count", async () => {
    render(await AdminQaPage(sp({ status: "unanswered", topic: "TaiLoc" })));
    const list = calls.find((c) => c.url.includes("/tuvi/admin/qa?"));
    expect(list?.url).toBe("http://localhost:8083/tuvi/admin/qa?topic=TaiLoc&status=unanswered");
    expect(calls.some((c) => c.url === "http://localhost:8083/tuvi/admin/dashboard")).toBe(true);
    expect(screen.getByText("Chưa trả lời (3)").getAttribute("aria-current")).toBe("page");
    expect(screen.getByRole("link", { name: "Tất cả" }).getAttribute("href")).toBe("/vi/quan-tri/hoi-dap?topic=TaiLoc");
    expect(screen.getByRole("group", { name: "Câu hỏi" }).textContent).toContain("12");
    expect((document.querySelector('input[type="hidden"][name="status"]') as HTMLInputElement).value).toBe("unanswered");
  });

  it("ignores an unknown status and still lists when the dashboard is down", async () => {
    next = (url) => (url.includes("/dashboard") ? json(503, { status: 503 }) : route(url));
    render(await AdminQaPage(sp({ status: "everything" })));
    expect(calls.find((c) => c.url.includes("/tuvi/admin/qa"))?.url).toBe("http://localhost:8083/tuvi/admin/qa");
    expect(screen.getByText(/Số liệu 30 ngày: Không tải được/)).toBeTruthy();
    expect(screen.getByText(/Năm nay tình duyên của tôi/)).toBeTruthy();
  });

  it("shows a message, never the token, when reading-tuvi refuses or is down", async () => {
    next = () => json(401, { status: 401 });
    render(await AdminQaPage(sp()));
    expect(screen.getByRole("alert").textContent).toBe("reading-tuvi từ chối admin token.");
    cleanup();
    next = () => json(400, { status: 400, errors: [{ field: "from", message: "from is invalid" }] });
    render(await AdminQaPage(sp({ from: "2026-01-01" })));
    expect(screen.getByRole("alert").textContent).toMatch(/Bộ lọc không hợp lệ/);
    cleanup();
    next = () => json(503, { status: 503 });
    render(await AdminQaPage(sp()));
    expect(screen.getByRole("alert").textContent).toMatch(/thử lại sau/);
    expect(JSON.stringify(out.mock.calls)).not.toContain(TOKEN);
  });
});

describe("/vi/quan-tri/hoi-dap/[id]", () => {
  it("shows every turn with its source and the saved review", async () => {
    render(await AdminQaThreadPage({ params: Promise.resolve({ id: RID }) }));
    expect(calls[0].url).toBe(`http://localhost:8083/tuvi/admin/qa/${RID}`);
    expect(calls[0].headers.get("x-admin-account")).toBe(ACC);
    expect(screen.getByRole("heading", { name: "Tình duyên" })).toBeTruthy();
    expect(screen.getByText(/prompt v10/)).toBeTruthy();
    expect(screen.getByText("Con à, ...")).toBeTruthy();
    expect(screen.getByText(/Mô hình AI \(groq\) · sau 2 giây/)).toBeTruthy();
    expect(screen.getByText("Chưa có câu trả lời.")).toBeTruthy();
    expect((screen.getByLabelText("Nhận xét của bạn") as HTMLTextAreaElement).value).toBe("Thiếu thời điểm");
    expect(screen.getByRole("button", { name: "Kém" }).getAttribute("aria-pressed")).toBe("true");
  });

  it("is not found for a malformed id or an unknown reading", async () => {
    await expect(AdminQaThreadPage({ params: Promise.resolve({ id: "../x" }) })).rejects.toThrow("NOT_FOUND");
    expect(calls).toEqual([]);
    next = () => json(404, { status: 404 });
    await expect(AdminQaThreadPage({ params: Promise.resolve({ id: RID }) })).rejects.toThrow("NOT_FOUND");
  });
});

describe("reviewAction", () => {
  it("puts the rating and trimmed note, then returns them for the form", async () => {
    next = () => json(200, { rating: "good", note: "Hay", reviewed_at: "2026-12-10T04:00:00Z" });
    const state = await reviewAction(START, form({ id: RID, rating: "good", note: "  Hay  " }));
    expect(calls[0].url).toBe(`http://localhost:8083/tuvi/admin/qa/${RID}/review`);
    expect(calls[0].method).toBe("PUT");
    expect(calls[0].headers.get("x-admin-token")).toBe(TOKEN);
    expect(calls[0].headers.get("x-admin-account")).toBe(ACC);
    expect(JSON.parse(calls[0].raw ?? "{}")).toEqual({ rating: "good", note: "Hay" });
    expect(state).toEqual({ rating: "good", note: "Hay", n: 1, ok: "Đã lưu đánh giá." });
    expect(m.revalidatePath).toHaveBeenCalledWith("/vi/quan-tri/hoi-dap");
  });

  it("an empty note is sent as null", async () => {
    next = () => json(200, { rating: "bad", note: null, reviewed_at: "2026-12-10T04:00:00Z" });
    const state = await reviewAction(START, form({ id: RID, rating: "bad", note: "  " }));
    expect(JSON.parse(calls[0].raw ?? "{}")).toEqual({ rating: "bad", note: null });
    expect(state.note).toBe("");
  });

  it("validates before calling and keeps the typed note on an error", async () => {
    const prev: ReviewState = { rating: "good", note: "", n: 3 };
    expect(await reviewAction(prev, form({ id: "x", rating: "good", note: "a" }))).toMatchObject({ error: expect.any(String), note: "a", rating: "good", n: 4 });
    expect((await reviewAction(prev, form({ id: RID, rating: "meh" }))).error).toBe("Chọn Tốt hoặc Kém.");
    expect((await reviewAction(prev, form({ id: RID, rating: "bad", note: "x".repeat(1001) }))).error).toMatch(/1000/);
    expect(calls).toEqual([]);
    next = () => json(404, { status: 404 });
    expect(await reviewAction(prev, form({ id: RID, rating: "bad", note: "giữ" }))).toMatchObject({ note: "giữ", error: expect.stringMatching(/Không thấy/) });
    next = () => json(401, { status: 401 });
    expect((await reviewAction(prev, form({ id: RID, rating: "bad" }))).error).toBe("reading-tuvi từ chối admin token.");
    expect(JSON.stringify(out.mock.calls)).not.toContain(TOKEN);
  });

  it("the form shows the saved note again after the action (React 19 resets forms)", async () => {
    render(await AdminQaThreadPage({ params: Promise.resolve({ id: RID }) }));
    next = () => json(200, { rating: "good", note: "Rõ ràng", reviewed_at: "2026-12-10T04:00:00Z" });
    const note = screen.getByLabelText("Nhận xét của bạn") as HTMLTextAreaElement;
    fireEvent.change(note, { target: { value: "Rõ ràng" } });
    fireEvent.click(screen.getByRole("button", { name: "Tốt" }));
    // the server action round trip under a loaded suite can pass the default 1 s (2.4 s seen with the full run on 2 cores)
    await waitFor(() => expect(screen.getByText("Đã lưu đánh giá.")).toBeTruthy(), { timeout: 10_000 });
    expect((screen.getByLabelText("Nhận xét của bạn") as HTMLTextAreaElement).value).toBe("Rõ ràng");
    expect(screen.getByRole("button", { name: "Tốt" }).getAttribute("aria-pressed")).toBe("true");
  });
});
