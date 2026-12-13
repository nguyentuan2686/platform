import { describe, expect, it } from "vitest";
import { charCount, clampQuestion, CUT_NOTE, isSubmitKey, NEEDS_WORDS, questionError, TOO_SHORT } from "@/lib/qaInput";

describe("questionError (mirrors QuestionGuard)", () => {
  it.each([
    ["ngắn", TOO_SHORT],
    ["   ab  ", TOO_SHORT],
    ["🙂🙂🙂🙂🙂🙂", NEEDS_WORDS],
    ["<b>x</b>", NEEDS_WORDS],
    ["12345 678", NEEDS_WORDS],
    ["?? !! ..", NEEDS_WORDS],
    ["Năm nay công việc của tôi thế nào?", null],
    ["abc 12", null],
  ])("%j", (q, want) => {
    expect(questionError(q)).toBe(want);
  });

  it("counts an emoji as one character for the minimum", () => {
    expect(questionError("🙂🙂🙂🙂")).toBe(TOO_SHORT);
  });
});

describe("charCount", () => {
  it("counts code points, so an emoji is one", () => {
    expect(charCount("ab🙂")).toBe(3);
    expect("ab🙂".length).toBe(4);
  });
});

describe("clampQuestion", () => {
  it("keeps a question within 500 characters untouched", () => {
    expect(clampQuestion("a".repeat(500))).toEqual({ value: "a".repeat(500), cut: false });
  });

  it("cuts a long paste to 500 and says so", () => {
    expect(clampQuestion("a".repeat(620))).toEqual({ value: "a".repeat(500), cut: true });
    expect(CUT_NOTE).toBe("Câu hỏi đã được cắt còn 500 ký tự.");
  });

  it("never splits an emoji at the cut", () => {
    const r = clampQuestion(`${"a".repeat(499)}🙂b`);
    expect(r).toEqual({ value: "a".repeat(499), cut: true });
  });
});

describe("isSubmitKey", () => {
  const key = (k: Partial<{ key: string; ctrlKey: boolean; metaKey: boolean; composing: boolean }>) =>
    isSubmitKey({ key: k.key ?? "Enter", ctrlKey: k.ctrlKey ?? false, metaKey: k.metaKey ?? false, nativeEvent: { isComposing: k.composing } });

  it("Ctrl+Enter and Cmd+Enter send; Enter alone and while composing do not", () => {
    expect(key({ ctrlKey: true })).toBe(true);
    expect(key({ metaKey: true })).toBe(true);
    expect(key({})).toBe(false);
    expect(key({ ctrlKey: true, composing: true })).toBe(false);
    expect(key({ key: "a", ctrlKey: true })).toBe(false);
  });
});
