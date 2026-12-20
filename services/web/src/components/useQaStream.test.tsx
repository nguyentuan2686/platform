import { afterEach, describe, expect, it, vi } from "vitest";
import { act, cleanup, renderHook } from "@testing-library/react";
import { useQaStream } from "./useQaStream";

const ev = (event: string, data: unknown) => `event: ${event}\ndata: ${JSON.stringify(data)}\n\n`;
const sse = (...frames: string[]) =>
  new Response(new TextEncoder().encode(frames.join("")), { status: 200, headers: { "content-type": "text/event-stream" } });
const META = ev("meta", { reading_id: "x", kind: "PAID", topic: "GiaDao", follow_ups_left: 2 });
const BIN = "11111111-1111-4111-8111-111111111111";
const NA = "22222222-2222-4222-8222-222222222222";

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

async function run(...frames: string[]) {
  vi.stubGlobal("fetch", vi.fn(async () => sse(...frames)));
  const hook = renderHook(() => useQaStream(0));
  let res: Awaited<ReturnType<typeof hook.result.current.start>> = null;
  await act(async () => {
    res = await hook.result.current.start("/api/qa/readings", { question: "q" });
  });
  return { view: hook.result.current.view, res: res as { phase: string; reason: string } | null };
}

describe("useQaStream: the `choice` frame (whose chart first)", () => {
  it("settles in phase choice with the server's kind, relation, options and text; the meta count is undone", async () => {
    const choice = {
      kind: "choose_relative",
      relation: "con_trai",
      options: [
        { id: BIN, label: "Bin" },
        { id: NA, label: "Bé Na" },
      ],
      text: "Con muốn hỏi về con trai nào của con?",
    };
    const { view, res } = await run(META, ev("choice", choice));
    expect(res).toEqual({ phase: "choice", reason: "" });
    expect(view.phase).toBe("choice");
    expect(view.choice).toEqual(choice);
    expect(view.text).toBe(choice.text);
    expect(view.followUpsLeft).toBe(0); // nothing was asked: the meta's 2 is not kept
  });

  it("reads need_relative for a family group (relation null, no options) and need_family_pass with its one relative", async () => {
    let r = await run(META, ev("choice", { kind: "need_relative", relation: null, options: [], text: "t" }));
    expect(r.view.choice).toEqual({ kind: "need_relative", relation: null, options: [], text: "t" });
    r = await run(META, ev("choice", { kind: "need_family_pass", relation: "me", options: [{ id: BIN, label: "Má" }], text: "u" }));
    expect(r.view.choice).toEqual({ kind: "need_family_pass", relation: "me", options: [{ id: BIN, label: "Má" }], text: "u" });
  });

  it("drops a malformed option and an unknown relation; an unknown kind is an error, never a hang", async () => {
    let r = await run(META, ev("choice", { kind: "choose_relative", relation: "ban_gai", options: [{ id: BIN }, { id: NA, label: "Na" }], text: "t" }));
    expect(r.view.choice).toEqual({ kind: "choose_relative", relation: null, options: [{ id: NA, label: "Na" }], text: "t" });
    r = await run(META, ev("choice", { kind: "pick_anyone", relation: null, options: [], text: "t" }));
    expect(r.view.phase).toBe("error");
    expect(r.view.choice).toBeNull();
  });

  it("a later question starts with no choice left over", async () => {
    vi.stubGlobal(
      "fetch",
      vi
        .fn()
        .mockResolvedValueOnce(sse(META, ev("choice", { kind: "need_relative", relation: "me", options: [], text: "t" })))
        .mockResolvedValueOnce(sse(META, ev("delta", { text: "Lời luận. " }), ev("done", { disclaimer: "d" }))),
    );
    const hook = renderHook(() => useQaStream(0));
    await act(async () => void (await hook.result.current.start("/api/qa/readings", {})));
    expect(hook.result.current.view.phase).toBe("choice");
    await act(async () => void (await hook.result.current.start("/api/qa/readings", {})));
    expect(hook.result.current.view.phase).toBe("done");
    expect(hook.result.current.view.choice).toBeNull();
  });
});
