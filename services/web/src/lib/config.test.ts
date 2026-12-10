import { afterEach, describe, expect, it } from "vitest";
import { cfg } from "@/lib/config";

const KEYS = ["CHART_SVC_URL", "READING_URL", "IDENTITY_SVC_URL", "PAYMENT_SVC_URL", "QA_STREAM_TIMEOUT_MS", "KNOWLEDGE_DIR", "WEB_ORIGIN"];

afterEach(() => {
  for (const k of KEYS) delete process.env[k];
});

// The core's settings are tested in packages/web-core/src/config.test.ts; these are the tử vi web's own.
describe("cfg", () => {
  it("has the documented defaults", () => {
    const c = cfg();
    expect(c.chartUrl).toBe("http://localhost:8082");
    expect(c.readingUrl).toBe("http://localhost:8083");
    expect(c.identityUrl).toBe("http://localhost:8084");
    expect(c.paymentUrl).toBe("http://localhost:8085");
    expect(c.webOrigin).toBe("http://localhost:3001");
    expect(c.cookieSecure).toBe(false);
    expect(c.qaStreamTimeoutMs).toBe(95000);
    expect(c.knowledgeDir).toBe("../../knowledge/tuvi");
    expect(Object.isFrozen(c)).toBe(true);
  });

  it("reads the environment at call time", () => {
    process.env.CHART_SVC_URL = "http://chart:1";
    process.env.READING_URL = "http://reading:2";
    process.env.QA_STREAM_TIMEOUT_MS = "1234";
    process.env.WEB_ORIGIN = "https://tuvi.example/";
    const c = cfg();
    expect(c.chartUrl).toBe("http://chart:1");
    expect(c.readingUrl).toBe("http://reading:2");
    expect(c.qaStreamTimeoutMs).toBe(1234);
    expect(c.webOrigin).toBe("https://tuvi.example");
  });

  it("falls back to the default stream timeout for a bad number", () => {
    process.env.QA_STREAM_TIMEOUT_MS = "abc";
    expect(cfg().qaStreamTimeoutMs).toBe(95000);
  });
});
