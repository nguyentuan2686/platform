import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { FollowUpBox, FREE_FOLLOW_UP_OUT } from "./FollowUpBox";
import { RETRY_TEXT } from "@/lib/qaText";

const RID = "33333333-3333-4333-8333-333333333333";
const enc = new TextEncoder();
const SSE =
  'event: meta\ndata: {"follow_ups_left":1}\n\nevent: delta\ndata: {"text":"Câu nối tiếp được luận."}\n\nevent: done\ndata: {"reading_id":"x","seq":1,"disclaimer":"Lưu ý của ta."}\n\n';
const sse = () => new Response(enc.encode(SSE), { status: 200, headers: { "content-type": "text/event-stream" } });
const AI = "Nội dung do AI biên soạn từ kho tư liệu.";

let fetchMock: ReturnType<typeof vi.fn>;
beforeEach(() => {
  vi.stubGlobal("matchMedia", (q: string) => ({
    matches: q.includes("reduce"),
    media: q,
    addEventListener() {},
    removeEventListener() {},
  }));
  fetchMock = vi.fn(async () => sse());
  vi.stubGlobal("fetch", fetchMock);
});
afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

const ask = (text = "Còn chuyện tiền bạc thì sao ạ?") => {
  fireEvent.change(screen.getByLabelText("Câu hỏi nối tiếp"), { target: { value: text } });
  fireEvent.click(screen.getByRole("button", { name: "Hỏi tiếp" }));
};

describe("FollowUpBox", () => {
  it("renders nothing when no follow-up is left", () => {
    const { container } = render(<FollowUpBox readingId={RID} left={0} />);
    expect(container.textContent).toBe("");
  });

  it("announces how many follow-ups are left", () => {
    render(<FollowUpBox readingId={RID} left={2} />);
    expect(screen.getByText("Còn 2 câu hỏi nối tiếp trong chủ đề này.")).toBeTruthy();
  });


  it("a declined follow-up does not use up a follow-up (the server drops it)", async () => {
    const refused =
      'event: meta\ndata: {"follow_ups_left":1}\n\nevent: refused\ndata: {"reading_id":"x","reason":"OFF_TOPIC","text":"Câu này nằm ngoài lá số.","disclaimer":"Lưu ý của ta."}\n\n';
    fetchMock.mockImplementationOnce(async () => new Response(enc.encode(refused), { status: 200, headers: { "content-type": "text/event-stream" } }));
    render(<FollowUpBox readingId={RID} left={2} />);
    ask();
    await waitFor(() => expect(screen.getByText("Câu này nằm ngoài lá số.")).toBeTruthy());
    expect(screen.getByText("Còn 2 câu hỏi nối tiếp trong chủ đề này.")).toBeTruthy();
  });

  // Local test 2026-12-08: the last follow-up failed (the server dropped it, one still left), the
  // box vanished and the daily-limit text showed.
  it("a failed follow-up keeps the thread open: earlier answer, a retry line and the restored count", async () => {
    const failed =
      'event: meta\ndata: {"follow_ups_left":0}\n\nevent: busy\ndata: {"text":"Câu này ta chưa luận trọn được, con hỏi lại nhé.","reason":"retry"}\n\n';
    const first = 'event: meta\ndata: {"follow_ups_left":1}\n\nevent: delta\ndata: {"text":"Lời đáp đầu."}\n\nevent: done\ndata: {"reading_id":"x","seq":1,"disclaimer":"L."}\n\n';
    const res = (s: string) => new Response(enc.encode(s), { status: 200, headers: { "content-type": "text/event-stream" } });
    fetchMock.mockImplementationOnce(async () => res(first)).mockImplementationOnce(async () => res(failed));
    render(<FollowUpBox readingId={RID} left={2} />);
    ask();
    await waitFor(() => expect(screen.getByText("Còn 1 câu hỏi nối tiếp trong chủ đề này.")).toBeTruthy());
    ask("Thế sức khỏe năm sau của tôi ra sao");
    await waitFor(() => expect(screen.getByText("Câu này ta chưa luận trọn được, con hỏi lại nhé.")).toBeTruthy());
    expect(screen.getByText("Lời đáp đầu.")).toBeTruthy();
    expect(screen.getByText("Còn 1 câu hỏi nối tiếp trong chủ đề này.")).toBeTruthy();
    expect(screen.getByRole("button", { name: "Hỏi tiếp" })).toBeTruthy();
  });

  it("a failed follow-up without a server line asks to retry, never to come back tomorrow", async () => {
    const failed = 'event: meta\ndata: {"follow_ups_left":1}\n\nevent: busy\ndata: {"text":"","reason":"retry"}\n\n';
    fetchMock.mockImplementationOnce(async () => new Response(enc.encode(failed), { status: 200, headers: { "content-type": "text/event-stream" } }));
    render(<FollowUpBox readingId={RID} left={2} />);
    ask();
    await waitFor(() => expect(screen.getByText(RETRY_TEXT)).toBeTruthy());
    expect(screen.getByText("Còn 2 câu hỏi nối tiếp trong chủ đề này.")).toBeTruthy();
  });

  it("a follow-up at the daily limit shows the server's limit line", async () => {
    const limit = 'event: meta\ndata: {"follow_ups_left":2}\n\nevent: busy\ndata: {"text":"Hôm nay ta mỏi rồi, con để mai quay lại hỏi ta nhé.","reason":"limit"}\n\n';
    fetchMock.mockImplementationOnce(async () => new Response(enc.encode(limit), { status: 200, headers: { "content-type": "text/event-stream" } }));
    render(<FollowUpBox readingId={RID} left={2} />);
    ask();
    await waitFor(() => expect(screen.getByText("Hôm nay ta mỏi rồi, con để mai quay lại hỏi ta nhé.")).toBeTruthy());
  });

  // Owner, 2026-12-09: "khi đang hỏi câu thứ 3 thì câu thứ 2 nó mất": the finished follow-up was
  // only moved into the history once the next one had ended.
  it("keeps every finished follow-up visible, in order, while the next one streams and after it", async () => {
    const res = (s: string) => new Response(enc.encode(s), { status: 200, headers: { "content-type": "text/event-stream" } });
    const first = 'event: meta\ndata: {"follow_ups_left":1}\n\nevent: delta\ndata: {"text":"Lời đáp thứ nhất."}\n\nevent: done\ndata: {"reading_id":"x","seq":1,"disclaimer":"L."}\n\n';
    let release: (() => void) | null = null;
    const second = () => {
      const body = new ReadableStream<Uint8Array>({
        start(c) {
          c.enqueue(enc.encode('event: meta\ndata: {"follow_ups_left":0}\n\n'));
          release = () => {
            c.enqueue(enc.encode('event: delta\ndata: {"text":"Lời đáp thứ hai."}\n\nevent: done\ndata: {"reading_id":"x","seq":2,"disclaimer":"L."}\n\n'));
            c.close();
          };
        },
      });
      return new Response(body, { status: 200, headers: { "content-type": "text/event-stream" } });
    };
    fetchMock.mockImplementationOnce(async () => res(first)).mockImplementationOnce(async () => second());
    render(<FollowUpBox readingId={RID} left={2} />);
    ask("Câu hỏi tiếp thứ nhất?");
    await waitFor(() => expect(screen.getByText("Lời đáp thứ nhất.")).toBeTruthy());
    ask("Câu hỏi tiếp thứ hai?");
    await waitFor(() => expect(screen.getByText("Câu hỏi tiếp thứ hai?")).toBeTruthy());
    // while the second streams, the first turn stays
    expect(screen.getByText("Câu hỏi tiếp thứ nhất?")).toBeTruthy();
    expect(screen.getByText("Lời đáp thứ nhất.")).toBeTruthy();
    await waitFor(() => expect(release).not.toBeNull());
    release!();
    await waitFor(() => expect(screen.getByText("Lời đáp thứ hai.")).toBeTruthy());
    const asks = [...document.querySelectorAll(".ask")].map((e) => e.textContent);
    expect(asks).toEqual(["Câu hỏi tiếp thứ nhất?", "Câu hỏi tiếp thứ hai?"]);
    expect(screen.getByText("Lời đáp thứ nhất.")).toBeTruthy();
  });

  it("announces a follow-up's progress in a polite live region mounted before it is asked", async () => {
    render(<FollowUpBox readingId={RID} left={2} />);
    const live = screen.getByTestId("qa-live");
    expect(live.getAttribute("aria-live")).toBe("polite");
    expect(live.textContent).toBe("");
    ask();
    await waitFor(() => expect(live.textContent).toBe("Lão Thiên Cơ đã luận xong."));
    expect(screen.getByTestId("qa-live")).toBe(live);
  });
  it("posts one message_id on a double click, to the follow-ups route", async () => {
    render(<FollowUpBox readingId={RID} left={2} />);
    fireEvent.change(screen.getByLabelText("Câu hỏi nối tiếp"), { target: { value: "Còn chuyện tiền bạc thì sao ạ?" } });
    const btn = screen.getByRole("button", { name: "Hỏi tiếp" });
    fireEvent.click(btn);
    fireEvent.click(btn);
    await waitFor(() => expect(screen.getByText("Lưu ý của ta.")).toBeTruthy());
    expect(fetchMock).toHaveBeenCalledTimes(1);
    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit];
    expect(url).toBe(`/api/qa/readings/${RID}/follow-ups`);
    const sent = JSON.parse(String(init.body)) as Record<string, string>;
    expect(Object.keys(sent).sort()).toEqual(["message_id", "question"]);
    expect(sent.message_id).toMatch(/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/);
    expect(sent.question).toBe("Còn chuyện tiền bạc thì sao ạ?");
  });

  it("shows the answer, the AI label, and the new count from the stream", async () => {
    render(<FollowUpBox readingId={RID} left={2} />);
    ask();
    await waitFor(() => expect(screen.getByText(AI)).toBeTruthy());
    expect(screen.getByText("Còn 1 câu hỏi nối tiếp trong chủ đề này.")).toBeTruthy();
    expect(document.body.textContent).toContain("Câu nối tiếp được luận.");
  });

  it("disappears when the last follow-up is used", async () => {
    fetchMock.mockImplementation(
      async () =>
        new Response(
          enc.encode(
            'event: meta\ndata: {"follow_ups_left":0}\n\nevent: delta\ndata: {"text":"Xong."}\n\nevent: done\ndata: {"disclaimer":"d"}\n\n',
          ),
          { status: 200 },
        ),
    );
    render(<FollowUpBox readingId={RID} left={1} />);
    ask();
    await waitFor(() => expect(screen.getByText(AI)).toBeTruthy());
    expect(screen.queryByRole("button", { name: "Hỏi tiếp" })).toBeNull();
  });

  it("explains a refusal and keeps the box usable", async () => {
    fetchMock.mockImplementation(async () => new Response(JSON.stringify({ reason: "reading_in_progress" }), { status: 409 }));
    render(<FollowUpBox readingId={RID} left={2} />);
    ask();
    await waitFor(() => expect(screen.getByRole("alert").textContent).toContain("Câu này ta đang luận, con chờ chút."));
    expect((screen.getByRole("button", { name: "Hỏi tiếp" }) as HTMLButtonElement).disabled).toBe(false);
  });

  it("on a free chat says what a follow-up costs, counts it down, and tells the page", async () => {
    const onAnswered = vi.fn();
    render(<FollowUpBox readingId={RID} left={2} kind="FREE" freeLeft={2} onAnswered={onAnswered} />);
    expect(screen.getByText("Mỗi câu hỏi tiếp tính 1 câu miễn phí của hôm nay (còn 2 câu).")).toBeTruthy();
    ask();
    await waitFor(() => expect(screen.getByText(AI)).toBeTruthy());
    expect(screen.getByText("Mỗi câu hỏi tiếp tính 1 câu miễn phí của hôm nay (còn 1 câu).")).toBeTruthy();
    expect(onAnswered).toHaveBeenCalledTimes(1);
  });

  it.each([
    [true, "Đăng nhập và nạp lượt", "/vi/dang-nhap?next=/vi/mua"],
    [false, "Nạp lượt để hỏi tiếp", "/vi/mua"],
  ])("on a free chat with no free chat left offers the paid path (guest %s), no form", (isGuest, label, href) => {
    render(<FollowUpBox readingId={RID} left={2} kind="FREE" freeLeft={0} isGuest={isGuest} />);
    expect(screen.getByText(FREE_FOLLOW_UP_OUT)).toBeTruthy();
    expect(screen.getByRole("link", { name: label }).getAttribute("href")).toBe(href);
    expect(screen.queryByLabelText("Câu hỏi nối tiếp")).toBeNull();
  });

  it("a free follow-up refused for the quota switches to the paid path", async () => {
    fetchMock.mockImplementation(async () => new Response(JSON.stringify({ reason: "free_quota" }), { status: 409 }));
    const onAnswered = vi.fn();
    render(<FollowUpBox readingId={RID} left={2} kind="FREE" freeLeft={1} onAnswered={onAnswered} />);
    ask();
    await waitFor(() => expect(screen.getByText(FREE_FOLLOW_UP_OUT)).toBeTruthy());
    expect(screen.queryByRole("alert")).toBeNull();
    expect(screen.queryByLabelText("Câu hỏi nối tiếp")).toBeNull();
    expect(onAnswered).toHaveBeenCalledTimes(1);
  });

  it("follows the page's re-read count", () => {
    const { rerender } = render(<FollowUpBox readingId={RID} left={2} kind="FREE" freeLeft={3} />);
    rerender(<FollowUpBox readingId={RID} left={2} kind="FREE" freeLeft={1} />);
    expect(screen.getByText("Mỗi câu hỏi tiếp tính 1 câu miễn phí của hôm nay (còn 1 câu).")).toBeTruthy();
  });

  it("a paid reading's follow-ups say nothing about free chats", () => {
    render(<FollowUpBox readingId={RID} left={2} />);
    expect(screen.queryByText(/câu miễn phí/)).toBeNull();
  });

  it("an earlier conversation kept as history offers no form", () => {
    const { container } = render(<FollowUpBox readingId={RID} left={2} closed />);
    expect(container.textContent).toBe("");
  });

  it("refuses a too short question without calling the server", () => {
    render(<FollowUpBox readingId={RID} left={2} />);
    ask("ngắn");
    expect(fetchMock).not.toHaveBeenCalled();
    expect(screen.getByRole("alert").textContent).toContain("ít nhất 5");
  });

  it("FB8: out of free questions with a way to pay: no 'Còn N câu', the paid ask first, buying second", () => {
    const onAskNew = vi.fn();
    render(<FollowUpBox readingId={RID} left={2} kind="FREE" freeLeft={0} canPay payLabel="Dùng thẻ tháng" onAskNew={onAskNew} />);
    expect(screen.queryByText(/câu hỏi nối tiếp trong chủ đề này/)).toBeNull();
    const buttons = Array.from(document.querySelectorAll(".qa-out a, .qa-out button")).map((e) => e.textContent);
    expect(buttons).toEqual(["Dùng thẻ tháng", "Nạp lượt"]);
    fireEvent.click(screen.getByRole("button", { name: "Dùng thẻ tháng" }));
    expect(onAskNew).toHaveBeenCalledTimes(1);
  });

  it("FB8: on the reading page (no ask form) the paid ask links to /vi/hoi", () => {
    render(<FollowUpBox readingId={RID} left={2} kind="FREE" freeLeft={0} canPay />);
    expect(screen.getByRole("link", { name: "Dùng 1 lượt để hỏi" }).getAttribute("href")).toBe("/vi/hoi");
  });

  it("FA8: says the thread is over once the last follow-up is answered", async () => {
    fetchMock.mockImplementation(
      async () =>
        new Response(enc.encode('event: meta\ndata: {"follow_ups_left":0}\n\nevent: delta\ndata: {"text":"Xong."}\n\nevent: done\ndata: {"disclaimer":"d"}\n\n'), {
          status: 200,
        }),
    );
    render(<FollowUpBox readingId={RID} left={1} />);
    ask();
    await waitFor(() => expect(screen.getByText("Chủ đề này đã hết câu hỏi nối tiếp. Con có thể hỏi câu mới.")).toBeTruthy());
  });

  it("FA3: a follow-up answered under another topic carries its label; one under the thread's topic does not", async () => {
    const moved =
      'event: meta\ndata: {"topic":"TinhDuyen","follow_ups_left":1}\n\nevent: delta\ndata: {"text":"Chuyện tình."}\n\nevent: done\ndata: {"disclaimer":"d"}\n\n';
    const same =
      'event: meta\ndata: {"topic":"SuNghiep","follow_ups_left":0}\n\nevent: delta\ndata: {"text":"Chuyện việc."}\n\nevent: done\ndata: {"disclaimer":"d"}\n\n';
    fetchMock
      .mockImplementationOnce(async () => new Response(enc.encode(moved), { status: 200 }))
      .mockImplementationOnce(async () => new Response(enc.encode(same), { status: 200 }));
    render(<FollowUpBox readingId={RID} left={2} topic="SuNghiep" />);
    ask("Còn chuyện người yêu thì sao ạ?");
    await waitFor(() => expect(screen.getByText("Chủ đề: Tình duyên")).toBeTruthy());
    ask("Quay lại công việc thì sao ạ?");
    await waitFor(() => expect(document.body.textContent).toContain("Chuyện việc."));
    expect(Array.from(document.querySelectorAll(".qa-topic-tag")).map((e) => e.textContent)).toEqual(["Chủ đề: Tình duyên"]);
  });

  it("FC1: emoji or markup alone is refused in the box", () => {
    render(<FollowUpBox readingId={RID} left={2} />);
    ask("🙂🙂🙂🙂🙂🙂");
    expect(fetchMock).not.toHaveBeenCalled();
    expect(screen.getByRole("alert").textContent).toBe("Câu hỏi cần có chữ, con viết rõ hơn nhé.");
  });

  it("FC7: Ctrl+Enter sends the follow-up", async () => {
    render(<FollowUpBox readingId={RID} left={2} />);
    const box = screen.getByLabelText("Câu hỏi nối tiếp");
    fireEvent.change(box, { target: { value: "Còn chuyện tiền bạc thì sao ạ?" } });
    fireEvent.keyDown(box, { key: "Enter", metaKey: true });
    await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(1));
  });
});
