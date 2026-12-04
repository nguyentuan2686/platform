import { describe, expect, it } from "vitest";
import { enabledLocales, preferredLocale, url } from "@/i18n/locales";
import { frames, streamEvents } from "./sse";

describe("locale routing", () => {
  it("keeps launch routes Vietnamese and rejects disabled locales", () => {
    expect(enabledLocales("")).toEqual(["vi"]);
    expect(preferredLocale({ cookie: "en", country: "US", accept: "en" }, ["vi"])).toBe("vi");
  });
  it("prioritizes a valid cookie, then country, then language and the default", () => {
    const all = ["vi", "en", "zh-Hant"] as const;
    expect(preferredLocale({ cookie: "zh-Hant", country: "VN", accept: "vi" }, [...all])).toBe("zh-Hant");
    expect(preferredLocale({ country: "VN", accept: "en" }, [...all])).toBe("vi");
    expect(preferredLocale({ country: "US", accept: "vi" }, [...all])).toBe("en");
    expect(preferredLocale({ accept: "de, en;q=0.2, zh-TW;q=0.9" }, [...all])).toBe("zh-Hant");
    expect(preferredLocale({ crawler: true, country: "US", cookie: "en" }, [...all])).toBe("vi");
    expect(url("en", "chart")).toBe("/en/birth-chart");
  });
});

describe("server-sent events", () => {
  it("parses complete frames and ignores malformed events and keepalives", () => {
    expect(frames(': keepalive\n\nevent: delta\ndata: {"text":"Ta"}\n\nevent:error\ndata: nope\n\n'))
      .toEqual([{ name: "delta", data: { text: "Ta" } }]);
  });

  it("reassembles a delimiter and UTF-8 payload split across chunks", async () => {
    const text = 'event:delta\r\ndata: {"text":"Trăng"}\r\n\r\nevent:done\ndata: {}\n\n';
    const bytes = new TextEncoder().encode(text);
    const collected: unknown[] = [];
    const stream = new ReadableStream<Uint8Array>({
      start(controller) {
        for (let i = 0; i < bytes.length; i += 2) controller.enqueue(bytes.subarray(i, i + 2));
        controller.close();
      },
    });
    await streamEvents(stream, (frame) => collected.push(frame));
    expect(collected).toEqual([{ name: "delta", data: { text: "Trăng" } }, { name: "done", data: {} }]);
  });
});
