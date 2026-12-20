import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
const refresh = vi.hoisted(() => vi.fn());
vi.mock("next/navigation", () => ({ useRouter: () => ({ refresh }) }));

import { FREE_THREAD_NOTE, KEY_HINT, QaAsk } from "./QaAsk";

const AI = "Nội dung do AI biên soạn từ kho tư liệu.";
const DROP = "Mất kết nối. Bài luận vẫn được lưu, con xem lại trong Lịch sử nhé.";
const QUESTION = "Năm nay công việc của tôi thế nào?";
const enc = new TextEncoder();

const ev = (event: string, data: unknown) => `event: ${event}\ndata: ${JSON.stringify(data)}\n\n`;
const META = ev("meta", { reading_id: "x", kind: "FREE", topic: "SuNghiep", follow_ups_left: 0 });
const DONE = ev("done", { reading_id: "x", seq: 0, disclaimer: "Lời ta chỉ để tham khảo." });
const sentence = (t: string) => ev("delta", { text: t });

/** A 200 SSE response that delivers `chunks`, then ends or errors. */
function streamOf(chunks: (string | Uint8Array)[], end: "close" | "error" = "close"): Response {
  let i = 0;
  const body = new ReadableStream<Uint8Array>({
    pull(c) {
      if (i < chunks.length) {
        const ch = chunks[i++];
        c.enqueue(typeof ch === "string" ? enc.encode(ch) : ch);
      } else if (end === "error") c.error(new TypeError("network"));
      else c.close();
    },
  });
  return new Response(body, { status: 200, headers: { "content-type": "text/event-stream" } });
}
const problem = (status: number, reason: string) =>
  new Response(JSON.stringify({ reason }), { status, headers: { "content-type": "application/json" } });

let fetchMock: ReturnType<typeof vi.fn>;
beforeEach(() => {
  refresh.mockReset();
  vi.stubGlobal("matchMedia", (q: string) => ({
    matches: q.includes("prefers-reduced-motion"),
    media: q,
    addEventListener() {},
    removeEventListener() {},
  }));
  fetchMock = vi.fn(async () => streamOf([META, sentence("Quan Lộc của con sáng. "), sentence("Hãy kiên nhẫn. "), DONE]));
  vi.stubGlobal("fetch", fetchMock);
});
afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

type Props = Partial<React.ComponentProps<typeof QaAsk>>;
const view = (p: Props = {}) =>
  render(<QaAsk canPay={false} freeLeft={3} needsConsent isGuest {...p} />);

function fill(opts: { topic?: string; question?: string; consent?: boolean } = {}) {
  fireEvent.click(screen.getByRole("radio", { name: new RegExp(opts.topic ?? "Sự nghiệp") }));
  fireEvent.change(screen.getByLabelText("Câu hỏi của con"), { target: { value: opts.question ?? QUESTION } });
  const consent = screen.queryByRole("checkbox");
  if (consent && opts.consent !== false) fireEvent.click(consent);
}
const freeBtn = () => screen.getByRole("button", { name: /Hỏi miễn phí/ });
const sent = (n = 0) => JSON.parse(String((fetchMock.mock.calls[n][1] as RequestInit).body)) as Record<string, unknown>;

describe("QaAsk: an answer compiled from the knowledge base", () => {
  const NOTE = "Thầy đang bận, đây là phần luận từ tư liệu trên lá số của con.";
  const EXTRACTIVE = ev("done", {
    reading_id: "x",
    seq: 0,
    disclaimer: "Lời ta chỉ để tham khảo.",
    source: "extractive",
    note: NOTE,
  });

  it("renders like a normal answer with the note, and re-reads the counter without spending it", async () => {
    fetchMock.mockImplementation(async () =>
      streamOf([META, sentence("Con hỏi về chuyện sự nghiệp, ta xem lá số của con như sau. "), EXTRACTIVE]),
    );
    view({ freeLeft: 2 });
    fill();
    fireEvent.click(freeBtn());
    await waitFor(() => expect(screen.getByText(NOTE)).toBeTruthy());
    expect(document.body.textContent).toContain("Con hỏi về chuyện sự nghiệp");
    expect(screen.getByText("Lời ta chỉ để tham khảo.")).toBeTruthy();
    expect(screen.getByRole("link", { name: "Xem lại" })).toBeTruthy();
    // the server does not count it: the page re-reads the count, nothing is taken off here
    expect(refresh).toHaveBeenCalledTimes(1);
    expect(screen.getByRole("button", { name: /Hỏi miễn phí/ }).textContent).toContain("còn 2 câu");
  });

  it("shows the no-material note for an answer from the chart facts alone", async () => {
    const NO_MATERIAL = "Tư liệu về cung này ta chưa có, đây là những gì lá số cho thấy.";
    fetchMock.mockImplementation(async () =>
      streamOf([
        META,
        sentence("Cung Phu Thê của con có Thái Âm. "),
        ev("done", { reading_id: "x", seq: 0, disclaimer: "Lời ta chỉ để tham khảo.", source: "facts", note: NO_MATERIAL }),
      ]),
    );
    view({ freeLeft: 2 });
    fill();
    fireEvent.click(freeBtn());
    await waitFor(() => expect(screen.getByText(NO_MATERIAL)).toBeTruthy());
    expect(refresh).toHaveBeenCalledTimes(1);
  });

  it("shows no note for a model answer", async () => {
    view();
    fill();
    fireEvent.click(freeBtn());
    await waitFor(() => expect(screen.getByText(AI)).toBeTruthy());
    expect(screen.queryByText(NOTE)).toBeNull();
    expect(document.querySelector(".qa-note")).toBeNull();
  });
});

describe("QaAsk", () => {
  it("streams the answer, then shows the seal, the AI label, the disclaimer and the link back", async () => {
    view();
    fill();
    fireEvent.click(freeBtn());
    await waitFor(() => expect(screen.getByText(AI)).toBeTruthy());
    expect(document.body.textContent).toContain("Quan Lộc của con sáng. Hãy kiên nhẫn.");
    expect(screen.getByRole("img", { name: "Ấn son" })).toBeTruthy();
    expect(screen.getByText("Lời ta chỉ để tham khảo.")).toBeTruthy();
    const body = sent();
    expect(fetchMock.mock.calls[0][0]).toBe("/api/qa/readings");
    expect(body).toMatchObject({ kind: "FREE", topic: "SuNghiep", question: QUESTION, ai_consent: true });
    expect(body.reading_id).toMatch(/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/);
    expect(screen.getByRole("link", { name: "Xem lại" }).getAttribute("href")).toBe(`/vi/hoi/${String(body.reading_id)}`);
    expect(screen.queryByLabelText("Câu hỏi nối tiếp")).toBeNull(); // FREE has no follow-ups
  });


  it("announces progress through one polite live region that exists before anything is asked", async () => {
    let release: (r: Response) => void = () => {};
    fetchMock.mockImplementation(() => new Promise<Response>((r) => (release = r)));
    view();
    const live = screen.getByTestId("qa-live");
    expect(live.getAttribute("aria-live")).toBe("polite");
    expect(live.textContent).toBe("");
    fill();
    fireEvent.click(freeBtn());
    await waitFor(() => expect(live.textContent).toBe("Lão Thiên Cơ bắt đầu luận giải."));
    release(streamOf([META, sentence("Xong. "), DONE]));
    await waitFor(() => expect(live.textContent).toBe("Lão Thiên Cơ đã luận xong."));
    expect(screen.getByTestId("qa-live")).toBe(live); // the same node: a text change, not an insertion
    expect(document.querySelectorAll('[role="status"]')).toHaveLength(0);
  });

  it("announces a drop in the same live region", async () => {
    fetchMock.mockImplementation(async () => streamOf([META], "error"));
    view();
    const live = screen.getByTestId("qa-live");
    fill();
    fireEvent.click(freeBtn());
    await waitFor(() => expect(live.textContent).toBe("Mất kết nối khi đang luận. Lời nhắn ở ngay sau câu hỏi."));
    expect(screen.getByText(DROP)).toBeTruthy(); // the visible text exists once
  });
  it("a double click sends one request", async () => {
    let release: (r: Response) => void = () => {};
    fetchMock.mockImplementation(() => new Promise<Response>((r) => (release = r)));
    view();
    fill();
    fireEvent.click(freeBtn());
    fireEvent.click(freeBtn());
    fireEvent.click(freeBtn());
    expect(fetchMock).toHaveBeenCalledTimes(1);
    release(streamOf([META, sentence("Xong. "), DONE]));
    await waitFor(() => expect(screen.getByText(AI)).toBeTruthy());
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it("a stream that errors shows the drop message with a link to the reading, keeping what arrived", async () => {
    fetchMock.mockImplementation(async () => streamOf([META, sentence("Quan Lộc của con sáng. ")], "error"));
    view();
    fill();
    fireEvent.click(freeBtn());
    await waitFor(() => expect(screen.getByText(DROP)).toBeTruthy());
    const id = String(sent().reading_id);
    expect(screen.getByRole("link", { name: "Xem lại" }).getAttribute("href")).toBe(`/vi/hoi/${id}`);
    expect(screen.queryByText(AI)).toBeNull();
    expect(screen.queryByRole("img", { name: "Ấn son" })).toBeNull();
  });

  it("a stream that ends without a terminal event is a drop too", async () => {
    fetchMock.mockImplementation(async () => streamOf([META, sentence("Quan Lộc. ")]));
    view();
    fill();
    fireEvent.click(freeBtn());
    await waitFor(() => expect(screen.getByText(DROP)).toBeTruthy());
  });

  it("a retry after a drop reuses the reading id; a changed question gets a new one", async () => {
    fetchMock.mockImplementation(async () => streamOf([META], "error"));
    view();
    fill();
    fireEvent.click(freeBtn());
    await waitFor(() => expect(screen.getByText(DROP)).toBeTruthy());
    fireEvent.click(freeBtn());
    await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(2));
    await waitFor(() => expect(screen.getByText(DROP)).toBeTruthy());
    expect(sent(1).reading_id).toBe(sent(0).reading_id);
    fireEvent.change(screen.getByLabelText("Câu hỏi của con"), { target: { value: "Một câu hỏi hoàn toàn khác nhé?" } });
    fireEvent.click(freeBtn());
    await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(3));
    expect(sent(2).reading_id).not.toBe(sent(0).reading_id);
  });

  it("keeps Vietnamese intact when a chunk boundary falls inside a multibyte character", async () => {
    const bytes = enc.encode(META + sentence("Lão Thiên Cơ luận ấn 印 rất rõ. ") + DONE);
    const chunks: Uint8Array[] = [];
    for (let i = 0; i < bytes.length; i += 5) chunks.push(bytes.slice(i, i + 5));
    fetchMock.mockImplementation(async () => streamOf(chunks));
    view();
    fill();
    fireEvent.click(freeBtn());
    await waitFor(() => expect(screen.getByText(AI)).toBeTruthy());
    expect(document.body.textContent).toContain("Lão Thiên Cơ luận ấn 印 rất rõ.");
  });

  it("409 free_quota shows the message with a link to buy", async () => {
    fetchMock.mockImplementation(async () => problem(409, "free_quota"));
    view();
    fill();
    fireEvent.click(freeBtn());
    const alert = await screen.findByRole("alert");
    expect(alert.textContent).toContain("Hôm nay con đã hỏi đủ câu miễn phí.");
    expect(screen.getByRole("link", { name: "Nạp lượt" }).getAttribute("href")).toBe("/vi/mua");
    expect((freeBtn() as HTMLButtonElement).disabled).toBe(false); // the form is usable again
  });

  it("409 no_credits on a paid question says so, with the link to buy", async () => {
    fetchMock.mockImplementation(async () => problem(409, "no_credits"));
    view({ canPay: true, isGuest: false });
    fill();
    fireEvent.click(screen.getByRole("button", { name: "Dùng 1 lượt để hỏi" }));
    const alert = await screen.findByRole("alert");
    expect(alert.textContent).toContain("Con đã hết lượt.");
    expect(sent()).toMatchObject({ kind: "PAID" });
  });

  it("an unreadable error body falls back to the default message", async () => {
    fetchMock.mockImplementation(async () => new Response("<html>", { status: 503 }));
    view();
    fill();
    fireEvent.click(freeBtn());
    expect((await screen.findByRole("alert")).textContent).toContain("Lão Thiên Cơ cần một lát.");
  });

  it("a guest sees the free button and a login link, never the paid button", () => {
    view({ isGuest: true, canPay: false });
    expect(screen.queryByRole("button", { name: "Dùng 1 lượt để hỏi" })).toBeNull();
    expect(screen.getByRole("link", { name: "Đăng nhập để nạp lượt" }).getAttribute("href")).toBe("/vi/dang-nhap?next=/vi/hoi");
    expect(freeBtn().textContent).toBe("Hỏi miễn phí (còn 3 câu hôm nay)");
    expect(screen.queryByText("Kèm 2 câu hỏi nối tiếp trong cùng chủ đề.")).toBeNull();
  });

  it("an account with credits sees both buttons and the follow-up note", () => {
    view({ isGuest: false, canPay: true });
    expect(screen.getByRole("button", { name: "Dùng 1 lượt để hỏi" })).toBeTruthy();
    expect(screen.getByText("Kèm 2 câu hỏi nối tiếp trong cùng chủ đề.")).toBeTruthy();
    expect(screen.queryByRole("link", { name: "Đăng nhập để nạp lượt" })).toBeNull();
  });

  it("an admin account asks a paid question with the unlimited balance on the button, no buy link", async () => {
    fetchMock.mockImplementation(async () => problem(409, "daily_cap"));
    view({ isGuest: false, canPay: true, unlimited: true });
    expect(screen.queryByRole("button", { name: "Dùng 1 lượt để hỏi" })).toBeNull();
    expect(screen.queryByRole("link", { name: "Nạp lượt" })).toBeNull();
    fill();
    fireEvent.click(screen.getByRole("button", { name: "Hỏi (Admin · không giới hạn)" }));
    await screen.findByRole("alert");
    expect(sent()).toMatchObject({ kind: "PAID" });
  });

  it("an account without credits is pointed to buy", () => {
    view({ isGuest: false, canPay: false });
    expect(screen.getByRole("link", { name: "Nạp lượt" }).getAttribute("href")).toBe("/vi/mua");
  });

  it("disables the free button at 0 left", () => {
    view({ freeLeft: 0 });
    expect((freeBtn() as HTMLButtonElement).disabled).toBe(true);
  });

  it.each([
    [true, "Đăng nhập và nạp lượt", "/vi/dang-nhap?next=/vi/mua"],
    [false, "Nạp lượt để hỏi tiếp", "/vi/mua"],
  ])("out of free questions (guest %s) shows one clear way to buy", (isGuest, label, href) => {
    view({ freeLeft: 0, canPay: false, isGuest });
    expect(screen.getByText(/đã hỏi hết câu miễn phí/)).toBeTruthy();
    expect(screen.getByRole("link", { name: label }).getAttribute("href")).toBe(href);
    expect(screen.queryByRole("link", { name: "Đăng nhập để nạp lượt" })).toBeNull();
  });

  it("needs the AI consent box when asked to, and sends nothing without it", () => {
    view();
    fill({ consent: false });
    fireEvent.click(freeBtn());
    expect(fetchMock).not.toHaveBeenCalled();
    expect(screen.getByRole("alert").textContent).toContain("Con cần đồng ý");
    expect(screen.getByLabelText(/Con đồng ý gửi lá số ẩn danh và câu hỏi tới nhà cung cấp AI ở nước ngoài/)).toBeTruthy();
  });

  it("shows no consent box once consent is on record, and sends no ai_consent", async () => {
    view({ needsConsent: false });
    expect(screen.queryByRole("checkbox")).toBeNull();
    fill();
    fireEvent.click(freeBtn());
    await waitFor(() => expect(screen.getByText(AI)).toBeTruthy());
    expect(sent()).not.toHaveProperty("ai_consent");
  });

  it("needs a topic and at least 5 characters, and counts them", () => {
    view();
    expect(screen.getByText("0/500")).toBeTruthy();
    fireEvent.change(screen.getByLabelText("Câu hỏi của con"), { target: { value: "abc" } });
    expect(screen.getByText("3/500")).toBeTruthy();
    fireEvent.click(screen.getByRole("checkbox"));
    fireEvent.click(freeBtn());
    expect(fetchMock).not.toHaveBeenCalled();
    expect(screen.getAllByRole("alert").map((a) => a.textContent).join("|")).toContain("Con chọn một chủ đề");
    fireEvent.click(screen.getByRole("radio", { name: /Tài lộc/ }));
    fireEvent.click(freeBtn());
    expect(fetchMock).not.toHaveBeenCalled();
    expect(screen.getAllByRole("alert").map((a) => a.textContent).join("|")).toContain("ít nhất 5");
  });

  it("shows a refusal's text and disclaimer, no seal and no AI label", async () => {
    fetchMock.mockImplementation(async () =>
      streamOf([META, ev("refused", { reading_id: "x", reason: "medical", text: "Chuyện bệnh tật ta không luận.", disclaimer: "Hãy hỏi thầy thuốc." })]),
    );
    view();
    fill();
    fireEvent.click(freeBtn());
    await waitFor(() => expect(screen.getByText("Chuyện bệnh tật ta không luận.")).toBeTruthy());
    expect(screen.getByText("Hãy hỏi thầy thuốc.")).toBeTruthy();
    expect(screen.queryByRole("img", { name: "Ấn son" })).toBeNull();
  });

  it("shows queued text with the promise of a notice in the history and a link to the reading", async () => {
    fetchMock.mockImplementation(async () =>
      streamOf([META, ev("queued", { reading_id: "x", retry_until: null, text: "Thầy đang bận, bài luận sẽ có sau." })]),
    );
    view({ canPay: true, isGuest: false });
    fill();
    fireEvent.click(screen.getByRole("button", { name: "Dùng 1 lượt để hỏi" }));
    await waitFor(() => expect(screen.getByText("Thầy đang bận, bài luận sẽ có sau.")).toBeTruthy());
    expect(screen.getByText("Ta sẽ báo trong Lịch sử khi bài luận xong.")).toBeTruthy();
    expect(screen.getByRole("link", { name: "Xem trạng thái" }).getAttribute("href")).toBe(`/vi/hoi/${String(sent().reading_id)}`);
  });

  it("shows busy text, and the default message for an error event", async () => {
    fetchMock.mockImplementation(async () => streamOf([META, ev("busy", { text: "Thầy đang bận, con thử lại sau." })]));
    view();
    fill();
    fireEvent.click(freeBtn());
    await waitFor(() => expect(screen.getByText("Thầy đang bận, con thử lại sau.")).toBeTruthy());
    cleanup();
    fetchMock.mockImplementation(async () => streamOf([META, ev("error", { reason: "internal" })]));
    view();
    fill();
    fireEvent.click(freeBtn());
    await waitFor(() => expect(screen.getByText("Lão Thiên Cơ cần một lát.")).toBeTruthy());
  });

  it("offers follow-ups after a paid answer when some are left", async () => {
    fetchMock.mockImplementation(async () =>
      streamOf([ev("meta", { reading_id: "x", kind: "PAID", topic: "SuNghiep", follow_ups_left: 2 }), sentence("Con ơi. "), DONE]),
    );
    view({ canPay: true, isGuest: false });
    fill();
    fireEvent.click(screen.getByRole("button", { name: "Dùng 1 lượt để hỏi" }));
    await waitFor(() => expect(screen.getByLabelText("Câu hỏi nối tiếp")).toBeTruthy());
    expect(screen.getByText("Còn 2 câu hỏi nối tiếp trong chủ đề này.")).toBeTruthy();
  });

  it("lets the visitor ask another question after an answer: an empty box, the answer kept above", async () => {
    view();
    fill();
    fireEvent.click(freeBtn());
    await waitFor(() => expect(screen.getByText(AI)).toBeTruthy());
    fireEvent.click(screen.getByRole("button", { name: "Hỏi câu khác" }));
    const box = screen.getByLabelText("Câu hỏi của con") as HTMLTextAreaElement;
    expect(box.value).toBe("");
    expect(document.activeElement).toBe(box);
    expect(screen.getByText(AI)).toBeTruthy();
    fireEvent.change(box, { target: { value: "Câu hỏi thứ hai của con nhé." } });
    fireEvent.click(freeBtn());
    await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(2));
    expect(sent(1).reading_id).not.toBe(sent(0).reading_id);
  });

  it("locks the form only while the answer streams", async () => {
    let release: () => void = () => {};
    const held = new Promise<void>((r) => (release = r));
    fetchMock.mockImplementation(async () => {
      await held;
      return streamOf([META, sentence("Quan Lộc của con sáng. "), DONE]);
    });
    view();
    fill();
    fireEvent.click(freeBtn());
    const fields = document.querySelector("fieldset.qa-fields") as HTMLFieldSetElement;
    await waitFor(() => expect(fields.disabled).toBe(true));
    release();
    await waitFor(() => expect(screen.getByText(AI)).toBeTruthy());
    expect(fields.disabled).toBe(false);
    expect((screen.getByRole("radio", { name: /Tài lộc/ }) as HTMLInputElement).disabled).toBe(false);
  });

  it("another topic after an answer starts a new question at once; the first conversation stays above", async () => {
    view();
    fill();
    fireEvent.click(freeBtn());
    await waitFor(() => expect(screen.getByText(AI)).toBeTruthy());
    fireEvent.click(screen.getByRole("radio", { name: /Tài lộc/ }));
    fireEvent.click(freeBtn());
    await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(2));
    expect(sent(1)).toMatchObject({ topic: "TaiLoc", question: QUESTION });
    expect(sent(1).reading_id).not.toBe(sent(0).reading_id);
    await waitFor(() => expect(screen.getAllByText(AI)).toHaveLength(2));
    const threads = document.querySelectorAll(".qa-thread");
    expect(threads).toHaveLength(2);
    expect(threads[0].textContent).toContain("Quan Lộc của con sáng.");
    expect(screen.getAllByRole("link", { name: "Xem lại" }).map((a) => a.getAttribute("href"))).toEqual([
      `/vi/hoi/${String(sent(0).reading_id)}`,
      `/vi/hoi/${String(sent(1).reading_id)}`,
    ]);
  });

  it("the same question again once answered sends nothing", async () => {
    view();
    fill();
    fireEvent.click(freeBtn());
    await waitFor(() => expect(screen.getByText(AI)).toBeTruthy());
    fireEvent.click(freeBtn());
    expect(fetchMock).toHaveBeenCalledTimes(1);
    expect(document.querySelectorAll(".qa-thread")).toHaveLength(1);
  });

  it("an unanswered attempt is replaced by the next question, not kept as history", async () => {
    fetchMock.mockImplementationOnce(async () => streamOf([META, ev("busy", { text: "Ta mỏi rồi." })]));
    view();
    fill();
    fireEvent.click(freeBtn());
    await waitFor(() => expect(screen.getByText("Ta mỏi rồi.")).toBeTruthy());
    fireEvent.click(freeBtn());
    await waitFor(() => expect(screen.getByText(AI)).toBeTruthy());
    expect(document.querySelectorAll(".qa-thread")).toHaveLength(1);
    expect(screen.queryByText("Ta mỏi rồi.")).toBeNull();
  });

  it("highlights the topic the question was answered under and says so", async () => {
    fetchMock.mockImplementation(async () =>
      streamOf([ev("meta", { reading_id: "x", kind: "FREE", topic: "TinhDuyen", follow_ups_left: 0 }), sentence("Duyên đến. "), DONE]),
    );
    view();
    fill({ topic: "Sức khỏe", question: "Tình duyên năm sau như thế nào?" });
    fireEvent.click(freeBtn());
    await waitFor(() => expect(screen.getByText(AI)).toBeTruthy());
    expect(sent()).toMatchObject({ topic: "SucKhoe" });
    expect((screen.getByRole("radio", { name: /Tình duyên/ }) as HTMLInputElement).checked).toBe(true);
    expect((screen.getByRole("radio", { name: /Sức khỏe/ }) as HTMLInputElement).checked).toBe(false);
    expect(screen.getByText("Con chọn Sức khỏe, nhưng câu này hỏi về Tình duyên nên ta xem theo Tình duyên.")).toBeTruthy();
  });

  it("a retry after a drop keeps the reading id when the server moved the topic", async () => {
    const moved = ev("meta", { reading_id: "x", kind: "FREE", topic: "TinhDuyen", follow_ups_left: 0 });
    fetchMock.mockImplementation(async () => streamOf([moved], "error"));
    view();
    fill({ topic: "Sức khỏe", question: "Tình duyên năm sau như thế nào?" });
    fireEvent.click(freeBtn());
    await waitFor(() => expect(screen.getByText(DROP)).toBeTruthy());
    expect((screen.getByRole("radio", { name: /Tình duyên/ }) as HTMLInputElement).checked).toBe(true);
    fireEvent.click(freeBtn());
    await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(2));
    expect(sent(1).reading_id).toBe(sent(0).reading_id);
    expect(sent(1).topic).toBe("TinhDuyen");
  });

  it("a free answer continues as a thread: follow-ups that use the day's free chats", async () => {
    fetchMock.mockImplementation(async () =>
      streamOf([ev("meta", { reading_id: "x", kind: "FREE", topic: "SuNghiep", follow_ups_left: 2 }), sentence("Con ơi. "), DONE]),
    );
    view({ freeLeft: 3 });
    expect(screen.getByText(FREE_THREAD_NOTE)).toBeTruthy();
    expect(FREE_THREAD_NOTE).toBe("Sau câu miễn phí con hỏi tiếp được 2 câu nữa, mỗi câu hỏi tiếp cũng tính là 1 câu miễn phí của hôm nay.");
    fill();
    fireEvent.click(freeBtn());
    await waitFor(() => expect(screen.getByLabelText("Câu hỏi nối tiếp")).toBeTruthy());
    expect(screen.getByText("Còn 2 câu hỏi nối tiếp trong chủ đề này.")).toBeTruthy();
    expect(screen.getByText("Mỗi câu hỏi tiếp tính 1 câu miễn phí của hôm nay (còn 3 câu).")).toBeTruthy();
  });
});

describe("QaAsk: what the server must re-read", () => {
  it("refreshes the page once an answer is done (header balance, free count)", async () => {
    view();
    fill();
    fireEvent.click(freeBtn());
    await waitFor(() => expect(screen.getByText(AI)).toBeTruthy());
    expect(refresh).toHaveBeenCalledTimes(1);
  });

  it("refreshes when a paid question is queued (the credit is taken)", async () => {
    fetchMock.mockImplementation(async () => streamOf([META, ev("queued", { reading_id: "x", retry_until: null, text: "Thầy đang bận." })]));
    view({ canPay: true, isGuest: false });
    fill();
    fireEvent.click(screen.getByRole("button", { name: "Dùng 1 lượt để hỏi" }));
    await waitFor(() => expect(screen.getByText("Thầy đang bận.")).toBeTruthy());
    expect(refresh).toHaveBeenCalledTimes(1);
  });

  // Prod 2026-11-28: a free question the model declined (off_topic) still used a free chat, but the
  // counter kept saying "còn 1 câu hôm nay" until the server refused the next one with free_quota.
  // 2026-11-29: no refusal or redirect uses a free chat or a credit, so nothing is re-read and the
  // counter stays as it was
  it("an out-of-scope refusal shows the example questions and leaves the counter alone", async () => {
    const text = "Câu này nằm ngoài những gì lá số kể được. Con có nên chuyển việc năm nay không?";
    fetchMock.mockImplementation(async () => streamOf([META, ev("refused", { reading_id: "x", reason: "off_topic", text, disclaimer: "d" })]));
    view({ freeLeft: 2 });
    fill();
    fireEvent.click(freeBtn());
    await waitFor(() => expect(screen.getByText(text)).toBeTruthy());
    expect(refresh).not.toHaveBeenCalled();
    expect(freeBtn().textContent).toContain("còn 2 câu");
    expect(screen.queryByRole("link", { name: "Xem Vận hôm nay" })).toBeNull();
  });

  it("a daily-trivia redirect links to today's reading and leaves the counter alone", async () => {
    const text = "Lá số tử vi không luận chuyện ăn uống, sinh hoạt từng ngày đâu con ạ.";
    fetchMock.mockImplementation(async () => streamOf([META, ev("refused", { reading_id: "x", reason: "daily_trivia", text, disclaimer: "d" })]));
    view({ freeLeft: 2 });
    fill({ question: "hôm nay tôi ăn cá có tốt không" });
    fireEvent.click(freeBtn());
    await waitFor(() => expect(screen.getByText(text)).toBeTruthy());
    expect(screen.getByRole("link", { name: "Xem Vận hôm nay" }).getAttribute("href")).toBe("/vi/hom-nay");
    expect(refresh).not.toHaveBeenCalled();
    expect(freeBtn().textContent).toContain("còn 2 câu");
  });

  it("refreshes on 409 free_quota so the counter shows none left", async () => {
    fetchMock.mockImplementation(async () => problem(409, "free_quota"));
    view();
    fill();
    fireEvent.click(freeBtn());
    await screen.findByRole("alert");
    expect(refresh).toHaveBeenCalledTimes(1);
  });

  it("does not refresh for a failure that used nothing", async () => {
    fetchMock.mockImplementation(async () => problem(409, "reading_in_progress"));
    view();
    fill();
    fireEvent.click(freeBtn());
    await screen.findByRole("alert");
    expect(refresh).not.toHaveBeenCalled();
  });
});

describe("QaAsk: persona test 2026-12-13", () => {
  const NEEDS_WORDS = "Câu hỏi cần có chữ, con viết rõ hơn nhé.";

  it("FC1: a question the server cannot read (400 invalid) is explained, not 'cần một lát'", async () => {
    fetchMock.mockImplementation(async () => new Response(JSON.stringify({ reason: "invalid", field: "question" }), { status: 400 }));
    view();
    fill({ question: "Câu hỏi này qua được form" });
    fireEvent.click(freeBtn());
    expect((await screen.findByRole("alert")).textContent).toBe(NEEDS_WORDS);
  });

  it("FC1: markup or emoji alone is refused in the form, nothing is sent", () => {
    view();
    fill({ question: "<b>x</b>" });
    fireEvent.click(freeBtn());
    expect(fetchMock).not.toHaveBeenCalled();
    expect(screen.getByRole("alert").textContent).toBe(NEEDS_WORDS);
  });

  it("FC5: a paste over 500 characters is cut and says so; the counter counts characters", () => {
    view();
    const box = screen.getByLabelText("Câu hỏi của con") as HTMLTextAreaElement;
    fireEvent.change(box, { target: { value: "🙂 con hỏi" } });
    expect(screen.getByText("9/500")).toBeTruthy();
    expect(screen.queryByText("Câu hỏi đã được cắt còn 500 ký tự.")).toBeNull();
    fireEvent.change(box, { target: { value: "a".repeat(640) } });
    expect(box.value).toHaveLength(500);
    expect(screen.getByText("Câu hỏi đã được cắt còn 500 ký tự.")).toBeTruthy();
    expect(screen.getByText("500/500")).toBeTruthy();
  });

  it("FC7: Ctrl+Enter asks with the first button; a plain Enter does not", async () => {
    view();
    fill();
    const box = screen.getByLabelText("Câu hỏi của con");
    fireEvent.keyDown(box, { key: "Enter" });
    expect(fetchMock).not.toHaveBeenCalled();
    expect(screen.getByText(KEY_HINT)).toBeTruthy();
    fireEvent.keyDown(box, { key: "Enter", ctrlKey: true });
    await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(1));
    expect(sent()).toMatchObject({ kind: "FREE" });
  });

  it("FA1: the paid button names the pass that pays, and warns before a credit replaces a used-up pass", () => {
    view({ isGuest: false, canPay: true, payLabel: "Dùng thẻ tháng" });
    expect(screen.getByRole("button", { name: "Dùng thẻ tháng" })).toBeTruthy();
    expect(screen.queryByRole("button", { name: "Dùng 1 lượt để hỏi" })).toBeNull();
    cleanup();
    view({ isGuest: false, canPay: true, payWarning: "Thẻ tháng đã hết câu hỏi của kỳ này, câu tiếp theo sẽ dùng 1 lượt." });
    expect(screen.getByRole("button", { name: "Dùng 1 lượt để hỏi" })).toBeTruthy();
    expect(screen.getByRole("note").textContent).toBe("Thẻ tháng đã hết câu hỏi của kỳ này, câu tiếp theo sẽ dùng 1 lượt.");
  });

  it("FB10: an admin is never offered the free ask", () => {
    view({ isGuest: false, canPay: true, unlimited: true, freeLeft: 3 });
    expect(screen.queryByRole("button", { name: /Hỏi miễn phí/ })).toBeNull();
    expect(screen.queryByText(FREE_THREAD_NOTE)).toBeNull();
  });

  it("FA8: an account that can pay sees no dead 'còn 0 câu' free button; a guest still sees it disabled", () => {
    view({ isGuest: false, canPay: true, freeLeft: 0 });
    expect(screen.queryByRole("button", { name: /Hỏi miễn phí/ })).toBeNull();
    expect(screen.getByRole("button", { name: "Dùng 1 lượt để hỏi" })).toBeTruthy();
    cleanup();
    view({ isGuest: true, canPay: false, freeLeft: 0 });
    expect((freeBtn() as HTMLButtonElement).disabled).toBe(true);
  });

  it("FC2: a free ask refused for a daily limit re-reads the counter", async () => {
    fetchMock.mockImplementation(async () => streamOf([META, ev("busy", { text: "Hôm nay đủ rồi.", reason: "limit" })]));
    view();
    fill();
    fireEvent.click(freeBtn());
    await waitFor(() => expect(screen.getByText("Hôm nay đủ rồi.")).toBeTruthy());
    expect(refresh).toHaveBeenCalledTimes(1);
  });

  it("FA7: the topic cards say one is required before any click", () => {
    view();
    expect(screen.getByRole("group", { name: "Chọn một chủ đề" })).toBeTruthy();
  });

  it("FB8: a free thread out of free questions offers the paid ask first when the account can pay", async () => {
    fetchMock.mockImplementation(async () =>
      streamOf([ev("meta", { reading_id: "x", kind: "FREE", topic: "SuNghiep", follow_ups_left: 2 }), sentence("Con ơi. "), DONE]),
    );
    const { rerender } = view({ isGuest: false, canPay: true, freeLeft: 1 });
    fill();
    fireEvent.click(freeBtn());
    await waitFor(() => expect(screen.getByLabelText("Câu hỏi nối tiếp")).toBeTruthy());
    // the page re-read the count after the answer: none left today
    rerender(<QaAsk canPay freeLeft={0} needsConsent isGuest={false} />);
    expect(screen.queryByText(/câu hỏi nối tiếp trong chủ đề này/)).toBeNull();
    const thread = document.querySelector(".qa-thread") as HTMLElement;
    const pay = Array.from(thread.querySelectorAll("button")).find((b) => b.textContent === "Dùng 1 lượt để hỏi");
    expect(pay).toBeTruthy();
    fireEvent.change(screen.getByLabelText("Câu hỏi của con"), { target: { value: "câu cũ" } });
    fireEvent.click(pay as HTMLButtonElement);
    expect((screen.getByLabelText("Câu hỏi của con") as HTMLTextAreaElement).value).toBe("");
    expect(document.activeElement).toBe(screen.getByLabelText("Câu hỏi của con"));
  });
});

describe("QaAsk: asking about a saved relative", () => {
  const BIN = { id: "11111111-1111-4111-8111-111111111111", label: "Bin", relation: "con_trai" as const };
  const MA = { id: "22222222-2222-4222-8222-222222222222", label: "Má Hai", relation: "me" as const };
  const ANSWER = [META, sentence("Lá số của cháu sáng. "), DONE];
  const who = () => screen.getByLabelText("Hỏi cho") as HTMLSelectElement;
  const choiceOf = (data: unknown) => streamOf([META, ev("choice", data)]);
  const acc = (p: Props = {}) => view({ isGuest: false, canPay: true, freeLeft: 2, relatives: [BIN, MA], ...p });
  const familyBtn = () => screen.getByRole("button", { name: "Dùng gói Gia đình" });
  afterEach(() => sessionStorage.clear());

  it("offers Hỏi cho: Tôi / <tên> (<quan hệ>) only with relatives; Tôi asks with relative_mode auto", async () => {
    view({ isGuest: false, canPay: true, freeLeft: 2 });
    expect(screen.queryByLabelText("Hỏi cho")).toBeNull();
    cleanup();
    acc();
    expect(Array.from(who().options).map((o) => o.textContent)).toEqual(["Tôi", "Bin (Con trai)", "Má Hai (Mẹ)"]);
    expect(who().value).toBe("");
    fill();
    fireEvent.click(freeBtn());
    await waitFor(() => expect(screen.getByText(AI)).toBeTruthy());
    expect(sent()).toMatchObject({ kind: "FREE", relative_mode: "auto" });
    expect(sent()).not.toHaveProperty("relative_id");
    expect(sent()).not.toHaveProperty("as_self");
  });

  it("is preset by ?nguoi= (one of the account's relatives only)", () => {
    acc({ initialRelative: MA.id, family: true });
    expect(who().value).toBe(MA.id);
    cleanup();
    acc({ initialRelative: "33333333-3333-4333-8333-333333333333" });
    expect(who().value).toBe("");
  });

  it("with the family pass asks a relative PAID by id only, never free; the select keeps the relative after asking", async () => {
    fetchMock.mockImplementation(async () => streamOf(ANSWER));
    acc({ family: true });
    fireEvent.change(who(), { target: { value: BIN.id } });
    expect(screen.queryByRole("button", { name: /Hỏi miễn phí/ })).toBeNull();
    expect(screen.queryByRole("button", { name: "Dùng 1 lượt để hỏi" })).toBeNull();
    fill();
    fireEvent.click(familyBtn());
    await waitFor(() => expect(screen.getByText(AI)).toBeTruthy());
    expect(sent()).toMatchObject({ kind: "PAID", relative_id: BIN.id });
    expect(sent()).not.toHaveProperty("relative_mode");
    expect(screen.getByText("Luận theo lá số của Bin (Con trai)")).toBeTruthy();
    // React 19 resets a <form action>; this form never uses one, so the picked person stays picked
    expect(who().value).toBe(BIN.id);
    fireEvent.change(screen.getByLabelText("Câu hỏi của con"), { target: { value: "Còn chuyện học hành của cháu?" } });
    fireEvent.click(familyBtn());
    await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(2));
    expect(sent(1)).toMatchObject({ kind: "PAID", relative_id: BIN.id });
  });

  it("without the family pass invites to buy it instead of any ask button, and keeps the question for after", () => {
    acc({ family: false, initialRelative: BIN.id });
    expect(screen.getByText("Hỏi theo lá số riêng của Bin cần gói Gia đình")).toBeTruthy();
    expect(screen.queryByRole("button", { name: /Hỏi miễn phí/ })).toBeNull();
    expect(screen.queryByRole("button", { name: "Dùng 1 lượt để hỏi" })).toBeNull();
    expect(screen.queryByRole("button", { name: "Dùng gói Gia đình" })).toBeNull();
    fill();
    const buy = screen.getByRole("link", { name: "Mua gói Gia đình" });
    expect(buy.getAttribute("href")).toBe("/vi/mua#gia-dinh");
    fireEvent.click(buy);
    expect(JSON.parse(sessionStorage.getItem("tv_qa_pending") ?? "null")).toEqual({ topic: "SuNghiep", question: QUESTION });
  });

  it("need_relative: an account adds the person (question kept) or asks on its own chart with as_self", async () => {
    fetchMock.mockImplementationOnce(async () =>
      choiceOf({ kind: "need_relative", relation: "vo", options: [], text: "Câu này con hỏi về vợ của con." }),
    );
    acc({ relatives: [BIN] });
    fill({ question: "Vợ tôi năm nay thế nào?" });
    fireEvent.click(freeBtn());
    await waitFor(() => expect(screen.getByText("Câu này con hỏi về vợ của con.")).toBeTruthy());
    const add = screen.getByRole("link", { name: "Thêm thông tin" });
    expect(add.getAttribute("href")).toBe("/vi/tai-khoan?them=vo&next=/vi/hoi");
    fireEvent.click(add);
    expect(JSON.parse(sessionStorage.getItem("tv_qa_pending") ?? "null")).toEqual({ topic: "SuNghiep", question: "Vợ tôi năm nay thế nào?" });
    expect(refresh).not.toHaveBeenCalled(); // nothing was counted
    fireEvent.click(screen.getByRole("button", { name: "Hỏi theo lá số của tôi" }));
    await waitFor(() => expect(screen.getByText(AI)).toBeTruthy());
    expect(sent(1)).toMatchObject({ kind: "FREE", question: "Vợ tôi năm nay thế nào?", as_self: true });
    expect(sent(1)).not.toHaveProperty("relative_id");
    expect(screen.queryByText("Câu này con hỏi về vợ của con.")).toBeNull(); // the choice gave way to the answer
  });

  it("M6: need_relative for a guest offers a login, never Thêm thông tin", async () => {
    fetchMock.mockImplementationOnce(async () => choiceOf({ kind: "need_relative", relation: "me", options: [], text: "Hỏi về mẹ." }));
    view({ isGuest: true, freeLeft: 2 });
    fill();
    fireEvent.click(freeBtn());
    await waitFor(() => expect(screen.getByText("Hỏi về mẹ.")).toBeTruthy());
    expect(screen.queryByRole("link", { name: "Thêm thông tin" })).toBeNull();
    expect(screen.getByRole("link", { name: "Đăng nhập để lưu người thân" }).getAttribute("href")).toBe("/vi/dang-nhap?next=/vi/hoi");
    expect(screen.getByRole("button", { name: "Hỏi theo lá số của tôi" })).toBeTruthy();
  });

  it("M5: choose_relative after a FREE question asks the chosen one PAID with the family pass", async () => {
    fetchMock
      .mockImplementationOnce(async () =>
        choiceOf({ kind: "choose_relative", relation: null, options: [{ id: BIN.id, label: "Bin" }, { id: MA.id, label: "Má Hai" }], text: "Con hỏi về ai?" }),
      )
      .mockImplementationOnce(async () => streamOf(ANSWER));
    acc({ family: true });
    fill({ question: "Bố mẹ tôi năm nay ra sao?" });
    fireEvent.click(freeBtn());
    await waitFor(() => expect(screen.getByText("Con hỏi về ai?")).toBeTruthy());
    expect(screen.getByRole("button", { name: "Bin (Con trai)" })).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Má Hai (Mẹ)" }));
    await waitFor(() => expect(screen.getByText(AI)).toBeTruthy());
    expect(sent(1)).toMatchObject({ kind: "PAID", relative_id: MA.id, question: "Bố mẹ tôi năm nay ra sao?" });
    expect(sent(1).reading_id).not.toBe(sent(0).reading_id);
    expect(screen.getByText("Luận theo lá số của Má Hai (Mẹ)")).toBeTruthy();
  });

  it("need_family_pass: with the pass (a FREE question) asks that relative PAID; without it, buy the pass", async () => {
    const NEED = { kind: "need_family_pass", relation: "con_trai", options: [{ id: BIN.id, label: "Bin" }], text: "Muốn ta luận theo lá số riêng của Bin, con cần có gói Gia đình." };
    fetchMock.mockImplementationOnce(async () => choiceOf(NEED)).mockImplementationOnce(async () => streamOf(ANSWER));
    acc({ family: true });
    fill({ question: "Con trai tôi học thế nào?" });
    fireEvent.click(freeBtn());
    await waitFor(() => expect(screen.getByRole("button", { name: "Hỏi cho Bin bằng gói Gia đình" })).toBeTruthy());
    expect(screen.queryByRole("link", { name: "Mua gói Gia đình" })).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: "Hỏi cho Bin bằng gói Gia đình" }));
    await waitFor(() => expect(screen.getByText(AI)).toBeTruthy());
    expect(sent(1)).toMatchObject({ kind: "PAID", relative_id: BIN.id });
    cleanup();
    fetchMock.mockReset().mockImplementation(async () => choiceOf(NEED));
    acc({ family: false });
    fill({ question: "Con trai tôi học thế nào?" });
    fireEvent.click(screen.getByRole("button", { name: "Dùng 1 lượt để hỏi" }));
    await waitFor(() => expect(screen.getByText(NEED.text)).toBeTruthy());
    expect(screen.getByRole("link", { name: "Mua gói Gia đình" }).getAttribute("href")).toBe("/vi/mua#gia-dinh");
    // asked with a credit: the way back to the own chart says what pays
    expect(screen.getByRole("button", { name: "Hỏi theo lá số của tôi (Dùng 1 lượt để hỏi)" })).toBeTruthy();
  });

  it("I1: a FREE question stays FREE on 'Hỏi theo lá số của tôi' after a relative was picked and still needs the pass", async () => {
    const NEED = { kind: "need_family_pass", relation: "me", options: [{ id: MA.id, label: "Má Hai" }], text: "Cần gói Gia đình cho Má Hai." };
    fetchMock
      .mockImplementationOnce(async () =>
        choiceOf({ kind: "choose_relative", relation: null, options: [{ id: BIN.id, label: "Bin" }, { id: MA.id, label: "Má Hai" }], text: "Con hỏi về ai?" }),
      )
      .mockImplementationOnce(async () => choiceOf(NEED))
      .mockImplementationOnce(async () => streamOf(ANSWER));
    // `family` from page load is stale (the pass ran out since): the server still says need_family_pass
    acc({ family: true, canPay: true });
    fill({ question: "Bố mẹ tôi năm nay ra sao?" });
    fireEvent.click(freeBtn());
    await waitFor(() => expect(screen.getByText("Con hỏi về ai?")).toBeTruthy());
    fireEvent.click(screen.getByRole("button", { name: "Má Hai (Mẹ)" }));
    await waitFor(() => expect(screen.getByText(NEED.text)).toBeTruthy());
    expect(sent(1)).toMatchObject({ kind: "PAID", relative_id: MA.id });
    // m2: after an explicit relative ask, no "with the pass" button that re-sends and loops: the buy link
    expect(screen.queryByRole("button", { name: /bằng gói Gia đình/ })).toBeNull();
    expect(screen.getByRole("link", { name: "Mua gói Gia đình" }).getAttribute("href")).toBe("/vi/mua#gia-dinh");
    fireEvent.click(screen.getByRole("button", { name: "Hỏi theo lá số của tôi" }));
    await waitFor(() => expect(screen.getByText(AI)).toBeTruthy());
    expect(fetchMock).toHaveBeenCalledTimes(3);
    expect(sent(2)).toMatchObject({ kind: "FREE", as_self: true, question: "Bố mẹ tôi năm nay ra sao?" });
    expect(sent(2)).not.toHaveProperty("relative_id");
  });

  it("a picked relative asked with the pass that has run out: buy link, and the own chart named by what pays (free when nothing pays)", async () => {
    const NEED = { kind: "need_family_pass", relation: "con_trai", options: [{ id: BIN.id, label: "Bin" }], text: "Cần gói Gia đình cho Bin." };
    fetchMock.mockImplementation(async () => choiceOf(NEED));
    acc({ family: true, canPay: true, initialRelative: BIN.id });
    fill();
    fireEvent.click(familyBtn());
    await waitFor(() => expect(screen.getByText(NEED.text)).toBeTruthy());
    expect(screen.queryByRole("button", { name: /bằng gói Gia đình/ })).toBeNull();
    expect(screen.getByRole("link", { name: "Mua gói Gia đình" })).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Hỏi theo lá số của tôi (Dùng 1 lượt để hỏi)" }));
    await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(2));
    expect(sent(1)).toMatchObject({ kind: "PAID", as_self: true });
    cleanup();
    fetchMock.mockReset().mockImplementation(async () => choiceOf(NEED));
    acc({ family: true, canPay: false, initialRelative: BIN.id });
    fill();
    fireEvent.click(familyBtn());
    await waitFor(() => expect(screen.getByText(NEED.text)).toBeTruthy());
    fireEvent.click(screen.getByRole("button", { name: "Hỏi theo lá số của tôi" }));
    await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(2));
    expect(sent(1)).toMatchObject({ kind: "FREE", as_self: true });
  });

  it("an auto question the server read on a relative's chart says so (from the stored reading)", async () => {
    fetchMock.mockImplementation(async (url: string) =>
      url === "/api/qa/readings"
        ? streamOf(ANSWER)
        : new Response(JSON.stringify({ status: "ANSWERED", follow_ups_left: 0, relative: { label: "Bin", relation: "con_trai" } }), { status: 200 }),
    );
    acc({ family: true });
    fill({ question: "Con trai tôi học thế nào?" });
    fireEvent.click(screen.getByRole("button", { name: "Dùng 1 lượt để hỏi" }));
    await waitFor(() => expect(screen.getByText("Luận theo lá số của Bin (Con trai)")).toBeTruthy());
    expect(fetchMock.mock.calls[1][0]).toBe(`/api/qa/readings/${String(sent().reading_id)}`);
  });

  it("brings back a question kept before a detour, once", () => {
    sessionStorage.setItem("tv_qa_pending", JSON.stringify({ topic: "GiaDao", question: "Mẹ tôi năm nay thế nào?" }));
    acc();
    expect((screen.getByLabelText("Câu hỏi của con") as HTMLTextAreaElement).value).toBe("Mẹ tôi năm nay thế nào?");
    expect(sessionStorage.getItem("tv_qa_pending")).toBeNull();
  });
});
