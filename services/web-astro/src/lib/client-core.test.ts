import { describe, expect, it } from "vitest";
import { enabledLocales, preferredLocale, url } from "@/i18n/locales";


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

